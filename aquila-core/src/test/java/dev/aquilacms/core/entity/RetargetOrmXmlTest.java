package dev.aquilacms.core.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.corefixtures.SiteThing;
import com.example.corefixtures.links.SettingFixtures.Changed;
import com.example.corefixtures.links.SettingFixtures.Defaults;
import com.example.corefixtures.links.SettingFixtures.Shared;
import com.example.coreapp.docs.base.AbstractDoc;
import com.example.coreapp.docs.base.DefaultDoc;
import com.example.coreapp.docs.module.DocExtensionBase;
import com.example.coreapp.docs.module.DocNote;
import com.example.coreapp.docs.module.DocSeo;
import com.example.coreapp.docs.module.Labelled;
import com.example.coreapp.docs.module.Rack;
import com.example.coreapp.docs.module.Shelf;
import com.example.coreapp.docs.replaced.SiteDoc;
import jakarta.persistence.Entity;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Plain unit test of the generated XML. It has to check every setting here: Hibernate merges the XML over the
 * field's annotation, so an integration test would still pass if the generator forgot one.
 */
class RetargetOrmXmlTest {

    private static final String ORM = "https://jakarta.ee/xml/ns/persistence/orm";

    @Test
    void matchesContractForDocs() throws Exception {
        assertThat(canonical(parse(RetargetOrmXml.toXml(docsPlan(false)))))
                .isEqualTo(canonical(contract("kept")));
        assertThat(canonical(parse(RetargetOrmXml.toXml(docsPlan(true)))))
                .isEqualTo(canonical(contract("replaced")));
    }

    @Test
    void validatesAgainstOrmSchema() throws Exception {
        // The JPA API jar ships the schema, so no network access is needed.
        URL xsd = Entity.class.getResource("/jakarta/persistence/orm_3_2.xsd");
        assertThat(xsd).isNotNull();
        var schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).newSchema(xsd);

