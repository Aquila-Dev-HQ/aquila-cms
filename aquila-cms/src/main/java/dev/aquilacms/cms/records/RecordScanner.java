package dev.aquilacms.cms.records;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecord;
import dev.aquilacms.cms.content.CmsRecordBase;
import dev.aquilacms.cms.content.CmsRecordClasses;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.cms.types.CmsTypeScanner;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.Model;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Finds, names and checks the record classes, starting from the {@link CmsRecords} lists on the entities. A mistake
 * stops startup with an {@link AquilaStartupException} saying what to do. What the fields of a record may be is
 * {@link CmsTypeScanner}'s knowledge, as it is for entities.
 *
 * <p>Where the classes come from:
 * <ul>
 *   <li>a list of one concrete class names it itself;</li>
 *   <li>for a list of a {@link CmsRecordBase}, its concrete subclasses in the packages Spring Boot scans for the
 *       application, found with the classpath scanner behind {@code @ComponentScan};</li>
 *   <li>the classes listed in {@link CmsRecordClasses} beans;</li>
 *   <li>lists inside the records found so far, and so on.</li>
 * </ul>
 */
public final class RecordScanner {

    /**
     * What a scan found.
     *
     * @param records            every record class, sorted by name
     * @param namesByElementType for each {@code X} of a {@code List<X>} of records: the record type names it may hold
     */
    public record Result(List<RecordDescriptor> records, Map<Class<?>, List<String>> namesByElementType) {
    }

    // Classes from CmsRecordClasses beans, included whether or not a list leads to them.
    private final List<Class<?>> listed;
    // The concrete subclasses of a record base in the application's packages.
    private final Function<Class<?>, List<Class<?>>> subclassesOf;
    // What CmsTypeScanner asks while it reads a record's fields; for a list inside a record it asks namesFor below.
    private final CmsTypeScanner.Lookups lookups;

    // What has been found so far. A class gets its name before its fields are read, so it may contain itself.
    private final Map<Class<?>, List<String>> namesByElementType = new LinkedHashMap<>();
    private final Map<Class<?>, String> nameByClass = new LinkedHashMap<>();
    private final Map<String, Class<?>> classByName = new LinkedHashMap<>();
    private final Deque<Class<? extends RecordModel>> toDescribe = new ArrayDeque<>();

    /** Private: a scan is one use of {@link #scan}, which makes the scanner, runs it and gives the result. */
    private RecordScanner(List<Class<?>> listed, Function<Class<?>, List<Class<?>>> subclassesOf,
            Function<Class<?>, Class<? extends Model>> linkTargets, Function<Class<?>, List<String>> beansOf) {
        this.listed = listed;
        this.subclassesOf = subclassesOf;
        this.lookups = new CmsTypeScanner.Lookups(linkTargets, beansOf, this::namesFor);
    }

    /** The scan of a real application: its entities, its packages and its {@link CmsRecordClasses} beans. */
    public static Result scanApplication(EntityRegistry entities, ConfigurableListableBeanFactory beanFactory,
            ResourceLoader resourceLoader, Collection<CmsRecordClasses> listed) {
        List<String> packages = AutoConfigurationPackages.has(beanFactory)
                ? AutoConfigurationPackages.get(beanFactory) : List.of();
        ClassLoader loader = beanFactory.getBeanClassLoader() != null
                ? beanFactory.getBeanClassLoader() : ClassUtils.getDefaultClassLoader();
        List<Class<?>> listedClasses = new ArrayList<>();
        listed.forEach(l -> listedClasses.addAll(l.classes()));
        return scan(elementTypes(entities.entityClasses()), listedClasses,
                base -> subclassesIn(packages, base, resourceLoader, loader), CmsTypeRegistry.linkTargets(entities),
                c -> CmsOptionSources.candidates(beanFactory, c));
    }

    /**
     * The scan itself, which needs neither Spring nor a database, so unit tests can call it.
     *
     * @param elementTypes {@code Class.field} to the {@code X} of its {@code List<X>} (see {@link #elementTypes})
     * @param listed       classes to include whether or not a list leads to them
     * @param subclassesOf the concrete subclasses of a record base in the application's packages
     * @param linkTargets  see {@link CmsTypeScanner.Lookups}
     * @param beansOf      see {@link CmsTypeScanner.Lookups}
     */
    public static Result scan(Map<String, Class<?>> elementTypes, List<Class<?>> listed,
            Function<Class<?>, List<Class<?>>> subclassesOf, Function<Class<?>, Class<? extends Model>> linkTargets,
            Function<Class<?>, List<String>> beansOf) {
        return new RecordScanner(listed, subclassesOf, linkTargets, beansOf).run(elementTypes);
    }

