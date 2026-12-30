package dev.aquilacms.core.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Writes the retargeting plan as a JPA {@code orm.xml}: the XML form of the mapping annotations, which
 * Hibernate reads next to the classes. Where the two differ the XML wins, which lets Aquila change a field's
 * target class without touching the module that declares the field.
 *
 * <p>{@code metadata-complete="false"} means "layer this over the annotations" rather than "ignore them", so
 * columns, join tables and ordering ({@code @JoinColumn}, {@code @JoinTable}, {@code @OrderBy} and so on)
 * stay where they are and need no mention here.
 *
 * <p>The association's own settings (fetch, optional, cascade, mappedBy, orphanRemoval) are copied into the
 * XML all the same. Hibernate 7.4 merges an element with the field's annotation, so today the copy is
 * redundant; it is there so that no setting is silently lost if that merge ever behaves differently. A lost
 * cascade or orphanRemoval would not fail startup, it would just stop saving or deleting rows.
 */
final class RetargetOrmXml {

    private static final String NAMESPACE = "https://jakarta.ee/xml/ns/persistence/orm";

    /** The order the orm.xml schema requires inside {@code <attributes>}; not the order of the enum. */
    private static final List<AssociationKind> SCHEMA_ORDER = List.of(AssociationKind.MANY_TO_ONE,
            AssociationKind.ONE_TO_MANY, AssociationKind.ONE_TO_ONE, AssociationKind.MANY_TO_MANY);

    private RetargetOrmXml() {
    }

    /**
     * The whole plan as one orm.xml document: a block per declaring class, mapped superclasses first, each holding
     * one association element per retargeted field.
     */
    static String toXml(List<AssociationRetarget> retargets) {
        Document document = newDocument();
        Element root = document.createElementNS(NAMESPACE, "entity-mappings");
        root.setAttribute("version", "3.2");
        document.appendChild(root);

        // The schema wants every <mapped-superclass> before the first <entity>, and one block per class.
        Comparator<AssociationRetarget> order = Comparator
                .<AssociationRetarget, Boolean>comparing(r -> isEntity(r.declaringClass()))
                .thenComparing(r -> r.declaringClass().getName())
                .thenComparing(r -> SCHEMA_ORDER.indexOf(r.kind()))
                .thenComparing(r -> r.field().getName());
        Map<Class<?>, Element> attributesByClass = new LinkedHashMap<>();
        for (AssociationRetarget retarget : retargets.stream().sorted(order).toList()) {
            attributesByClass.computeIfAbsent(retarget.declaringClass(), c -> declaringElement(root, c))
                    .appendChild(association(document, retarget));
        }
        return write(document);
    }

    /** Whether the class carries {@code @Entity}; a declaring class that doesn't is a mapped superclass. */
    private static boolean isEntity(Class<?> c) {
        return c.isAnnotationPresent(Entity.class);
    }

    /** Adds the class's block to the root and returns its {@code <attributes>} element. */
    private static Element declaringElement(Element root, Class<?> declaring) {
        Element element = child(root, isEntity(declaring) ? "entity" : "mapped-superclass");
        // getName() is the binary name (Outer$Inner for a nested class), which is what a class loader accepts.
        element.setAttribute("class", declaring.getName());
        element.setAttribute("metadata-complete", "false");
        return child(element, "attributes");
    }

    /**
     * One association element ({@code <many-to-one>} and so on) that names the field and its new target, with the
     * annotation's own settings copied in. It is created but not yet attached to the document.
     */
    private static Element association(Document document, AssociationRetarget retarget) {
        Element element = document.createElementNS(NAMESPACE, elementName(retarget.kind()));
        element.setAttribute("name", retarget.field().getName());
        element.setAttribute("target-entity", retarget.target().getName());
        // The annotations sit on fields, so say so: JPA can also map through getters, and an XML element has to
        // match the style the class uses.
        element.setAttribute("access", "FIELD");

        Field field = retarget.field();
        switch (retarget.kind()) {
            case MANY_TO_ONE -> {
                ManyToOne a = field.getAnnotation(ManyToOne.class);
                fetch(element, a.fetch());
                element.setAttribute("optional", String.valueOf(a.optional()));
                cascade(element, a.cascade());
            }
            case ONE_TO_ONE -> {
                OneToOne a = field.getAnnotation(OneToOne.class);
                fetch(element, a.fetch());
                element.setAttribute("optional", String.valueOf(a.optional()));
                mappedBy(element, a.mappedBy());
                element.setAttribute("orphan-removal", String.valueOf(a.orphanRemoval()));
                cascade(element, a.cascade());
            }
            case ONE_TO_MANY -> {
                OneToMany a = field.getAnnotation(OneToMany.class);
                fetch(element, a.fetch());
                mappedBy(element, a.mappedBy());
                element.setAttribute("orphan-removal", String.valueOf(a.orphanRemoval()));
                cascade(element, a.cascade());
            }
            case MANY_TO_MANY -> {
                ManyToMany a = field.getAnnotation(ManyToMany.class);
                fetch(element, a.fetch());
                mappedBy(element, a.mappedBy());
                cascade(element, a.cascade());
            }
        }
        return element;
    }

    /** The orm.xml element name for a kind of association. */
    private static String elementName(AssociationKind kind) {
        return switch (kind) {
            case MANY_TO_ONE -> "many-to-one";
            case ONE_TO_ONE -> "one-to-one";
            case ONE_TO_MANY -> "one-to-many";
            case MANY_TO_MANY -> "many-to-many";
        };
    }

    /** Always written: the annotation's value is its default when the developer didn't set one. */
    private static void fetch(Element element, FetchType fetch) {
        element.setAttribute("fetch", fetch.name());
    }

    /** Left out when empty, which means "this side owns the relation". */
    private static void mappedBy(Element element, String mappedBy) {
        if (!mappedBy.isEmpty()) {
            element.setAttribute("mapped-by", mappedBy);
        }
    }

    /**
     * {@code <cascade>} lists which operations on this object (saving it, deleting it) are repeated on the
     * related one. Sorting by enum order gives the order the schema requires.
     */
    private static void cascade(Element association, CascadeType[] types) {
        if (types.length == 0) {
            return;
        }
        Element cascade = child(association, "cascade");
        Arrays.stream(types).sorted().distinct()
                .forEach(type -> child(cascade, "cascade-" + switch (type) {
                    case ALL -> "all";
                    case PERSIST -> "persist";
                    case MERGE -> "merge";
                    case REMOVE -> "remove";
                    case REFRESH -> "refresh";
                    case DETACH -> "detach";
                }));
    }

    /** Creates an element in the orm.xml namespace, appends it to {@code parent} and returns it. */
    private static Element child(Element parent, String name) {
        Element child = parent.getOwnerDocument().createElementNS(NAMESPACE, name);
        parent.appendChild(child);
        return child;
    }

    // The JDK's DOM builds the XML rather than string concatenation, so names are always escaped properly.
    private static Document newDocument() {
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("The JDK cannot create an XML document", e);
        }
    }

    /** The document as XML text, written by the JDK's transformer. */
    private static String write(Document document) {
        try {
            StringWriter out = new StringWriter();
            TransformerFactory.newInstance().newTransformer()
                    .transform(new DOMSource(document), new StreamResult(out));
            return out.toString();
        } catch (TransformerException e) {
            throw new IllegalStateException("The JDK cannot write the generated orm.xml", e);
        }
    }
}
