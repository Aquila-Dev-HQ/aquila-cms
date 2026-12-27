package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestAuthorLink;
import com.example.testhost.content.TestGallerySection;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestSection;
import com.example.testhost.content.TestTextSection;
import com.example.testhost.content.TestTone;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.RecordModel;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A list of records in one {@code varchar} column, through Hibernate. The test host runs {@code ddl-auto: validate}, so
 * starting this context at all proves the mapping agrees with the column in V10__test_repeater.sql. The host also has a
 * list of another class ({@code TestPost.sections}), so these tests prove too that each list gets its own class.
 *
 * <p>{@code @Transactional} rolls each test back. {@code flush()} sends the SQL now, and {@code clear()} makes
 * Hibernate forget the objects it has loaded, so the next {@code find} really reads the row.
 */
@SpringBootTest(classes = TestHostApplication.class)
@Transactional
class RecordStorageIT {

    @Autowired EntityManager em;

    @Test
    void roundTrip() {
        TestAuthorLink site = link("Website", "https://example.org");
        TestAuthorLink feed = link("Feed \"é\"", "https://example.org/feed?a=1&b=2");
        Long id = persist(site, feed);

        List<TestAuthorLink> loaded = em.find(TestAuthor.class, id).getLinks();

        assertThat(loaded).hasSize(2).doesNotContain(site, feed)
                .extracting(TestAuthorLink::getLabel, TestAuthorLink::getUrl, RecordModel::getRecordId)
                .containsExactly(
                        tuple(site.getLabel(), site.getUrl(), site.getRecordId()),
                        tuple(feed.getLabel(), feed.getUrl(), feed.getRecordId()));
        assertThat(site.getRecordId()).matches("[a-z0-9]{12}").isNotEqualTo(feed.getRecordId());
    }

    @Test
    void changeInsideARecordIsSaved() {
        Long id = persist(link("Website", "https://example.org"), link("Feed", "https://example.org/feed"));

        // Only a value inside a record changes: the list is the same object, and setLinks is never called.
        em.find(TestAuthor.class, id).getLinks().getFirst().setUrl("https://example.com");
        em.flush();
        em.clear();

        assertThat(em.find(TestAuthor.class, id).getLinks()).extracting(TestAuthorLink::getUrl)
                .containsExactly("https://example.com", "https://example.org/feed");
    }

    @Test
    void emptyListIsNull() {
        Long id = persist();

        assertThat(column(id)).isNull();
        List<TestAuthorLink> loaded = em.find(TestAuthor.class, id).getLinks();
        assertThat(loaded).isEmpty();

        loaded.add(link("Website", "https://example.org")); // the loaded list can be changed, and the change is saved
        em.flush();
        em.clear();
        assertThat(em.find(TestAuthor.class, id).getLinks()).hasSize(1);
    }

    @Test
    void anItemWithAnEmptyMixedListIsStoredAndLoaded() {
        TestPost post = new TestPost();
        post.setTitle("No sections");
        em.persist(post);
        em.flush();
        em.clear();

        assertThat(em.createNativeQuery("select sections from test_post where id = :id")
                .setParameter("id", post.getId()).getSingleResult()).isNull();
        assertThat(em.find(TestPost.class, post.getId()).getSections()).isEmpty();
    }

    @Test
    void addsToMixedListThroughHibernate() {
        Long id = persistPost(text("Hello"), gallery(link("Site", "https://example.org")));

        List<TestSection> loaded = em.find(TestPost.class, id).getSections();

        assertThat(loaded).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class);
        TestTextSection text = (TestTextSection) loaded.getFirst();
        assertThat(text.getHeading()).isEqualTo("Hello");
        assertThat(text.getTone()).isEqualTo(TestTone.LOUD);
        TestGallerySection gallery = (TestGallerySection) loaded.get(1);
        assertThat(gallery.getImages()).containsExactly(new MediaRef(2), new MediaRef(1));
        assertThat(gallery.getPhotographer()).isEqualTo(new LinkRef<>(7));
        assertThat(gallery.getLinks()).extracting(TestAuthorLink::getUrl).containsExactly("https://example.org");

        // Two levels down, and without any setter on the post: Hibernate must still see the change.
        gallery.getLinks().getFirst().setUrl("https://example.com");
        loaded.add(text("Bye"));
        em.flush();
        em.clear();

