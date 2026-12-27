package dev.aquilacms.cms.content;

import dev.aquilacms.cms.records.RecordListType;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.hibernate.annotations.Type;

/**
 * Stores a {@code List} of records (see {@link RecordModel}) as JSON text in this field's own column:
 *
 * <pre>{@code
 * @CmsRecords
 * @Column(length = 20000)
 * private List<AuthorLink> links = new ArrayList<>();
 * }</pre>
 *
 * with {@code links varchar(20000)} in the migration. An empty list is stored as {@code null}.
 *
 * <p>{@code @Type} is Hibernate's "convert this field with that class": {@link RecordListType} makes JSON of the list
 * when Hibernate writes the row, and records of the JSON when it reads one. Hibernate also looks for {@code @Type} on
 * the annotations a field carries, so a site writes only {@code @CmsRecords} and never sees the Hibernate part.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@Type(RecordListType.class)
public @interface CmsRecords {
}
