package dev.aquilacms.cms.types;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsOptions;
import dev.aquilacms.cms.content.CmsRecordBase;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.content.SoftDeletion;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.records.RecordFieldCheck;
import dev.aquilacms.cms.records.RecordScanner;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.beans.PropertyDescriptor;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.hibernate.annotations.JdbcTypeCode;
import org.springframework.beans.BeanUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * Turns an entity class into a {@link CmsTypeDescriptor} using plain reflection, and describes the fields of a record
 * class the same way for {@link RecordScanner}. This is the one place that reads {@code @CmsType}/{@code @CmsField};
 * every rule for them is checked here, and a broken one fails with an {@link AquilaStartupException} naming
 * the class (and field), so a mistake stops startup instead of surfacing as a 500 later.
 *
 * <p>Spring's {@link AnnotatedElementUtils} is used rather than {@code getAnnotation}: it honours {@code @Inherited}
 * and meta-annotations, so a base class's {@code @CmsType} counts for its subclasses.
 */
public final class CmsTypeScanner {

    // Lower-case words and digits joined by single hyphens, as in blog-post.
    private static final Pattern API_ID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    /**
     * Query parameters with a meaning of their own in the admin list ({@code q, status, sort, offset, limit}) and the
     * public API ({@code sort, offset, limit}). Every other parameter is an equality filter named after a field, so a
     * field with one of these names could never be filtered on: {@code ?sort=x} would sort.
     */
    static final Set<String> RESERVED_NAMES = Set.of("q", "status", "sort", "offset", "limit");

    private CmsTypeScanner() {
    }

    /**
     * What the scanner has to ask others, because a class alone doesn't tell.
     *
     * @param linkTargets maps a link field's target class to the class to link to, or null when it isn't a
     *                    {@code @CmsType}
     * @param beansOf     the names of the beans of a class that Spring would have to choose between, for
     *                    {@code @CmsField(options = ...)}
     * @param recordsOf   the record type names a {@code List<X>} of records may hold, given {@code Class.field} (for
     *                    messages) and X
     */
    public record Lookups(Function<Class<?>, Class<? extends Model>> linkTargets,
            Function<Class<?>, List<String>> beansOf, BiFunction<String, Class<?>, List<String>> recordsOf) {
    }

    /** What the Java type of a field says about it; the annotations add the rest. */
    private record Kind(CmsFieldType type, boolean integer, Class<? extends Model> linkTarget,
            Class<? extends Enum<?>> enumType, List<String> records, boolean mixed) {

        /** A kind that its field type describes in full. */
        static Kind of(CmsFieldType type) {
            return new Kind(type, false, null, null, List.of(), false);
        }

        /** A {@code LINK} or {@code LINKS} to this target. */
        static Kind link(CmsFieldType type, Class<? extends Model> target) {
            return new Kind(type, false, target, null, List.of(), false);
        }
    }

