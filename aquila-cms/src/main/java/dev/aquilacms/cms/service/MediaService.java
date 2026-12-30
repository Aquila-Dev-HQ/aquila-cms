package dev.aquilacms.cms.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.aquilacms.cms.config.AquilaCmsProperties;
import dev.aquilacms.cms.items.ItemBinder;
import dev.aquilacms.cms.items.ReferenceFinder;
import dev.aquilacms.cms.items.ReferenceFinder.SourceRef;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.storage.MediaStorage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Upload, list, usage and delete rules for media. {@code @Transactional} on the class makes each public method one
 * database transaction; files are not transactional, so every method orders its file and row work to fail safe.
 */
@Transactional
public class MediaService {

    private static final Logger log = LoggerFactory.getLogger(MediaService.class);
    // The length of the alt_text column.
    private static final int ALT_MAX = 500;

    /** Sniffed type -> file extension used on disk (never taken from the client's file name). */
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/gif", "gif", "image/webp", "webp",
            "application/pdf", "pdf", "image/svg+xml", "svg");

    private final CmsMediaAssetRepository media;
    private final ReferenceFinder finder;
    private final MediaStorage storage;
    private final AquilaCmsProperties props;
    private final CmsTypeRegistry types;
    private final ItemBinder binder;
    private final EntityManager em;

    public MediaService(CmsMediaAssetRepository media, ReferenceFinder finder, MediaStorage storage,
            AquilaCmsProperties props, CmsTypeRegistry types, ItemBinder binder, EntityManager em) {
        this.types = types;
        this.binder = binder;
        this.em = em;
        this.media = media;
        this.finder = finder;
        this.storage = storage;
        this.props = props;
    }

    /**
     * Stores an uploaded file and its row. {@code MultipartFile} is Spring's wrapper for one uploaded file part.
     *
     * <p>The type comes from the content, never from the client; a raster image also gets its width and height.
     *
     * @throws CmsValidationException when there is no file, its type is not one of the supported ones, or the alt text
     *     is too long
     * @throws PayloadTooLargeException when the file is larger than the configured upload limit
     */
    public MediaAsset upload(MultipartFile file, String altText) {
        if (file == null || file.isEmpty()) {
            throw new CmsValidationException(Map.of("file", "required"));
        }
        long limit = props.media().maxUploadSize().toBytes();
        if (file.getSize() > limit) {
            throw new PayloadTooLargeException(limit);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        String mime = MediaTypeSniffer.sniff(bytes)
                .orElseThrow(() -> new CmsValidationException(Map.of("file", "unsupported file type")));
        String alt = cleanAlt(altText);

        MediaAsset a = new MediaAsset();
        a.setFilename(cleanFilename(file.getOriginalFilename()));
        a.setMimeType(mime);
        a.setSizeBytes(bytes.length);
        a.setAltText(alt);
        if (mime.startsWith("image/") && !mime.equals("image/svg+xml")) {
            int[] wh = dimensions(bytes);
            if (wh != null) {
                a.setWidth(wh[0]);
                a.setHeight(wh[1]);
            }
        }
        // File first, row second: a file without a row can be removed again below, a row without a file could not be
        // served.
        String stored = storage.store(new ByteArrayInputStream(bytes), EXTENSIONS.get(mime));
        a.setStoredPath(stored);
        try {
            return media.save(a);
        } catch (RuntimeException e) {
            deleteQuietly(stored); // the row failed, so do not leave an orphan file behind
            throw e;
        }
    }

    /** The whole library, newest first. */
    @Transactional(readOnly = true)
    public List<MediaAsset> list() {
        return media.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    }

    /** The asset's row, or a {@link CmsNotFoundException} (a 404) when there is none. */
    @Transactional(readOnly = true)
    public MediaAsset get(long id) {
        return media.findById(id).orElseThrow(() -> new CmsNotFoundException("media " + id + " not found"));
    }

    /** Changes the alt text; blank clears it. Throws like {@link #get(long)}, and when the text is too long. */
    public MediaAsset updateAltText(long id, String altText) {
        MediaAsset a = get(id);
        a.setAltText(cleanAlt(altText)); // managed entity: written back on commit
        return a;
    }

    /**
     * One place a media file is used. {@code typeApiId} is null for an entity the CMS doesn't manage; {@code via} is
     * "field", "rich text", "pending edit" or "a list field".
     */
    public record MediaUsage(
            @JsonProperty("typeApiId") String typeApiId,
            @JsonProperty("itemId") long itemId,
            @JsonProperty("title") String title,
            @JsonProperty("via") String via) {}

    /**
     * Everything that uses the file: site entities' media fields (found through JPA's metamodel), rich text,
     * lists of records and pending edits (see {@link ReferenceFinder}). Titles cost one lookup per source, which is fine
     * for a screen.
     */
    @Transactional(readOnly = true)
    public List<MediaUsage> usage(long id) {
        get(id);
        List<MediaUsage> out = new ArrayList<>();
        for (SourceRef s : finder.sourcesOf(MediaAsset.class, CmsReference.MEDIA, id)) {
            Optional<CmsTypeDescriptor> type = types.forClass(s.sourceClass());
            if (type.isPresent()) {
                Model source = em.find(type.get().entityClass(), s.sourceId());
                out.add(new MediaUsage(type.get().apiId(), s.sourceId(),
                        source == null ? null : binder.title(source), s.via()));
            } else {
                // Not a CMS type (a site's own entity): no editor to link to, so a plain "Simple #id" title.
                out.add(new MediaUsage(null, s.sourceId(), s.sourceClass().getSimpleName() + " #" + s.sourceId(),
                        s.via()));
            }
        }
        return out;
    }

    /**
     * Deletes the row, and the file once the transaction has committed. Refused with a {@link CmsConflictException}
     * while anything still uses the file.
     */
    public void delete(long id) {
        MediaAsset a = get(id);
        List<SourceRef> sources = finder.sourcesOf(MediaAsset.class, CmsReference.MEDIA, id);
        if (!sources.isEmpty()) {
            throw new CmsConflictException(finder.blockedMessage(a.getFilename(), sources));
        }
        media.delete(a);
        String stored = a.getStoredPath();
        // registerSynchronization hooks into the running transaction (Spring's equivalent of an "after commit" callback);
        // afterCommit() fires only if the commit succeeds. Row first, file after the commit: if the commit fails
        // the file must stay, since the row still exists.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(stored);
            }
        });
    }

    /** Deletes a stored file and only logs a failure: a file left behind is harmless, a failed request is not. */
    private void deleteQuietly(String stored) {
        try {
            storage.delete(stored);
        } catch (RuntimeException e) {
            log.warn("Could not delete media file {}", stored, e);
        }
    }

    /** Stripped alt text, {@code null} for none or blank; over {@code ALT_MAX} characters is a validation error. */
    private static String cleanAlt(String alt) {
        if (alt == null || alt.isBlank()) {
            return null;
        }
        String s = alt.strip();
        if (s.length() > ALT_MAX) {
            throw new CmsValidationException(Map.of("altText", "must be at most " + ALT_MAX + " characters"));
        }
        return s;
    }

    /** Last path segment only, control/format characters removed, at most 255 chars (cut on a code point boundary). */
    private static String cleanFilename(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        // Cntrl = control chars; Cf = invisible format chars (e.g. U+202E right-to-left override); Zl/Zp = line and
        // paragraph separators (U+2028/2029).
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}]", "").strip();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            return "file";
        }
        // The column holds 255 UTF-16 chars; keep the tail, but never start in the middle of a surrogate pair (emoji).
        int start = Math.max(0, name.length() - 255);
        if (start > 0 && Character.isLowSurrogate(name.charAt(start))) {
            start++;
        }
        return name.substring(start);
    }

    /** Reads only the image header (cheap, safe against huge decoded sizes); null when no reader understands it. */
    private static int[] dimensions(byte[] bytes) {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[] {reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            return null; // undecodable image: store without dimensions rather than failing the upload
        }
    }
}
