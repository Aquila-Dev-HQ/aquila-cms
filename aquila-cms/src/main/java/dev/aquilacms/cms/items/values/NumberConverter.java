package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.math.BigDecimal;
import java.util.Set;

/**
 * {@code number}: whatever numeric Java type the field declares ({@code Integer}, {@code Long}, {@code BigDecimal},
 * {@code Double}, or a primitive). The request may send a JSON number or a numeric string; the value is parsed as an
 * exact {@link BigDecimal} first, so {@code 1.5} is never silently truncated into an {@code int}.
 */
public class NumberConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.NUMBER);
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        return entityValue;
    }

    /**
     * Null or a blank string clears the field. Otherwise the number in the field's Java type: for a whole-number field
     * a fraction is refused, and so is a value that does not fit the type.
     */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        BigDecimal b = parse(requestValue);
        if (b == null) {
            return null;
        }
        Class<?> t = f.javaType();
        if (t == BigDecimal.class) {
            return b;
        }
        if (t == Double.class || t == double.class) {
            double d = b.doubleValue();
            if (Double.isInfinite(d)) {
                throw new FieldValueException("is too large");
            }
            return d;
        }
        if (b.stripTrailingZeros().scale() > 0) {
            throw new FieldValueException("must be a whole number");
        }
        try {
            // The Exact variants throw instead of wrapping around when the value does not fit.
            return t == Long.class || t == long.class ? (Object) b.longValueExact() : (Object) b.intValueExact();
        } catch (ArithmeticException tooBig) {
            throw new FieldValueException("is too large");
        }
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue;
    }

    /**
     * The request value as an exact decimal; null for null or a blank string. Anything that is not a number or a
     * numeric string is refused.
     */
    private static BigDecimal parse(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            if (raw instanceof Number n) {
                return new BigDecimal(n.toString());
            }
            if (raw instanceof String s) {
                return s.isBlank() ? null : new BigDecimal(s.trim());
            }
        } catch (NumberFormatException notANumber) {
            // fall through to the message below (NaN and Infinity land here too)
        }
        throw new FieldValueException("must be a number");
    }
}
