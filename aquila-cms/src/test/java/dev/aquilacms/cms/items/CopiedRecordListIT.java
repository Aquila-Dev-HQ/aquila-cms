package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestEvent;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link TestEvent} copies its list of records in the getter and in the setter. A copy has no unread records, so going
 * through those two alone would erase a record whose class has gone. Its other list does the opposite: the setter
 * refills the list it has, which keeps such records even through {@code clear()}, so they would never go. Not {@code @Transactional}: every service call
 * commits, as behind an HTTP request, and the assertions read the column.
 */
@SpringBootTest(classes = TestHostApplication.class)
class CopiedRecordListIT {

    private static final String GONE = "{\"_type\":\"gone\",\"_id\":\"g1\",\"n\":1,\"_refs\":{\"media\":[12]}}";

    @Autowired ItemService items;
    @Autowired RevisionService revisions;
    @Autowired ItemBinder binder;
    @Autowired CmsTypeRegistry types;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager txManager;

    private long id;

    @BeforeEach
    void anEventHoldingARecordWithoutAClass() {
        id = items.create("test-event", new ItemRequest(null, new HashMap<>(Map.of("title", "Event")))).entity().getId();
        jdbc.update("update test_event set sections = ? where id = ?", "[" + GONE + "]", id);
    }

    private String sections() {
        return column("sections");
    }

    private String column(String name) {
        return jdbc.queryForObject("select " + name + " from test_event where id = ?", String.class, id);
    }

    /** What the admin's form would send back, unchanged. */
    private Map<String, Object> form() {
        return new TransactionTemplate(txManager).execute(
                s -> new HashMap<>(binder.read(revisions.workingCopy(types.get("test-event"), id), ReadMode.ADMIN)));
    }

    private void save(Map<String, Object> form) {
        items.update("test-event", id, new ItemRequest(null, form));
    }

    @Test
    void savingADraftKeepsTheRecord() {
        Map<String, Object> form = form();
        assertThat((List<?>) form.get("sections")).hasSize(1);

        form.put("title", "Changed");
        save(form);

        assertThat(sections()).isEqualTo("[" + GONE + "]");
        form.put("sections", List.of()); // it can still be removed on purpose
        save(form);
        assertThat(sections()).isNull();
    }

    @Test
    void publishingAnEditOfAnotherFieldKeepsTheRecord() {
        revisions.publish("test-event", id);
        Map<String, Object> form = form();
        form.put("title", "Changed");
        save(form);

        revisions.publish("test-event", id);

        assertThat(jdbc.queryForObject("select title from test_event where id = ?", String.class, id)).isEqualTo("Changed");
        assertThat(sections()).isEqualTo("[" + GONE + "]");
    }

    /** The working copy is made leniently, where an error would go unseen; so the record itself has to be there. */
    @Test
    void theWorkingCopyShowsARecordThatOnlyThePendingEditHolds() {
        jdbc.update("update test_event set sections = null where id = ?", id);
        revisions.publish("test-event", id);
        Map<String, Object> edit = form();
        edit.put("sections", List.of(Map.of("_type", "text", "_id", "t1", "heading", "Hello")));
        save(edit);
        String json = jdbc.queryForObject("select data_json from cms_revision where entity_type = 'test-event'"
                + " and entity_id = ?", String.class, id);
        jdbc.update("update cms_revision set data_json = ? where entity_type = 'test-event' and entity_id = ?",
                json.replace("\"_type\":\"text\"", "\"_type\":\"gone\""), id);

        Map<String, Object> shown = form();
        assertThat((List<?>) shown.get("sections")).hasSize(1);
        shown.put("title", "Changed");
        save(shown);
        revisions.publish("test-event", id);

        assertThat(sections()).contains("\"_type\":\"gone\"").contains("\"heading\":\"Hello\"");
    }

    /**
     * A lazy proxy is Hibernate's stand-in for a row that isn't loaded yet; its own fields stay empty for good, only its
     * getters reach the real object.
     */
    @Test
    void theRecordIsFoundThroughALazyProxyToo() {
        Object shown = new TransactionTemplate(txManager).execute(s -> {
            TestEvent proxy = em.getReference(TestEvent.class, id);
            assertThat(Hibernate.isInitialized(proxy)).isFalse();
            LoadedItem item = new LoadedItem(types.get("test-event"), proxy, Map.of());
            Map<String, Object> form = binder.toRequest(item);
            form.put("title", "Changed");
            binder.apply(item, form, BindMode.STRICT);
            return form.get("sections");
        });

        assertThat((List<?>) shown).hasSize(1);
        assertThat(sections()).isEqualTo("[" + GONE + "]");
    }

    @Test
    void aRecordCanBeRemovedFromAListTheSetterRefills() {
        jdbc.update("update test_event set sections = null, links = ? where id = ?", "[" + GONE + "]", id);
        Map<String, Object> form = form();
        assertThat((List<?>) form.get("links")).hasSize(1);

        form.put("links", List.of());
        save(form);

        assertThat(column("links")).isNull();
    }

    @Test
    void aRecordCanBeMovedInAListTheSetterRefills() {
        String link = "{\"_type\":\"test-author-link\",\"_id\":\"a1\",\"label\":\"A\",\"url\":\"https://e.org\"}";
        jdbc.update("update test_event set sections = null, links = ? where id = ?", "[" + link + "," + GONE + "]", id);
        Map<String, Object> form = form();

        form.put("links", ((List<?>) form.get("links")).reversed());
        save(form);

        assertThat(column("links")).isEqualTo("[" + GONE + "," + link + "]");
    }
}