    /**
     * Describes one content type: checks its {@code @CmsType}, reads its own fields and those of each extension, and
     * checks the rules that span fields (a name only once, exactly one title, a String, on the entity itself, and the
     * embedded field of each capability).
     *
     * @param extensions the type's extensions (from the entity registry), in order
     */
    public static CmsTypeDescriptor describe(Class<? extends Model> entityClass, List<ExtensionInfo> extensions,
            Lookups lookups) {
        String where = entityClass.getName();
        if (!Model.class.isAssignableFrom(entityClass)) {
            throw new AquilaStartupException(where + " is a @CmsType but does not extend dev.aquilacms.core.Model");
        }
        CmsType cms = AnnotatedElementUtils.findMergedAnnotation(entityClass, CmsType.class);
        if (cms == null) {
            throw new AquilaStartupException(where + " has no @CmsType");
        }
        if (!API_ID.matcher(cms.apiId()).matches()) {
            throw new AquilaStartupException(where + ": apiId '" + cms.apiId() + "' must be lower-case words joined "
                    + "by single hyphens (like 'blog-post'), matching " + API_ID.pattern());
        }

        // Own fields, then each extension's. A name may appear only once across all of them, because the CMS
        // keeps them in one flat JSON object (the item's data, the form errors, the revision).
        List<CmsFieldDescriptor> own = scan(entityClass, lookups);
        List<CmsFieldDescriptor> all = new ArrayList<>(own);
        List<SectionDescriptor> sections = new ArrayList<>();
        sections.add(new SectionDescriptor(null, own.stream().map(CmsFieldDescriptor::name).toList()));

        for (ExtensionInfo ext : extensions) {
            Class<? extends Model> extClass = ext.extensionClass();
            if (AnnotatedElementUtils.hasAnnotation(extClass, CmsType.class)) {
                throw new AquilaStartupException(extClass.getName() + " is an @Extends class and must not carry "
                        + "@CmsType: it is part of " + where);
            }
            List<CmsFieldDescriptor> extFields = scan(extClass, lookups);
            for (CmsFieldDescriptor f : extFields) {
                if (f.title()) {
                    throw new AquilaStartupException(extClass.getName() + "." + f.name()
                            + ": the title field must be on " + where + " itself, not on an extension");
                }
                if (all.stream().anyMatch(o -> o.name().equals(f.name()))) {
                    throw new AquilaStartupException(extClass.getName() + "." + f.name() + " clashes with a field "
                            + "of the same name on " + where + " or another extension; field names are shared");
                }
                all.add(f);
            }
            if (!extFields.isEmpty()) {
                sections.add(new SectionDescriptor(extClass, extFields.stream().map(CmsFieldDescriptor::name).toList()));
            }
        }

        List<CmsFieldDescriptor> titles = own.stream().filter(CmsFieldDescriptor::title).toList();
        if (titles.size() != 1) {
            throw new AquilaStartupException(where + " needs exactly one @CmsField(title = true), found "
                    + titles.size());
        }
        CmsFieldDescriptor title = titles.get(0);
        if (title.javaType() != String.class) {
            throw new AquilaStartupException(where + "." + title.name() + ": the title field must be a String");
        }

        // The CMS's queries reach the capability columns by attribute name (root.get("publication") in the Criteria
        // API), so a misnamed embedded field would only fail at the first list, as a 500.
        if (Publishable.class.isAssignableFrom(entityClass)) {
            requireEmbedded(entityClass, "Publishable", "publication", Publication.class);
        }
        if (SoftDeletable.class.isAssignableFrom(entityClass)) {
            requireEmbedded(entityClass, "SoftDeletable", "softDeletion", SoftDeletion.class);
        }

        return new CmsTypeDescriptor(cms.apiId(), entityClass, Publishable.class.isAssignableFrom(entityClass),
                SoftDeletable.class.isAssignableFrom(entityClass), cms.publicApi(), title.name(),
                blankToNull(cms.defaultSort()), blankToNull(cms.name()), blankToNull(cms.plural()),
                List.copyOf(all), List.copyOf(sections), List.copyOf(extensions));
    }

    /** The {@code @CmsField}s of a record class, in display order. {@link RecordScanner} checks the class itself. */
    public static List<CmsFieldDescriptor> describeRecordFields(Class<? extends RecordModel> recordClass,
            Lookups lookups) {
        return List.copyOf(scan(recordClass, lookups));
    }

    /** The {@code @CmsField}s of one class and its superclasses, ordered by {@code order} then declaration. */
    private static List<CmsFieldDescriptor> scan(Class<?> beanClass, Lookups lookups) {
        // Walk up to Model (or RecordModel), then reverse, so superclass fields come before the subclass's (like the
        // column order in a table created from a base class).
        List<Class<?>> chain = new ArrayList<>();
        for (Class<?> c = beanClass; c != null && c != Model.class && c != RecordModel.class && c != Object.class;
                c = c.getSuperclass()) {
            chain.add(0, c);
        }
        List<CmsFieldDescriptor> result = new ArrayList<>();
        for (Class<?> c : chain) {
            for (Field f : c.getDeclaredFields()) {
                CmsField ann = AnnotatedElementUtils.findMergedAnnotation(f, CmsField.class);
                if (ann != null) {
                    result.add(describeField(f, ann, beanClass, lookups));
                }
            }
        }
        // List.sort is stable, so equal orders (the default) keep declaration order.
        result.sort(Comparator.comparingInt(CmsFieldDescriptor::order));
        return result;
    }

