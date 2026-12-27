package dev.aquilacms.cms.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.HostThing;
import com.example.testhost.HostThingRepository;
import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestGallerySection;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestSection;
import com.example.testhost.content.TestTextSection;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.ItemService;
import dev.aquilacms.cms.items.RevisionService;
import dev.aquilacms.cms.model.CmsRevision;
import dev.aquilacms.cms.model.RevisionState;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Same first assertion as PersistenceIT, against real PostgreSQL. Skipped when Docker isn't available. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = TestHostApplication.class)
class PostgresPersistenceIT {

    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    // Overrides the test application.yml datasource with the container's, before the Spring context starts.
    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired HostThingRepository hostThings;
    @Autowired CmsRevisionRepository revisions;
    @Autowired ItemService items;
    @Autowired RevisionService revisionService;
    @Autowired CmsTypeRegistry types;
    @Autowired JdbcTemplate jdbc;

    @Test
    void hostAndCmsRepositoriesBothWork() {
        HostThing thing = new HostThing();
        thing.setName("widget");
        Long thingId = hostThings.save(thing).getId();
        assertThat(hostThings.findById(thingId)).isPresent();

        CmsRevision rev = revisions.saveAndFlush(new CmsRevision("blog-post", 1, "{\"title\":\"Hello\"}"));
        assertThat(revisions.findByEntityTypeAndEntityIdAndState("blog-post", 1, RevisionState.PENDING))
                .get().extracting(CmsRevision::getId).isEqualTo(rev.getId());
    }

    /**
     * The ported "entry round trip": an edit of a published item is stored as JSON in cms_revision.data_json (text on
     * PostgreSQL, a CLOB on H2) and read back and applied by Publish. A long body proves the column is not varchar(255).
     */
    @Test
    void revisionRoundTripOnPostgres() {
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Live");
        long id = items.create("test-post", new ItemRequest(null, data)).entity().getId();
        revisionService.publish("test-post", id);

        data.put("title", "Edited");
        data.put("summary", "s".repeat(400));
        items.update("test-post", id, new ItemRequest(null, data));

        CmsRevision rev = revisions.findByEntityTypeAndEntityIdAndState("test-post", id, RevisionState.PENDING)
                .orElseThrow();
        assertThat(rev.getDataJson()).contains("\"title\":\"Edited\"").contains("s".repeat(400));
        revisionService.publish("test-post", id);
        assertThat(items.load(types.get("test-post"), id).entity()).extracting("title").isEqualTo("Edited");
        assertThat(revisions.findByEntityTypeAndEntityIdAndState("test-post", id, RevisionState.PENDING)).isEmpty();
    }

    /**
     * A repeater: the whole list of records is JSON text in the post's own row (V10__test_repeater.sql), a varchar on
     * both databases. JdbcTemplate reads the column as it is, past Hibernate's mapping.
     */
    @Test
    void repeaterRoundTripOnPostgres() {
        Map<String, Object> text = Map.of("_type", "text", "_id", "t1", "heading", "Hello \"é\"", "tone", "LOUD");
        Map<String, Object> link = Map.of("_type", "test-author-link", "_id", "l1", "label", "Site",
                "url", "https://example.org");
        Map<String, Object> gallery = Map.of("_type", "gallery", "_id", "g1", "links", List.of(link));
        long id = items.create("test-post", new ItemRequest(null,
                Map.of("title", "With sections", "sections", List.of(text, gallery)))).entity().getId();

        JsonNode stored = JsonMapper.builder().build().readTree(
                jdbc.queryForObject("select sections from test_post where id = ?", String.class, id));
        assertThat(stored.isArray()).isTrue();
        assertThat(stored.size()).isEqualTo(2);
        assertThat(stored.at("/0/_type").stringValue()).isEqualTo("text");
        assertThat(stored.at("/0/_id").stringValue()).isEqualTo("t1");
        assertThat(stored.at("/0/heading").stringValue()).isEqualTo("Hello \"é\"");
        assertThat(stored.at("/0/tone").stringValue()).isEqualTo("LOUD");
        assertThat(stored.at("/1/_type").stringValue()).isEqualTo("gallery");
        assertThat(stored.at("/1/links/0/_type").stringValue()).isEqualTo("test-author-link");
        assertThat(stored.at("/1/links/0/url").stringValue()).isEqualTo("https://example.org");

        List<TestSection> loaded = ((TestPost) items.load(types.get("test-post"), id).entity()).getSections();
        assertThat(loaded).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class);
        assertThat(((TestTextSection) loaded.get(0)).getHeading()).isEqualTo("Hello \"é\"");
        assertThat(((TestGallerySection) loaded.get(1)).getLinks()).singleElement().satisfies(l -> {
            assertThat(l.getRecordId()).isEqualTo("l1");
            assertThat(l.getLabel()).isEqualTo("Site");
            assertThat(l.getUrl()).isEqualTo("https://example.org");
        });
    }
}
