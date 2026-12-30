package dev.aquilacms.cms.records;

import dev.aquilacms.cms.content.CmsRecords;
import java.io.Serializable;
import java.lang.reflect.Field;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Objects;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.usertype.UserType;
import org.hibernate.usertype.UserTypeCreationContext;

/**
 * Tells Hibernate how to keep a {@link CmsRecords} list in one character column. A {@code UserType} is Hibernate's
 * interface for a mapping written by hand: {@link #nullSafeGet} makes the Java value from the column's, and
 * {@link #nullSafeSet} the column's from the Java value. The JSON itself is {@link RecordCodec}'s work.
 *
 * <p>Hibernate, not Spring, creates these objects, one per annotated field, so nothing can be injected here;
 * {@link RecordRegistries} is how they reach the record classes.
 *
 * <p>The other methods exist for change detection. Hibernate has no "this was modified" call: when it loads an entity
 * it keeps a copy of every value ({@link #deepCopy}), and at the end of the transaction it writes the entity if a value
 * no longer {@linkplain #equals(List, List) equals} its copy. Copying and comparing through the JSON means that a
 * setter called on one record inside the list is noticed too. The JSON also holds the records that could not be read
 * (see {@link RecordList}), so every copy carries them, and they never look like a change.
 */
public class RecordListType implements UserType<List<?>> {

    // The X of the field's List<X>.
    private final Class<?> elementType;
    private final RecordCodec codec;

    /**
     * Called by Hibernate while it starts, once per field, with the field the annotation is on: that is where X comes
     * from. It has to be this constructor: for a type class without one, Hibernate makes a single object and shares it
     * among all the fields, and every list would get the X of the last field.
     *
     * <p>Only the shape {@code List<X>} is checked here, because this type can't work without an X. Whether X makes a
     * good record class is checked right after Hibernate has started, by {@link RecordScanner}.
     */
    public RecordListType(CmsRecords annotation, UserTypeCreationContext context) {
        Field field = (Field) context.getMemberDetails().toJavaMember(); // @CmsRecords can only be put on a field
        String where = field.getDeclaringClass().getName() + "." + field.getName();
        this.elementType = RecordScanner.elementType(where, field);
        this.codec = new RecordCodec(() -> RecordRegistries.knowing(elementType));
    }

    /** The column holds text: the JSON. */
    @Override
    public int getSqlType() {
        return Types.VARCHAR;
    }

    @Override
    @SuppressWarnings("unchecked") // there is no List<?>.class to return
    public Class<List<?>> returnedClass() {
        return (Class<List<?>>) (Class<?>) List.class;
    }

    /** Reads the column's JSON into a {@link RecordList}; SQL null gives an empty list. */
    @Override
    public List<?> nullSafeGet(ResultSet rs, int position, WrapperOptions options) throws SQLException {
        return codec.decode(rs.getString(position), elementType);
    }

    /** Writes the list as JSON, or SQL null when there is nothing to store. */
    @Override
    public void nullSafeSet(PreparedStatement st, List<?> value, int position, WrapperOptions options)
            throws SQLException {
        String json = codec.encode(value, elementType);
        if (json == null) {
            st.setNull(position, Types.VARCHAR);
        } else {
            st.setString(position, json);
        }
    }

    /** Equal when both lists give the same JSON, so a change inside one record counts as a change of the list. */
    @Override
    public boolean equals(List<?> x, List<?> y) {
        return x == y || Objects.equals(codec.encode(x, elementType), codec.encode(y, elementType));
    }

    /** The hash of the JSON, which keeps it in step with {@link #equals(List, List)}. */
    @Override
    public int hashCode(List<?> x) {
        return Objects.hashCode(codec.encode(x, elementType));
    }

    /** A separate copy, made by writing the list to JSON and reading it back; it carries the unread records too. */
    @Override
    public List<?> deepCopy(List<?> value) {
        return value == null ? null : codec.decode(codec.encode(value, elementType), elementType);
    }

    /** True: a list changes in place, so Hibernate has to compare it with its copy to see a change. */
    @Override
    public boolean isMutable() {
        return true;
    }

    /**
     * The form kept in Hibernate's second-level cache, if a site turns that on (loaded rows kept and shared between
     * requests): the JSON. Never null, because Hibernate would then cache the list itself.
     */
    @Override
    public Serializable disassemble(List<?> value) {
        String json = codec.encode(value, elementType);
        return json == null ? "[]" : json;
    }

    /** The list again, from the JSON that {@link #disassemble} put in the cache. */
    @Override
    public List<?> assemble(Serializable cached, Object owner) {
        return codec.decode((String) cached, elementType);
    }
}