    /**
     * Describes one {@code @CmsField} and checks every rule for a single field: its name, its getter and setter, its
     * type, its options and its flags. {@code beanClass} is the class being scanned, which becomes the field's owner
     * also when a superclass declares the field.
     */
    private static CmsFieldDescriptor describeField(Field f, CmsField ann, Class<?> beanClass, Lookups lookups) {
        String where = beanClass.getName() + "." + f.getName();
        Class<?> javaType = f.getType();
        boolean inRecord = RecordModel.class.isAssignableFrom(beanClass);

        if (inRecord && f.getName().startsWith("_")) {
            throw new AquilaStartupException(where + ": names starting with '_' are reserved for the CMS's own keys in "
                    + "a stored record (_type, _id, _refs); rename the Java field");
        }

        // The CMS reads and writes through getters/setters (BeanWrapper), not the field.
        PropertyDescriptor pd = BeanUtils.getPropertyDescriptor(beanClass, f.getName());
        if (pd == null || pd.getReadMethod() == null || pd.getWriteMethod() == null
                || !Modifier.isPublic(pd.getReadMethod().getModifiers())
                || !Modifier.isPublic(pd.getWriteMethod().getModifiers())) {
            throw new AquilaStartupException(where + ": a @CmsField needs a public getter and setter");
        }

        // Nothing filters on what is inside a record, so there these names are free.
        if (!inRecord && RESERVED_NAMES.contains(f.getName())) {
            throw new AquilaStartupException(where + ": the name '" + f.getName() + "' is reserved for list queries "
                    + "(q, status, sort, offset, limit), so it could not be filtered on; rename the Java field");
        }

        Kind kind = inRecord ? recordKind(where, f, lookups) : entityKind(where, f, lookups);
        CmsFieldType type = kind.type();

        // An explicit type only chooses between the String flavours.
        if (ann.type() != CmsFieldType.INFER) {
            boolean stringFlavour = ann.type() == CmsFieldType.TEXT || ann.type() == CmsFieldType.LONG_TEXT
                    || ann.type() == CmsFieldType.RICH_TEXT;
            if (type != CmsFieldType.TEXT || !stringFlavour) {
                throw new AquilaStartupException(where + ": type = " + ann.type() + " is only valid on a String "
                        + "field (as TEXT, LONG_TEXT or RICH_TEXT)");
            }
            type = ann.type();
        }

        // Options from a bean turn a String field into a select.
        Class<? extends CmsOptions> optionsSource = null;
        if (ann.options() != CmsOptions.class) {
            if (javaType != String.class) {
                throw new AquilaStartupException(where + ": a field with options = " + ann.options().getName()
                        + " must be a String");
            }
            if (ann.type() != CmsFieldType.INFER) {
                throw new AquilaStartupException(where + ": options makes the field a select, so remove type = "
                        + ann.type());
            }
            List<String> beans = lookups.beansOf().apply(ann.options());
            if (beans.isEmpty()) {
                throw new AquilaStartupException(where + ": options names " + ann.options().getName()
                        + ", but there is no bean of that class; declare it with @Component or a @Bean method");
            }
            if (beans.size() > 1) {
                throw new AquilaStartupException(where + ": options names " + ann.options().getName()
                        + ", but there are " + beans.size() + " beans of that class (" + String.join(", ", beans)
                        + ") and Spring can't choose between them; keep one, or mark one @Primary");
            }
            type = CmsFieldType.SELECT;
            optionsSource = ann.options();
        }

        boolean stringKind = type == CmsFieldType.TEXT || type == CmsFieldType.LONG_TEXT
                || type == CmsFieldType.RICH_TEXT;
        if (inRecord || type == CmsFieldType.REPEATER) {
            refuseListFlags(where, ann, inRecord ? "inside a record" : "on a list of records");
        }
        if (ann.searchable() && !stringKind) {
            throw new AquilaStartupException(where + ": searchable is only for String fields");
        }
        if (ann.filterable() && type != CmsFieldType.SELECT && type != CmsFieldType.BOOLEAN
                && type != CmsFieldType.LINK) {
            throw new AquilaStartupException(where + ": filterable is only for enum, options, boolean and link fields");
        }

        // Bean Validation annotations are read here only to describe the form; the Validator enforces them.
        boolean required = has(f, NotBlank.class) || has(f, NotNull.class) || has(f, NotEmpty.class);
        Integer maxLength = null;
        if (stringKind) {
            maxLength = maxLength(f, inRecord);
        } else if (type == CmsFieldType.REPEATER && !inRecord) {
            maxLength = recordsColumnLength(where, f);
        }
        BigDecimal min = null;
        BigDecimal max = null;
        if (f.isAnnotationPresent(Min.class)) {
            min = BigDecimal.valueOf(f.getAnnotation(Min.class).value());
        } else if (f.isAnnotationPresent(DecimalMin.class)) {
            min = new BigDecimal(f.getAnnotation(DecimalMin.class).value());
        }
        if (f.isAnnotationPresent(Max.class)) {
            max = BigDecimal.valueOf(f.getAnnotation(Max.class).value());
        } else if (f.isAnnotationPresent(DecimalMax.class)) {
            max = new BigDecimal(f.getAnnotation(DecimalMax.class).value());
        }

        return new CmsFieldDescriptor(f.getName(), type, beanClass, javaType, required, maxLength, min, max,
                kind.integer(),
                ann.title(), ann.listed(), ann.searchable(), ann.filterable(), ann.order(),
                blankToNull(ann.label()), blankToNull(ann.help()), kind.enumType(), optionsSource,
                kind.linkTarget(), f, kind.records(), kind.mixed());
    }

