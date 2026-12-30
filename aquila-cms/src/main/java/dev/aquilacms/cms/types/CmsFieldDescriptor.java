package dev.aquilacms.cms.types;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsOptions;
import dev.aquilacms.core.Model;
import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the CMS knows about one {@code @CmsField}, read once at startup from the Java field, its JPA mapping and
 * its Bean Validation annotations. Immutable, so the engine can share it between requests without locking.
 *
 * @param owner      the entity or extension class the field belongs to; for a field inside a record, the record class
 * @param javaType   the field's declared Java type (for a list field, the list type; see {@code linkTarget} and
 *                   {@code field.getGenericType()} for the element)
 * @param required   whether the field carries {@code @NotBlank}, {@code @NotNull} or {@code @NotEmpty}; read only to
 *                   describe the form, the Validator enforces it
 * @param maxLength  for text: the longest string the field may hold, from {@code @Size(max)} or the column's length,
 *                   null when the CMS can't know it; for a {@code REPEATER} on an entity: how much JSON its column
 *                   holds; otherwise null
 * @param min        from {@code @Min} or {@code @DecimalMin}; null without either
 * @param max        from {@code @Max} or {@code @DecimalMax}; null without either
 * @param integer    for {@code NUMBER}: whether the Java type is a whole number ({@code Integer}, {@code Long} or
 *                   their primitives)
 * @param labelFallback {@code @CmsField(label)}, used when the messages file has no label; null when blank
 * @param helpFallback  {@code @CmsField(help)}, used when the messages file has no help text; null when blank
 * @param linkTarget for {@code LINK}/{@code LINKS}: the <em>active</em> class of the target (it resolves a replaced
 *                   default to the site's class); otherwise null
 * @param enumType   for {@code SELECT} from an enum: the enum class; otherwise null
 * @param optionsSource for {@code SELECT} from a bean: the {@link CmsOptions} class; otherwise null
 * @param field      the reflected Java field, kept so later code can read and write it through a bean wrapper
 * @param records    for {@code REPEATER}: the record type names the list may hold, sorted (their descriptors are in
 *                   {@code CmsRecordRegistry}); otherwise empty
 * @param mixed      for {@code REPEATER}: whether it is a list of a {@code @CmsRecordBase}, whose records may be of
 *                   several classes
 */
public record CmsFieldDescriptor(String name, CmsFieldType type, Class<?> owner, Class<?> javaType,
        boolean required, Integer maxLength, BigDecimal min, BigDecimal max, boolean integer, boolean title,
        boolean listed, boolean searchable, boolean filterable, int order, String labelFallback, String helpFallback,
        Class<? extends Enum<?>> enumType, Class<? extends CmsOptions> optionsSource,
        Class<? extends Model> linkTarget, java.lang.reflect.Field field,
        List<String> records, boolean mixed) {

    private static final Set<CmsFieldType> SIMPLE = EnumSet.of(CmsFieldType.TEXT, CmsFieldType.LONG_TEXT,
            CmsFieldType.NUMBER, CmsFieldType.BOOLEAN, CmsFieldType.DATE, CmsFieldType.DATE_TIME,
            CmsFieldType.SELECT, CmsFieldType.LINK);

    /** True when the value is a single column, so a query can filter and sort on it directly. */
    public boolean isSimple() {
        return SIMPLE.contains(type);
    }

    /** The value to set for {@code value}: a primitive field ({@code int}) can't hold null, so null becomes its zero. */
    public Object nullSafe(Object value) {
        return value == null && javaType.isPrimitive() ? Array.get(Array.newInstance(javaType, 1), 0) : value;
    }
}
