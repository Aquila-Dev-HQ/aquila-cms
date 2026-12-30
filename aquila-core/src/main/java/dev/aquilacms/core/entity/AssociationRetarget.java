package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * One association to point somewhere else: {@code field}, declared on {@code declaringClass} (an entity
 * or a mapped superclass) and typed with a replaceable base, really targets {@code target}.
 *
 * @param kind   which of the four association annotations the field carries
 * @param target the active class for the base the field is typed with
 */
public record AssociationRetarget(Class<?> declaringClass, Field field, AssociationKind kind, Class<?> target) {

    /**
     * The Hibernate setting that carries the plan from Spring to Hibernate. Hibernate builds the classes
     * that read it itself, not as Spring beans, so they can't be injected with the plan; settings (the
     * names and values that Hibernate is started with) are what both sides can see.
     */
    public static final String SETTING = "aquila.core.association-targets";

    /**
     * The plan as one string: {@code Declaring#field=Target} entries joined by {@code ;}. Class names are
     * binary names ({@code Outer$Inner}), because that is what a class loader accepts.
     *
     * <p>Public because Aquila's Spring configuration, in another package, writes the setting.
     */
    public static String encode(List<AssociationRetarget> retargets) {
        return retargets.stream()
                .map(r -> r.declaringClass().getName() + "#" + r.field().getName() + "=" + r.target().getName())
                .collect(Collectors.joining(";"));
    }

    /** The reverse of {@link #encode}; {@code loadClass} decides which class loader finds the classes. */
    static List<AssociationRetarget> decode(String value, Function<String, Class<?>> loadClass) {
        List<AssociationRetarget> retargets = new ArrayList<>();
        if (value == null || value.isBlank()) {
            return retargets;
        }
        for (String entry : value.split(";")) {
            int hash = entry.indexOf('#');
            int equals = entry.indexOf('=', hash);
            Class<?> declaring = loadClass.apply(entry.substring(0, hash));
            Field field = field(declaring, entry.substring(hash + 1, equals));
            // The field and its annotation are read again from the class, so the string only has to name them.
            AssociationKind kind = AssociationKind.of(field).orElseThrow(() -> new AquilaStartupException(
                    declaring.getName() + "." + field.getName() + " is in " + SETTING
                            + " but is not an association; leave that setting to Aquila"));
            Class<?> target = loadClass.apply(entry.substring(equals + 1));
            retargets.add(new AssociationRetarget(declaring, field, kind, target));
        }
        return retargets;
    }

    /**
     * The field of that name declared on the class itself (inherited ones don't count). A missing one stops the
     * startup with a message naming the setting, since Aquila would not have written such an entry.
     */
    private static Field field(Class<?> declaring, String name) {
        try {
            return declaring.getDeclaredField(name);
        } catch (NoSuchFieldException e) {
            throw new AquilaStartupException(declaring.getName() + "." + name + " is in " + SETTING
                    + " but the class has no such field; leave that setting to Aquila");
        }
    }
}