    /** The kind of an entity's field, from its Java type and its JPA annotations. */
    private static Kind entityKind(String where, Field f, Lookups lookups) {
        Class<?> javaType = f.getType();
        if (has(f, CmsRecords.class)) {
            return repeater(where, RecordScanner.elementType(where, f), lookups);
        }
        if (has(f, OneToOne.class) || has(f, OneToMany.class)) {
            // Only the owning-side @ManyToOne / @ManyToMany write a column or join row when BeanWrapper sets the
            // field. A @OneToMany/@OneToOne can be an inverse side, where edits would be silently lost.
            throw new AquilaStartupException(where + ": a @CmsField association must be @ManyToOne or @ManyToMany, "
                    + "not @OneToOne or @OneToMany");
        }
        if (has(f, ManyToOne.class)) {
            // Single association: a media asset or a link to another content type.
            return javaType == MediaAsset.class ? Kind.of(CmsFieldType.MEDIA)
                    : Kind.link(CmsFieldType.LINK, linkTarget(where, javaType, lookups));
        }
        if (has(f, ManyToMany.class)) {
            Class<?> element = listElement(where, f);
            if (element != MediaAsset.class) {
                return Kind.link(CmsFieldType.LINKS, linkTarget(where, element, lookups));
            }
            // Without @OrderColumn Hibernate maps an unordered "bag", so the gallery order is lost on reload.
            if (!has(f, OrderColumn.class)) {
                throw new AquilaStartupException(where + ": a List<MediaAsset> needs @OrderColumn to keep its order");
            }
            return Kind.of(CmsFieldType.MEDIA_LIST);
        }
        if (has(f, ElementCollection.class)) {
            if (listElement(where, f) != String.class) {
                throw new AquilaStartupException(where + ": an @ElementCollection field must be a List<String> (tags)");
            }
            return Kind.of(CmsFieldType.TAGS);
        }
        requireCmsRecords(where, f);
        return plainKind(where, f);
    }

    /**
     * The kind of a field inside a record. A record is data in a column and has no JPA annotations to go by, so the
     * Java type says it all: {@link MediaRef} and {@link LinkRef} stand where an entity has an association.
     */
    private static Kind recordKind(String where, Field f, Lookups lookups) {
        refuseEntity(where, f, lookups);
        if (has(f, CmsRecords.class)) { // not needed inside a record, where nothing is mapped to a column, but harmless
            return repeater(where, RecordScanner.elementType(where, f), lookups);
        }
        if (f.getType() == MediaRef.class) {
            return Kind.of(CmsFieldType.MEDIA);
        }
        if (f.getType() == LinkRef.class) {
            return Kind.link(CmsFieldType.LINK, refTarget(where, f.getGenericType(), lookups));
        }
        if (f.getGenericType() instanceof ParameterizedType list && list.getRawType() == List.class) {
            Type element = list.getActualTypeArguments()[0];
            if (element == String.class) {
                return Kind.of(CmsFieldType.TAGS);
            }
            if (element == MediaRef.class) {
                return Kind.of(CmsFieldType.MEDIA_LIST);
            }
            if (element == LinkRef.class || element instanceof ParameterizedType p && p.getRawType() == LinkRef.class) {
                return Kind.link(CmsFieldType.LINKS, refTarget(where, element, lookups));
            }
            if (element instanceof Class<?> c && couldBeRecord(c)) {
                return repeater(where, c, lookups);
            }
        }
        return plainKind(where, f);
    }

