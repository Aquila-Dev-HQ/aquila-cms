package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.listeners.RecordingPublishListener;
import com.example.listeners.RecordingPublishListener.Seen;
import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Not {@code @Transactional}, so every service call commits (or rolls back) on its own. It has its own database,
 * because it empties the table of pending edits before each test.
 */
@SpringBootTest(classes = TestHostApplication.class,
        properties = "spring.datasource.url=jdbc:h2:mem:item-published;DB_CLOSE_DELAY=-1")
@Import(RecordingPublishListener.class)
class ItemPublishedIT {

    @Autowired ItemService items;
    @Autowired RevisionService revisions;
    @Autowired CmsTypeRegistry types;
    @Autowired JdbcTemplate jdbc;
    @Autowired RecordingPublishListener listener;

    @BeforeEach
    void clean() {
        jdbc.update("delete from cms_revision");
        listener.reset();
    }

    private CmsTypeDescriptor post() {
        return types.get("test-post");
    }

    private static ItemRequest form(String title) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        return new ItemRequest(null, data);
    }

    private long draft(String title) {
        return items.create("test-post", form(title)).entity().getId();
    }

    private long published(String title) {
        long id = draft(title);
        revisions.publish("test-post", id);
        listener.reset();
        return id;
    }

    private long withPendingTitle(String title) {
        long id = published("Live");
        items.update("test-post", id, form(title));
        return id;
    }

    private String column(String column, long id) {
        return jdbc.queryForObject("select " + column + " from test_post where id = ?", String.class, id);
    }

    private Object pendingValue(long id, String field) {
        return revisions.pending(post(), id).orElseThrow().data().get(field);
    }

    @Test
    void publishingADraftPublishesOneEvent() {
        long id = draft("Draft");

        revisions.publish("test-post", id);

        assertThat(listener.seen()).containsExactly(new Seen("test-post", id, "Draft"));
    }

    @Test
    void publishingAPendingEditPublishesOneEvent() {
        long id = withPendingTitle("Edited");

        revisions.publish("test-post", id);

        assertThat(listener.seen()).containsExactly(new Seen("test-post", id, "Edited"));
    }

    @Test
    void publishingWithNothingToDoPublishesNoEvent() {
        long id = draft("Once");

        revisions.publish("test-post", id);
        revisions.publish("test-post", id);

        assertThat(listener.seen()).hasSize(1);
    }

    @Test
    void listenerRunsInThePublishingTransaction() {
        long id = draft("Stays a draft");
        listener.failing(true);

        assertThatThrownBy(() -> revisions.publish("test-post", id)).hasMessage("listener failed");

        assertThat(column("status", id)).isEqualTo("DRAFT");
    }

    @Test
    void setInPendingRewritesTheGivenItemsPendingEdits() {
        long a = withPendingTitle("x");
        long b = withPendingTitle("x");
        long c = withPendingTitle("x");

        long noPendingEdit = published("Live");

        assertThat(revisions.setInPending(post(), "title", "y", List.of())).isZero();
        assertThat(revisions.setInPending(post(), "title", "y", List.of(b, c, noPendingEdit))).isEqualTo(2);

        assertThat(pendingValue(a, "title")).isEqualTo("x");
        assertThat(pendingValue(b, "title")).isEqualTo("y");
        assertThat(pendingValue(c, "title")).isEqualTo("y");
        // Nothing left that differs, and the live row was never touched.
        assertThat(revisions.setInPending(post(), "title", "y", List.of(b, c))).isZero();
        assertThat(column("title", b)).isEqualTo("Live");

        revisions.publish("test-post", b);
        assertThat(column("title", b)).isEqualTo("y");
    }

    @Test
    void setInPendingStoresTheValueAsAFormWouldSendIt() {
        long id = withPendingTitle("x");
        LocalDate date = LocalDate.of(2026, 3, 4);

        assertThat(revisions.setInPending(post(), "eventDate", date, List.of(id))).isEqualTo(1);

        assertThat(pendingValue(id, "eventDate")).isEqualTo("2026-03-04");
        revisions.publish("test-post", id);
        assertThat(jdbc.queryForObject("select event_date from test_post where id = ?", LocalDate.class, id))
                .isEqualTo(date);
    }

    @Test
    void setInPendingDropsAnEditThatNoLongerChangesAnything() {
        long onlyTheTitle = withPendingTitle("x");
        long theSlugToo = published("Live");
        items.update("test-post", theSlugToo, new ItemRequest("another-address", form("x").data()));

        assertThat(revisions.setInPending(post(), "title", "Live", List.of(onlyTheTitle, theSlugToo))).isEqualTo(2);

        assertThat(revisions.pending(post(), onlyTheTitle)).isEmpty();
        assertThat(revisions.pending(post(), theSlugToo).orElseThrow().slug()).isEqualTo("another-address");
    }

    @Test
    void setInPendingLeavesEditsWithoutTheFieldAlone() {
        long id = published("Live");
        // As saved before the entity had a title: the key is not there at all.
        jdbc.update("""
                insert into cms_revision (entity_type, entity_id, state, data_json, created_at, updated_at)
                values ('test-post', ?, 'PENDING', '{"data":{"summary":"s"}}', current_timestamp, current_timestamp)""",
                id);

        assertThat(revisions.setInPending(post(), "title", "y", List.of(id))).isZero();

        assertThat(revisions.pending(post(), id).orElseThrow().data()).isEqualTo(Map.of("summary", "s"));
    }
}