    /**
     * Registers the listed classes, then the classes of every list on the entities, and then describes the fields of
     * each class found, those reached through a list inside a record included.
     */
    private Result run(Map<String, Class<?>> elementTypes) {
        listed.forEach(c -> register(CmsRecordClasses.class.getSimpleName(), c));
        elementTypes.forEach(this::namesFor);
        List<RecordDescriptor> records = new ArrayList<>();
        while (!toDescribe.isEmpty()) {
            Class<? extends RecordModel> c = toDescribe.remove();
            // Reading the fields calls namesFor for each list inside the record, which may add classes to the queue.
            List<CmsFieldDescriptor> fields = CmsTypeScanner.describeRecordFields(c, lookups);
            records.add(new RecordDescriptor(nameByClass.get(c), c, CmsLabels.readable(withoutSuffix(c)), fields));
        }
        records.sort(Comparator.comparing(RecordDescriptor::name));
        return new Result(List.copyOf(records), Map.copyOf(namesByElementType));
    }

    /** The {@code X} of every {@link CmsRecords} {@code List<X>} on these entities, content types or not. */
    public static Map<String, Class<?>> elementTypes(Collection<Class<?>> entityClasses) {
        Map<String, Class<?>> out = new LinkedHashMap<>();
        for (Class<?> entity : entityClasses) {
            for (Class<?> c = entity; c != null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.isAnnotationPresent(CmsRecords.class)) {
                        String where = entity.getName() + "." + f.getName();
                        out.put(where, elementType(where, f));
                    }
                }
            }
        }
        return out;
    }

    /**
     * The {@code X} of a {@code List<X>} field. Java erases it from running objects ({@code List<X>} is just a
     * {@code List}) but keeps it in the field's declaration.
     */
    public static Class<?> elementType(String where, Field f) {
        if (f.getGenericType() instanceof ParameterizedType list && list.getRawType() == List.class
                && list.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        throw new AquilaStartupException(where + ": @CmsRecords needs a list of records; declare the field as List<X>, "
                + "with X a record class or a @CmsRecordBase");
    }

    /** The concrete classes in these packages that are, extend or implement {@code base}. */
    private static List<Class<?>> subclassesIn(List<String> packages, Class<?> base, ResourceLoader resourceLoader,
            ClassLoader loader) {
        // "false": without the default filters, which look for @Component. Abstract classes are left out by itself.
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.setResourceLoader(resourceLoader);
        scanner.addIncludeFilter(new AssignableTypeFilter(base));
        List<Class<?>> out = new ArrayList<>();
        for (String pkg : packages) {
            for (BeanDefinition candidate : scanner.findCandidateComponents(pkg)) {
                try {
                    out.add(ClassUtils.forName(candidate.getBeanClassName(), loader));
                } catch (ClassNotFoundException | LinkageError e) {
                    // Skipping it would make its stored records look as if their class had been deleted.
                    throw new AquilaStartupException("The record class " + candidate.getBeanClassName()
                            + " cannot be loaded: " + e);
                }
            }
        }
        return out;
    }

    /** The record type names a {@code List<element>} may hold, sorted. Finds and checks the classes the first time. */
    private List<String> namesFor(String where, Class<?> element) {
        List<String> known = namesByElementType.get(element);
        if (known != null) {
            return known;
        }
        List<String> names;
        if (element.isAnnotationPresent(CmsRecordBase.class)) {
            // By class name, so that which of two broken classes is reported doesn't depend on the scan's order.
            Collection<Class<?>> members = new TreeSet<>(Comparator.comparing(Class::getName));
            members.addAll(subclassesOf.apply(element));
            listed.stream().filter(element::isAssignableFrom).forEach(members::add);
            if (members.isEmpty()) {
                throw new AquilaStartupException(where + ": no record class extends " + element.getName()
                        + ", so the list could never hold anything. Write one in the package of the "
                        + "@SpringBootApplication class or below it, or list one that is elsewhere in a "
                        + "CmsRecordClasses bean");
            }
            names = members.stream().map(c -> register(where, c)).sorted().toList();
        } else if (isAbstract(element)) {
            throw new AquilaStartupException(where + ": " + element.getName() + " is "
                    + (element.isInterface() ? "an interface" : "abstract") + ", so the CMS can't tell which classes "
                    + "the list may hold; add @CmsRecordBase to it to allow its subclasses");
        } else {
            names = List.of(register(where, element));
        }
        namesByElementType.put(element, names);
        return names;
    }

    /** Checks and names a concrete record class, once. {@code where} is what led to it, for the message. */
    private String register(String where, Class<?> c) {
        String known = nameByClass.get(c);
        if (known != null) {
            return known;
        }
        if (!RecordModel.class.isAssignableFrom(c)) {
            throw new AquilaStartupException(where + ": " + c.getName() + " is used as a record class but does not "
                    + "extend " + RecordModel.class.getName() + "; make it extend that class");
        }
        if (isAbstract(c)) {
            throw new AquilaStartupException(where + ": " + c.getName() + " is abstract, but a record class must be "
                    + "concrete; name its subclasses instead");
        }
        try {
            c.getConstructor(); // finds public ones only
        } catch (NoSuchMethodException e) {
            throw new AquilaStartupException(where + ": " + c.getName() + " needs a public constructor without "
                    + "arguments, with which the CMS makes each record it reads. A public class that declares no "
                    + "constructor has one (a nested class must be static too)");
        }
        refusePersistenceAnnotations(c);
        refuseFieldsThatWouldNotBeStored(c);

        String name = name(c);
        Class<?> other = classByName.putIfAbsent(name, c);
        if (other != null) {
            throw new AquilaStartupException("Two record classes have the name '" + name + "': " + other.getName()
                    + " and " + c.getName() + ". Rename one, or give it another name with @CmsRecord(name = ...)");
        }
        nameByClass.put(c, name);
        toDescribe.add(c.asSubclass(RecordModel.class));
        return name;
    }

    /** Whether no object of the class itself can be made: it is abstract or an interface. */
    private static boolean isAbstract(Class<?> c) {
        return Modifier.isAbstract(c.getModifiers()) && !c.isArray(); // Java calls every array class abstract
    }

    /** JPA would ignore its annotations here without a word, because a record is not an entity. */
    private static void refusePersistenceAnnotations(Class<?> recordClass) {
        for (Class<?> c = recordClass; c != null && c != RecordModel.class; c = c.getSuperclass()) {
            refusePersistenceAnnotations(c.getName(), c.getDeclaredAnnotations());
            for (Field f : c.getDeclaredFields()) {
                refusePersistenceAnnotations(c.getName() + "." + f.getName(), f.getDeclaredAnnotations());
            }
        }
    }

    /** Fails at the first of these annotations that is from {@code jakarta.persistence}. */
    private static void refusePersistenceAnnotations(String where, Annotation[] annotations) {
        for (Annotation a : annotations) {
            if (a.annotationType().getPackageName().equals("jakarta.persistence")) {
                throw new AquilaStartupException(where + ": @" + a.annotationType().getSimpleName() + " has no meaning "
                        + "here, because a record is not an entity; remove it. For a media asset use MediaRef, for a "
                        + "link to an item LinkRef<X>");
            }
        }
    }

    /**
     * On an entity a field without {@link CmsField} is still a column of the table. A record has no columns: only its
     * {@code @CmsField}s are written to the JSON, so any other field would be empty again after the next save. Java's
     * {@code transient} is how a class says it means that, to JPA as well.
     */
    private static void refuseFieldsThatWouldNotBeStored(Class<?> recordClass) {
        for (Class<?> c = recordClass; c != null && c != RecordModel.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                // Synthetic: added by the compiler or a tool, not written by the developer.
                if (!Modifier.isStatic(f.getModifiers()) && !Modifier.isTransient(f.getModifiers()) && !f.isSynthetic()
                        && !AnnotatedElementUtils.hasAnnotation(f, CmsField.class)) {
                    throw new AquilaStartupException(c.getName() + "." + f.getName() + ": this field of a record class "
                            + "would not be stored; add @CmsField to it, or mark it transient if it is not meant to be "
                            + "stored");
                }
            }
        }
    }

    /**
     * The record type name: the one given with {@code @CmsRecord}, or else the class name without its base's suffix, in
     * lower case with hyphens ({@code AuthorLink} is {@code author-link}).
     */
    private static String name(Class<?> c) {
        CmsRecord pinned = c.getAnnotation(CmsRecord.class);
        if (pinned == null) {
            return withoutSuffix(c).replaceAll("(?<=[a-z0-9])(?=[A-Z])", "-").toLowerCase(Locale.ROOT);
        }
        if (pinned.name().isBlank()) {
            throw new AquilaStartupException(c.getName() + ": @CmsRecord(name = ...) must not be blank");
        }
        return pinned.name();
    }

    /** {@code TextSection} is {@code Text} under a base with the suffix {@code Section}. */
    private static String withoutSuffix(Class<?> c) {
        String name = c.getSimpleName();
        List<Class<?>> above = new ArrayList<>();
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            above.add(k);
        }
        above.addAll(ClassUtils.getAllInterfacesForClassAsSet(c));
        for (Class<?> k : above) {
            CmsRecordBase base = k.getAnnotation(CmsRecordBase.class);
            // A class named exactly like the suffix keeps its name: nothing would be left of it.
            if (base != null && !base.suffix().isEmpty() && name.endsWith(base.suffix())
                    && name.length() > base.suffix().length()) {
                return name.substring(0, name.length() - base.suffix().length());
            }
        }
        return name;
    }
}
