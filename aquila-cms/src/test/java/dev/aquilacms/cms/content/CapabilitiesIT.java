package dev.aquilacms.cms.content;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestPost;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starting this context at all proves {@code ddl-auto: validate} accepts the test entities against the host
 * migration V3__test_content.sql: Flyway creates the tables, and then Hibernate checks each entity's columns.
 */
@SpringBootTest(classes = TestHostApplication.class)
class CapabilitiesIT {

    @Autowired EntityManager entityManager;

    @Test
    void newPublicationIsDraft() {
        assertThat(new TestPost().getPublication().getStatus()).isEqualTo(PublicationStatus.DRAFT);
    }

    // Writes need a transaction; in a test, @Transactional also rolls it back afterwards.
    @Test
    @Transactional
    void notTrashedExcludesTrashed() {
        // SimpleJpaRepository is what Spring Data builds behind an interface repository; here we make one by hand.
        var repository = new SimpleJpaRepository<TestAuthor, Long>(TestAuthor.class, entityManager);

        TestAuthor kept = new TestAuthor();
        kept.setName("Kept");
        TestAuthor trashed = new TestAuthor();
        trashed.setName("Trashed");
        trashed.getSoftDeletion().setDeletedAt(Instant.now());
        repository.saveAll(List.of(kept, trashed));

        assertThat(trashed.isTrashed()).isTrue();
        assertThat(repository.findAll(SoftDeletable.<TestAuthor>notTrashed()))
                .extracting(TestAuthor::getName)
                // Other tests share this database and leave authors behind, so only these two names are checked.
                .contains("Kept")
                .doesNotContain("Trashed");
    }
}