        for (List<AssociationRetarget> plan : List.of(
                docsPlan(false), docsPlan(true), settingsPlan(), List.<AssociationRetarget>of())) {
            // validate() throws on the first violation, including an element out of the schema's order.
            schema.newValidator().validate(new StreamSource(new StringReader(RetargetOrmXml.toXml(plan))));
        }
    }

    @Test
    void oneMappedSuperclassElementForSharedField() throws Exception {
        Element root = parse(RetargetOrmXml.toXml(docsPlan(false)));

        assertThat(elements(root, "mapped-superclass"))
                .filteredOn(e -> e.getAttribute("class").equals(Labelled.class.getName()))
                .hasSize(1);
        assertThat(elements(root, "entity"))
                .extracting(e -> e.getAttribute("class"))
                .containsExactly(DocSeo.class.getName(), Shelf.class.getName());
    }

    @Test
    void nestedClassUsesBinaryName() throws Exception {
        Element root = parse(RetargetOrmXml.toXml(List.of(retarget(Defaults.class, "manyToOne", SiteThing.class))));

        assertThat(elements(root, "entity").get(0).getAttribute("class"))
                .isEqualTo(Defaults.class.getName())
                .endsWith("SettingFixtures$Defaults");
    }

    @Test
    void cascadeAllAndOrphanRemovalAreCarried() throws Exception {
        Element root = parse(RetargetOrmXml.toXml(List.of(
                retarget(Changed.class, "oneToMany", SiteThing.class),
                retarget(Changed.class, "persisted", SiteThing.class))));

        Element all = association(root, Changed.class, "oneToMany");
        assertThat(all.getAttribute("orphan-removal")).isEqualTo("true");
        assertThat(cascades(all)).containsExactly("cascade-all");
        assertThat(cascades(association(root, Changed.class, "persisted")))
                .containsExactly("cascade-persist", "cascade-merge");
    }

    @Test
    void writesEveryDefaultSetting() throws Exception {
        Element root = parse(RetargetOrmXml.toXml(settingsPlan()));

        assertAssociation(root, Defaults.class, "manyToOne", "many-to-one",
                Map.of("fetch", "EAGER", "optional", "true"));
        assertAssociation(root, Defaults.class, "oneToOne", "one-to-one",
                Map.of("fetch", "EAGER", "optional", "true", "orphan-removal", "false"));
        assertAssociation(root, Defaults.class, "oneToMany", "one-to-many",
                Map.of("fetch", "LAZY", "orphan-removal", "false"));
        assertAssociation(root, Defaults.class, "manyToMany", "many-to-many", Map.of("fetch", "LAZY"));
    }

    @Test
    void writesEveryChangedSetting() throws Exception {
        Element root = parse(RetargetOrmXml.toXml(settingsPlan()));

        assertAssociation(root, Changed.class, "manyToOne", "many-to-one",
                Map.of("fetch", "LAZY", "optional", "false"),
                "cascade-remove", "cascade-refresh", "cascade-detach");
        assertAssociation(root, Changed.class, "oneToOne", "one-to-one",
                Map.of("fetch", "LAZY", "optional", "false", "orphan-removal", "true"), "cascade-remove");
        assertAssociation(root, Changed.class, "inverseOneToOne", "one-to-one",
                Map.of("fetch", "EAGER", "optional", "true", "orphan-removal", "false", "mapped-by", "owner"));
        assertAssociation(root, Changed.class, "oneToMany", "one-to-many",
                Map.of("fetch", "EAGER", "orphan-removal", "true", "mapped-by", "owner"), "cascade-all");
        assertAssociation(root, Changed.class, "manyToMany", "many-to-many",
                Map.of("fetch", "EAGER", "mapped-by", "owners"), "cascade-merge");
    }

    /** Checks one association element completely: no attribute or cascade missing, none extra. */
    private static void assertAssociation(Element root, Class<?> declaring, String field, String element,
            Map<String, String> settings, String... cascades) {
        Element association = association(root, declaring, field);
        assertThat(association.getLocalName()).isEqualTo(element);
        Map<String, String> expected = new TreeMap<>(settings);
        expected.put("name", field);
        expected.put("target-entity", SiteThing.class.getName());
        expected.put("access", "FIELD");
        assertThat(attributes(association)).as(declaring.getSimpleName() + "." + field).isEqualTo(expected);
        assertThat(cascades(association)).as(declaring.getSimpleName() + "." + field).containsExactly(cascades);
        if (cascades.length == 0) {
            assertThat(elements(association, "cascade")).isEmpty();
        }
    }

    private static List<AssociationRetarget> docsPlan(boolean replaced) {
        List<Class<?>> candidates = new ArrayList<>(List.of(AbstractDoc.class, DefaultDoc.class,
                DocExtensionBase.class, DocNote.class, DocSeo.class, Labelled.class, Rack.class, Shelf.class));
        if (replaced) {
            candidates.add(SiteDoc.class);
        }
        return AssociationPlanner.plan(candidates, DefaultEntityResolver.resolve(candidates));
    }

    private static List<AssociationRetarget> settingsPlan() {
        List<AssociationRetarget> plan = new ArrayList<>();
        for (Class<?> c : List.of(Defaults.class, Changed.class, Shared.class)) {
            for (var field : c.getDeclaredFields()) {
                plan.add(retarget(c, field.getName(), SiteThing.class));
            }
        }
        return plan;
    }

    private static AssociationRetarget retarget(Class<?> declaring, String name, Class<?> target) {
        try {
            var field = declaring.getDeclaredField(name);
            return new AssociationRetarget(declaring, field, AssociationKind.of(field).orElseThrow(), target);
        } catch (NoSuchFieldException e) {
            throw new AssertionError(e);
        }
    }

    private static Element contract(String resolution) throws Exception {
        try (InputStream in = RetargetOrmXmlTest.class
                .getResourceAsStream("/retarget-contract/" + resolution + "-orm.xml")) {
            return parse(new InputSource(in));
        }
    }

    private static Element parse(String xml) throws Exception {
        return parse(new InputSource(new StringReader(xml)));
    }

    private static Element parse(InputSource source)
            throws ParserConfigurationException, SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(source).getDocumentElement();
    }

    /** One line per element, attributes sorted; whitespace and comments are dropped. */
    private static String canonical(Element element) {
        StringBuilder out = new StringBuilder("{" + element.getNamespaceURI() + "}" + element.getLocalName()
                + " " + attributes(element) + "\n");
        for (Element child : children(element)) {
            canonical(child).lines().forEach(line -> out.append("  ").append(line).append('\n'));
        }
        return out.toString();
    }

    private static Map<String, String> attributes(Element element) {
        Map<String, String> attributes = new TreeMap<>();
        for (int i = 0; i < element.getAttributes().getLength(); i++) {
            Node a = element.getAttributes().item(i);
            if (!XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(a.getNamespaceURI())) {
                attributes.put(a.getNodeName(), a.getNodeValue());
            }
        }
        return attributes;
    }

    private static List<Element> children(Element element) {
        List<Element> children = new ArrayList<>();
        NodeList nodes = element.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element child) {
                children.add(child);
            }
        }
        return children;
    }

    /** All descendants with this name, in document order. */
    private static List<Element> elements(Element root, String name) {
        NodeList nodes = root.getElementsByTagNameNS(ORM, name);
        List<Element> elements = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            elements.add((Element) nodes.item(i));
        }
        return elements;
    }

    /** The element for {@code field} inside the block for {@code declaring}. */
    private static Element association(Element root, Class<?> declaring, String field) {
        return children(root).stream()
                .filter(c -> c.getAttribute("class").equals(declaring.getName()))
                .flatMap(c -> children(children(c).get(0)).stream())
                .filter(a -> a.getAttribute("name").equals(field))
                .findFirst().orElseThrow();
    }

    private static List<String> cascades(Element association) {
        return elements(association, "cascade").stream()
                .flatMap(c -> children(c).stream())
                .map(Element::getLocalName)
                .toList();
    }
}
