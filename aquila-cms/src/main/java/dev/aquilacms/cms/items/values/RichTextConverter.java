package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.service.RichTextSanitizer;
import dev.aquilacms.cms.service.SanitizedHtml;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.util.Optional;
import java.util.Set;

/** {@code richText}: HTML that always passes through the sanitiser (the XSS boundary) before it is stored. */
public class RichTextConverter implements FieldConverter {

    // ReadContext carries no sanitiser, so the one read-side job (making image URLs absolute) uses the injected bean;
    // writes use the one on the WriteContext. Constructor injection: Spring passes the RichTextSanitizer bean in.
    private final RichTextSanitizer sanitizer;

    public RichTextConverter(RichTextSanitizer sanitizer) {
        this.sanitizer = sanitizer;
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.RICH_TEXT);
    }

    /** The stored HTML as it is for the admin; for the public API, with the URLs of library images made absolute. */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        if (entityValue == null || ctx.mode() == ReadMode.ADMIN) {
            return entityValue;
        }
        return sanitizer.absolutize((String) entityValue, ctx.publicBaseUrl());
    }

    /**
     * Cleans the HTML and adds the library images found in it to {@link WriteContext#richTextMedia()}. HTML with
     * nothing left after cleaning becomes null; anything but a string, or cleaned HTML over the maximum length, is
     * refused.
     */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return null;
        }
        if (!(requestValue instanceof String s)) {
            throw new FieldValueException("must be text");
        }
        // em.find returns null for an unknown id; the sanitiser then drops that image.
        SanitizedHtml clean = ctx.sanitizer().sanitize(s,
                id -> Optional.ofNullable(ctx.em().find(MediaAsset.class, id)));
        // The sanitised HTML is what gets stored, so that is what the column has to hold.
        TextConverter.checkLength(clean.html(), f);
        ctx.richTextMedia().addAll(clean.mediaIds());
        return clean.html().isEmpty() ? null : clean.html();
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue;
    }
}
