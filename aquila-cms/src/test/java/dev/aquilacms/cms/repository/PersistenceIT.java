package dev.aquilacms.cms.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.HostThing;
import com.example.testhost.HostThingRepository;
import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestPost;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.ItemService;
import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.CmsRevision;
import dev.aquilacms.cms.model.ReferenceKind;
import dev.aquilacms.cms.model.RevisionState;
import dev.aquilacms.cms.service.CmsValidationException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = TestHostApplication.class)
class PersistenceIT {

    @Autowired HostThingRepository hostThings;
    @Autowired CmsRevisionRepository revisions;
    @Autowired CmsReferenceRepository references;
    @Autowired ItemService items;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    @Test
    void hostAndCmsRepositoriesBothWork() {
        HostThing thing = new HostThing();
        thing.setName("widget");
        Long thingId = hostThings.save(thing).getId();
        assertThat(hostThings.findById(thingId)).get().extracting(HostThing::getName).isEqualTo("widget");

        CmsRevision saved = revisions.saveAndFlush(new CmsRevision("both-work", 1, "{\"title\":\"Hello\"}"));
        CmsRevision loaded = revisions.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getDataJson()).isEqualTo("{\"title\":\"Hello\"}");
        assertThat(loaded.getState()).isEqualTo(RevisionState.PENDING);
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    @Test
    void cmsHistoryTableIsSeparate() {
        // H2 folds unquoted names to upper case; Boot's host Flyway table is created lower case, hence the quotes.
        assertThat(jdbc.queryForObject("select count(*) from cms_flyway_history", Integer.class)).isGreaterThan(0);
        assertThat(jdbc.queryForObject("select count(*) from \"flyway_schema_history\"", Integer.class))
                .isGreaterThan(0);
    }

    @Test
    void oneRevisionPerItem() {
        revisions.saveAndFlush(new CmsRevision("unique-rev", 7, "{}"));
        assertThatThrownBy(() -> revisions.saveAndFlush(new CmsRevision("unique-rev", 7, "{}")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(revisions.findByEntityTypeAndEntityIdAndState("unique-rev", 7, RevisionState.PENDING)).isPresent();
    }

    @Test
    void revisionsDeleteByItem() {
        revisions.saveAndFlush(new CmsRevision("rev-delete", 3, "{}"));
        // Derived delete queries need a transaction (Spring Data runs a select, then removes the loaded rows).
        new TransactionTemplate(txManager).executeWithoutResult(s -> revisions.deleteByEntityTypeAndEntityId("rev-delete", 3));
        assertThat(revisions.findByEntityTypeAndEntityIdAndState("rev-delete", 3, RevisionState.PENDING)).isEmpty();
    }

    @Test
    void referencesAreFoundByTargetAndDeletedBySource() {
        references.saveAndFlush(new CmsReference("ref-src", 1, CmsReference.MEDIA, 4242, ReferenceKind.RICH_TEXT));
        references.saveAndFlush(new CmsReference("ref-src", 1, CmsReference.MEDIA, 4243, ReferenceKind.REVISION));
        assertThat(references.findByTargetTypeAndTargetId(CmsReference.MEDIA, 4242)).hasSize(1);

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(s ->
                references.deleteBySourceTypeAndSourceIdAndKind("ref-src", 1, ReferenceKind.RICH_TEXT));
        assertThat(references.findByTargetTypeAndTargetId(CmsReference.MEDIA, 4242)).isEmpty();
        assertThat(references.findByTargetTypeAndTargetId(CmsReference.MEDIA, 4243)).hasSize(1);

        tx.executeWithoutResult(s -> references.deleteBySourceTypeAndSourceId("ref-src", 1));
        assertThat(references.findByTargetTypeAndTargetId(CmsReference.MEDIA, 4243)).isEmpty();
    }

    @Test
    void slugUniquenessIsCheckedByTheServiceNotTheDatabase() {
        // The ported "slug unique per type": the site's table has no unique index (it is the site's schema), so the
        // rule lives in ItemService.resolveSlug, which counts every row of the type.
        String slug = "unique-" + System.nanoTime();
        items.create("test-post", new ItemRequest(slug, postData("One")));
        assertThatThrownBy(() -> items.create("test-post", new ItemRequest(slug, postData("Two"))))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry("slug", "already in use"));
    }

    @Test
    void inPlaceMutationOfManagedEntityAndRevisionIsPersisted() throws Exception {
        long id = items.create("test-post", new ItemRequest(null, postData("Mutate " + System.nanoTime())))
                .entity().getId();
        revisions.saveAndFlush(new CmsRevision("mutation-type", id, "{\"data\":{}}"));
        Instant before = em.find(TestPost.class, id).getUpdatedAt();
        Thread.sleep(20);

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            // Managed entities: no save() call, only in-place changes, relying on Hibernate dirty checking.
            em.find(TestPost.class, id).setSummary("changed in place");
            revisions.findByEntityTypeAndEntityIdAndState("mutation-type", id, RevisionState.PENDING)
                    .orElseThrow().setDataJson("{\"data\":{\"title\":\"edited\"}}");
        });

        tx.executeWithoutResult(status -> {
            TestPost post = em.find(TestPost.class, id);
            assertThat(post.getSummary()).isEqualTo("changed in place");
            assertThat(post.getUpdatedAt()).isAfter(before);
            assertThat(revisions.findByEntityTypeAndEntityIdAndState("mutation-type", id, RevisionState.PENDING))
                    .get().extracting(CmsRevision::getDataJson).isEqualTo("{\"data\":{\"title\":\"edited\"}}");
        });
    }

    private static Map<String, Object> postData(String title) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        return data;
    }
}
