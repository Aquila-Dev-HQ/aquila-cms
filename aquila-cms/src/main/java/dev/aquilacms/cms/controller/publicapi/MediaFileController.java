package dev.aquilacms.cms.controller.publicapi;

import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.service.MediaService;
import dev.aquilacms.cms.storage.MediaStorage;
import java.io.IOException;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Public file serving. Anyone may read; the id decides the file and the trailing file name is only cosmetic. */
@RestController
public class MediaFileController {

    private final MediaService service;
    private final MediaStorage storage;

    public MediaFileController(MediaService service, MediaStorage storage) {
        this.service = service;
        this.storage = storage;
    }

    // ResponseEntity lets the method set status, headers and body together (instead of only returning a body).
    // Returning a Resource streams the file from disk rather than loading it into memory.
    /** Streams the file with the content type recorded at upload, cacheable for a day. 404 for an unknown id. */
    @GetMapping("/cms/media/{id}/{filename}")
    public ResponseEntity<Resource> file(@PathVariable long id, @PathVariable String filename) throws IOException {
        MediaAsset asset = service.get(id); // unknown id -> CmsNotFoundException -> 404 problem
        Resource body = storage.load(asset.getStoredPath());
        ResponseEntity.BodyBuilder res = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(asset.getMimeType()))
                .header("Cache-Control", "public, max-age=86400")
                // Stops browsers guessing a different type from the content.
                .header("X-Content-Type-Options", "nosniff")
                .contentLength(body.contentLength());
        if ("image/svg+xml".equals(asset.getMimeType())) {
            // An SVG can carry <script>; "sandbox" disables scripts if someone opens the file URL directly.
            res.header("Content-Security-Policy", "sandbox");
        }
        return res.body(body);
    }
}