    /** An association, as one writes it on an entity, can't be in a record: this names what to use in its place. */
    private static void refuseEntity(String where, Field f, Lookups lookups) {
        boolean list = f.getGenericType() instanceof ParameterizedType p && p.getRawType() == List.class;
        Type type = list ? ((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0] : f.getType();
        if (!(type instanceof Class<?> c)) {
            return;
        }
        String ref = c == MediaAsset.class ? "MediaRef"
                : Model.class.isAssignableFrom(c) && lookups.linkTargets().apply(c) != null
                        ? "LinkRef<" + c.getSimpleName() + ">" : null;
        if (ref != null) {
            throw new AquilaStartupException(where + ": a record is data in a column, so it can't hold the entity "
                    + c.getSimpleName() + ", only its id; declare the field as "
                    + (list ? "List<" + ref + ">" : ref));
        }
    }

    /** The kinds that need nothing but the Java type, the same on an entity and in a record. */
    @SuppressWarnings("unchecked")
    private static Kind plainKind(String where, Field f) {
        Class<?> javaType = f.getType();
        if (javaType == String.class) {
            return Kind.of(CmsFieldType.TEXT);
        }
        if (javaType == Integer.class || javaType == int.class || javaType == Long.class || javaType == long.class) {
            return new Kind(CmsFieldType.NUMBER, true, null, null, List.of(), false);
        }
        if (javaType == BigDecimal.class || javaType == Double.class || javaType == double.class) {
            return Kind.of(CmsFieldType.NUMBER);
        }
        if (javaType == Boolean.class || javaType == boolean.class) {
            return Kind.of(CmsFieldType.BOOLEAN);
        }
        if (javaType == LocalDate.class) {
            return Kind.of(CmsFieldType.DATE);
        }
        if (javaType == Instant.class) {
            return Kind.of(CmsFieldType.DATE_TIME);
        }
        if (javaType.isEnum()) {
            return new Kind(CmsFieldType.SELECT, false, null, (Class<? extends Enum<?>>) javaType, List.of(), false);
        }
        throw new AquilaStartupException(where + ": the CMS cannot map a field of type " + javaType.getName());
    }

    /** A list of records: asks {@code recordsOf} for the record type names a {@code List<element>} may hold. */
    private static Kind repeater(String where, Class<?> element, Lookups lookups) {
        return new Kind(CmsFieldType.REPEATER, false, null, null, lookups.recordsOf().apply(where, element),
                element.isAnnotationPresent(CmsRecordBase.class));
    }

    /**
     * Fails for a {@code List<X>} that can only be meant as a list of records but lacks {@link CmsRecords}. A list with
     * a JPA annotation that says how it is stored is meant as something else, and has its own messages. Public
     * because Hibernate must not see such a field first: it stops with advice that doesn't fit (see
     * {@link RecordFieldCheck}).
     */
    public static void requireCmsRecords(String where, Field f) {
        if (has(f, ElementCollection.class) || has(f, ManyToMany.class) || has(f, OneToMany.class)
                || has(f, ManyToOne.class) || has(f, OneToOne.class)) {
            return;
        }
        if (!has(f, CmsRecords.class) && f.getGenericType() instanceof ParameterizedType list
                && list.getRawType() == List.class && list.getActualTypeArguments()[0] instanceof Class<?> element
                && couldBeRecord(element)) {
            throw new AquilaStartupException(where + ": add @CmsRecords to store this list of "
                    + element.getSimpleName() + " as records in one column"
                    + (RecordModel.class.isAssignableFrom(element) || element.isInterface() ? ""
                            : ", and make " + element.getSimpleName() + " extend " + RecordModel.class.getName()));
        }
    }

    /** Whether a class can be meant as a record: a class of the site's or a module's own that isn't something else. */
    private static boolean couldBeRecord(Class<?> c) {
        return !c.isPrimitive() && !c.isArray() && !c.isEnum() && !c.getName().startsWith("java.")
                && !Model.class.isAssignableFrom(c) && !has(c, Entity.class) && !has(c, Embeddable.class)
                && c != MediaRef.class && c != LinkRef.class;
    }

    /** Fails if the field sets title, listed, searchable or filterable; {@code place} is where that isn't available. */
    private static void refuseListFlags(String where, CmsField ann, String place) {
        String flag = ann.title() ? "title" : ann.listed() ? "listed" : ann.searchable() ? "searchable"
                : ann.filterable() ? "filterable" : null;
        if (flag != null) {
            throw new AquilaStartupException(where + ": " + flag + " is not available " + place + "; remove it");
        }
    }

    /**
     * The longest string the field may hold: {@code @Size(max)} if given, else what the database column holds, so an
     * over-long value is a field error instead of a failed INSERT. The column length is {@code @Column(length)}, or
     * JPA's default of 255. A column whose type the entity spells out itself has no limit the CMS can know, so it gets
     * none: {@code @Lob}, {@code @Column(columnDefinition = "text")}, or Hibernate's
     * {@code @JdbcTypeCode(SqlTypes.LONG32VARCHAR)} (there {@code length} is ignored by the mapping).
     */
    private static Integer maxLength(Field f, boolean inRecord) {
        Size size = f.getAnnotation(Size.class);
        if (size != null && size.max() != Integer.MAX_VALUE) {
            return size.max();
        }
        return inRecord ? null : columnLength(f); // a value inside a record has no column of its own
    }

    /**
     * The length of the field's column: {@code @Column(length)}, or 255 without {@code @Column}. Null when the entity
     * spells out the column's type itself (see {@link #maxLength}).
     */
    private static Integer columnLength(Field f) {
        Column column = f.getAnnotation(Column.class);
        if (f.isAnnotationPresent(Lob.class) || f.isAnnotationPresent(JdbcTypeCode.class)
                || column != null && !column.columnDefinition().isBlank()) {
            return null;
        }
        return column != null ? column.length() : 255;
    }

    /**
     * How much JSON the column of a list of records holds. The CMS must know it to answer "too long" instead of letting
     * the INSERT fail, and JPA's silent default of 255 is hardly ever meant, so {@code @Column} is required.
     * ({@code @Size} on such a field counts records, not characters.)
     */
    private static Integer recordsColumnLength(String where, Field f) {
        Integer length = f.isAnnotationPresent(Column.class) ? columnLength(f) : null;
        if (length == null) {
            throw new AquilaStartupException(where + ": the CMS must know how long the column of a list of records is; "
                    + "add @Column(length = N) and make the column varchar(N) (without @Lob, @JdbcTypeCode or "
                    + "columnDefinition)");
        }
        return length;
    }

    /**
     * A capability's embedded field must be a persistent field of exactly that name and type, on the class or a
     * superclass: Hibernate maps fields by their Java name (field access, because {@code Model}'s {@code @Id} is on a
     * field), and a {@code transient} or {@code @Transient} field isn't mapped at all.
     */
    private static void requireEmbedded(Class<?> entityClass, String capability, String name, Class<?> embeddable) {
        for (Class<?> c = entityClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equals(name) && f.getType() == embeddable && !Modifier.isStatic(f.getModifiers())
                        && !Modifier.isTransient(f.getModifiers()) && !has(f, Transient.class)) {
                    return;
                }
            }
        }
        throw new AquilaStartupException(entityClass.getName() + " implements " + capability + " but has no "
                + "persistent field '" + name + "' of type " + embeddable.getSimpleName() + ": the CMS queries its "
                + "columns by that name. Declare @Embedded private " + embeddable.getSimpleName() + " " + name
                + " = new " + embeddable.getSimpleName() + "();");
    }

    /** Whether the element carries the annotation, also through a meta-annotation (see the class comment). */
    private static boolean has(AnnotatedElement f, Class<? extends java.lang.annotation.Annotation> annotation) {
        return AnnotatedElementUtils.hasAnnotation(f, annotation);
    }

    /** The {@code X} of a {@code List<X>} field; generics survive in the field's declaration, not in its raw type. */
    private static Class<?> listElement(String where, Field f) {
        if (f.getGenericType() instanceof ParameterizedType p && List.class == p.getRawType()
                && p.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        throw new AquilaStartupException(where + ": a collection field must be declared as List<X> with a concrete X");
    }

    /** The target of a {@code LinkRef<T>}, which only the field's declaration knows. */
    private static Class<? extends Model> refTarget(String where, Type linkRef, Lookups lookups) {
        if (linkRef instanceof ParameterizedType p && p.getActualTypeArguments()[0] instanceof Class<?> target) {
            return linkTarget(where, target, lookups);
        }
        throw new AquilaStartupException(where + ": a link must say what it links to; declare it as LinkRef<X> with X "
                + "a @CmsType");
    }

    /** The class a link to {@code target} leads to; fails when that is not a {@code @CmsType}. */
    private static Class<? extends Model> linkTarget(String where, Class<?> target, Lookups lookups) {
        Class<? extends Model> resolved = lookups.linkTargets().apply(target);
        if (resolved == null) {
            throw new AquilaStartupException(where + ": links to " + target.getName() + ", which is not a @CmsType");
        }
        return resolved;
    }

    /** An annotation's element can't be null, so blank is how it says "not given"; the descriptors hold null for it. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
