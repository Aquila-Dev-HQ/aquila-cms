package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import java.util.Optional;
import org.springframework.beans.PropertyAccessorFactory;

/**
 * Small helpers about a linked item that the link converters and the {@code ItemBinder} share: its title, whether the
 * public may see it, and how to read an id from a request value.
 */
public final class LinkTargets {

    private LinkTargets() {}

    /**
     * The value of the item's title field, or null. Spring's {@code BeanWrapper} reads a property by name through its
     * getter; it also works on a Hibernate lazy proxy, which loads the row on first access.
     */
    public static String title(CmsTypeRegistry types, Model entity) {
        Optional<CmsTypeDescriptor> type = types.forClass(entity.getClass());
        if (type.isEmpty() || type.get().titleField() == null) {
            return null;
        }
        Object v = PropertyAccessorFactory.forBeanPropertyAccess(entity).getPropertyValue(type.get().titleField());
        return v == null ? null : v.toString();
    }

    /**
     * The public API may show an item whose type it serves (other types answer as if they didn't exist,
     * so a link to one must not leak its id and title either), that is not trashed, and (when it has a
     * draft stage) is published. An entity the CMS doesn't manage is never public. {@code forClass} walks up from a
     * Hibernate lazy proxy's generated subclass to the entity, so a lazy link target needs no unwrapping.
     */
    public static boolean visibleInPublic(CmsTypeRegistry types, Model target) {
        if (!types.forClass(target.getClass()).map(CmsTypeDescriptor::isPublic).orElse(false)) {
            return false;
        }
        if (target instanceof SoftDeletable s && s.isTrashed()) {
            return false;
        }
        return !(target instanceof Publishable p) || p.getPublication().isPublished();
    }

    /** The core of "trashed items don't exist" for writes: a trashed target can't be linked to. */
    public static boolean isTrashed(Object target) {
        return target instanceof SoftDeletable s && s.isTrashed();
    }

    /** A positive whole number from JSON (it may arrive as Integer, Long or a huge BigInteger). */
    public static long toId(Object raw, String message) {
        if (raw instanceof Integer || raw instanceof Long || raw instanceof Short || raw instanceof Byte) {
            long id = ((Number) raw).longValue();
            if (id > 0) {
                return id;
            }
        } else if (raw instanceof java.math.BigInteger i && i.signum() > 0 && i.bitLength() < 63) {
            return i.longValue();
        }
        throw new FieldValueException(message);
    }
}