        loaded = em.find(TestPost.class, id).getSections();
        assertThat(loaded).hasSize(3);
        assertThat(((TestGallerySection) loaded.get(1)).getLinks()).extracting(TestAuthorLink::getUrl)
                .containsExactly("https://example.com");
    }

    /** Hibernate makes a RecordListType per field; each must read and write its own class, whichever it made last. */
    @Test
    void eachFieldKeepsItsOwnRecordClass() {
        Long postId = persistPost(text("Hello"));
        Long authorId = persist(link("Site", "https://example.org"));

        assertThat(em.find(TestPost.class, postId).getSections()).hasExactlyElementsOfTypes(TestTextSection.class);
        assertThat(em.find(TestAuthor.class, authorId).getLinks()).hasExactlyElementsOfTypes(TestAuthorLink.class);
    }

    @Test
    void recordsWithoutAClassOrThatCannotBeReadSurviveASave() {
        Long id = persistPost();
        store(id, WITH_UNREAD);

        TestPost post = em.find(TestPost.class, id);
        assertThat(post.getSections()).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class);
        post.setTitle("Another title");
        em.flush();
        em.clear();

        assertThat(em.find(TestPost.class, id).getTitle()).isEqualTo("Another title");
        assertThat(sections(id)).isEqualTo(WITH_UNREAD);

        // The same when the list itself changes.
        ((TestTextSection) em.find(TestPost.class, id).getSections().getFirst()).setHeading("Changed");
        em.flush();
        em.clear();
        assertThat(sections(id)).isEqualTo(WITH_UNREAD.replace("Hello", "Changed"));
    }

    /** A detached item (kept after its session ended) that is merged back brings its unread records along. */
    @Test
    void unreadRecordsSurviveAMerge() {
        Long id = persistPost();
        store(id, WITH_UNREAD);
        TestPost detached = em.find(TestPost.class, id);
        em.clear();

        detached.setTitle("Another title");
        em.merge(detached);
        em.flush();

        assertThat(sections(id)).isEqualTo(WITH_UNREAD);
    }

    /** Code sees an empty list, but the column must not become null. */
    @Test
    void aListOfOnlyUnreadRecordsIsNotEmptied() {
        Long id = persistPost();
        String gone = "[{\"_type\":\"gone\",\"_id\":\"g1\"}]";
        store(id, gone);

        TestPost post = em.find(TestPost.class, id);
        assertThat(post.getSections()).isEmpty();
        post.setTitle("Another title");
        em.flush();

        assertThat(sections(id)).isEqualTo(gone);
    }

    /**
     * If a copy of the list did not equal the list, Hibernate would take every loaded item for changed and write it
     * at every flush. Its statistics count the entities it has updated.
     */
    @Test
    void loadingWithoutChangingAnythingWritesNothing() {
        Long postId = persistPost();
        // Also with keys the class no longer has and lacks, which a save would drop and add.
        store(postId, WITH_UNREAD.replace("\"heading\":\"Hello\"", "\"removed\":1"));
        Long authorId = persist(link("Site", "https://example.org"));
        Statistics statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            TestPost post = em.find(TestPost.class, postId);
            assertThat(post.getSections()).hasSize(2);
            assertThat(em.find(TestAuthor.class, authorId).getLinks()).hasSize(1);
            em.flush();
            assertThat(statistics.getEntityUpdateCount()).isZero();

            post.setTitle("Another title"); // proof that the count works
            em.flush();
            assertThat(statistics.getEntityUpdateCount()).isEqualTo(1);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void storedShape() {
        TestAuthorLink site = link("Website", "https://example.org");
        Long id = persist(site, link("Feed", "https://example.org/feed"));

        JsonNode stored = JsonMapper.builder().build().readTree(column(id));

        assertThat(stored.isArray()).isTrue();
        assertThat(stored.size()).isEqualTo(2);
        JsonNode first = stored.get(0);
        assertThat(first.propertyNames()).containsExactly("_type", "_id", "label", "url");
        assertThat(first.get("_type").stringValue()).isEqualTo("test-author-link");
        assertThat(first.get("_id").stringValue()).isEqualTo(site.getRecordId());
        assertThat(first.get("label").stringValue()).isEqualTo("Website");
        assertThat(first.get("url").stringValue()).isEqualTo("https://example.org");
    }

    private Long persist(TestAuthorLink... links) {
        TestAuthor author = new TestAuthor();
        author.setName("Ann");
        author.getLinks().addAll(List.of(links));
        em.persist(author);
        em.flush();
        em.clear();
        return author.getId();
    }

    // A record of a class that is gone, one whose stored tone is no longer a constant, and one gone inside another.
    private static final String GONE = "{\"_type\":\"gone\",\"_id\":\"g1\",\"title\":\"Kept\",\"_refs\":{\"media\":[12]}}";
    private static final String WITH_UNREAD = "[" + String.join(",",
            "{\"_type\":\"text\",\"_id\":\"t1\",\"heading\":\"Hello\",\"body\":null,\"tone\":\"CALM\"}",
            GONE,
            "{\"_type\":\"text\",\"_id\":\"t2\",\"heading\":\"Old\",\"body\":null,\"tone\":\"SHOUTING\"}",
            "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[],\"photographer\":null,\"links\":[" + GONE + "],"
                    + "\"captions\":[]}")
            + "]";

    private Long persistPost(TestSection... sections) {
        TestPost post = new TestPost();
        post.setTitle("A post");
        post.getSections().addAll(List.of(sections));
        em.persist(post);
        em.flush();
        em.clear();
        return post.getId();
    }

    /** Writes the column past Hibernate's mapping, as if an older version of the site had. */
    private void store(Long postId, String json) {
        em.createNativeQuery("update test_post set sections = :json where id = :id")
                .setParameter("json", json).setParameter("id", postId).executeUpdate();
    }

    private String sections(Long postId) {
        return (String) em.createNativeQuery("select sections from test_post where id = :id")
                .setParameter("id", postId).getSingleResult();
    }

    private static TestTextSection text(String heading) {
        TestTextSection text = new TestTextSection();
        text.setHeading(heading);
        text.setTone(TestTone.LOUD);
        return text;
    }

    private static TestGallerySection gallery(TestAuthorLink... links) {
        TestGallerySection gallery = new TestGallerySection();
        gallery.setImages(List.of(new MediaRef(2), new MediaRef(1)));
        gallery.setPhotographer(new LinkRef<>(7));
        gallery.getLinks().addAll(List.of(links));
        return gallery;
    }

    /** The column as the database holds it, past Hibernate's mapping. */
    private String column(Long id) {
        return (String) em.createNativeQuery("select links from test_author where id = :id")
                .setParameter("id", id).getSingleResult();
    }

    private static TestAuthorLink link(String label, String url) {
        TestAuthorLink link = new TestAuthorLink();
        link.setLabel(label);
        link.setUrl(url);
        return link;
    }
}
