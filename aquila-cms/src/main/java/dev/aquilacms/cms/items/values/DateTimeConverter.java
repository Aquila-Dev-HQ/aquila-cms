package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * {@code dateTime}: an {@link Instant}. Requests must carry an offset ({@code ...Z} or {@code +01:00}) so the moment is
 * unambiguous; it is stored and shown as UTC.
 */
public class DateTimeConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.DATE_TIME);
    }

    /** The moment in UTC as {@code Instant.toString()} writes it, ending in {@code Z}. */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        return entityValue == null ? null : entityValue.toString();
    }

    /** Null or a blank string clears the field; anything but a date-time string with an offset is refused. */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null || requestValue instanceof String s && s.isBlank()) {
            return null;
        }
        if (requestValue instanceof String s) {
            try {
                // Microseconds is all the column stores, so a value applied now equals the same row reloaded later.
                return OffsetDateTime.parse(s).toInstant().truncatedTo(ChronoUnit.MICROS);
            } catch (DateTimeParseException e) {
                // fall through
            }
        }
        throw new FieldValueException("must be an ISO-8601 date-time with offset");
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return read(entityValue, f, null);
    }
}
