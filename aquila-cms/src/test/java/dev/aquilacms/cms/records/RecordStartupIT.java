package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.example.brokenrecords.forgotten.ForgottenAnnotationApp;
import com.example.brokenrecords.notalist.NotAListApp;
import com.example.brokenrecords.notarecord.NotARecordApp;
import com.example.brokenrecords.unmarkedbase.UnmarkedBaseApp;
import dev.aquilacms.core.AquilaStartupException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * What a developer sees when a site with a mistake in its records is started. Each case starts a whole application,
 * because Hibernate reads the same fields before the CMS does: its own complaint must not come instead of ours, nor
 * hide ours. Spring wraps whatever stops the startup, repeating the message in its own.
 */
class RecordStartupIT {

    @Test
    void listOfRecordsWithoutCmsRecords() {
        assertStops(ForgottenAnnotationApp.class, "ForgottenAnnotationApp$Thing.parts: ", "add @CmsRecords");
    }

    @Test
    void elementTypeThatIsNotARecord() {
        assertStops(NotARecordApp.class, "NotARecordApp$Thing.parts: ",
                "does not extend dev.aquilacms.cms.content.RecordModel");
    }

    @Test
    void abstractElementTypeWithoutCmsRecordBase() {
        assertStops(UnmarkedBaseApp.class, "UnmarkedBaseApp$Thing.parts: ", "add @CmsRecordBase to it");
    }

    @Test
    void cmsRecordsOnSomethingOtherThanAList() {
        assertStops(NotAListApp.class, "NotAListApp$Thing.parts: ", "declare the field as List<X>");
    }

    private static void assertStops(Class<?> app, String... messageParts) {
        // No tables: the mistake must be reported before anything is asked of the database.
        Throwable failure = catchThrowable(() -> new SpringApplicationBuilder(app)
                .run("--server.port=0", "--spring.jpa.hibernate.ddl-auto=none", "--spring.flyway.enabled=false",
                        "--spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID()).close());

        assertThat(failure).hasRootCauseInstanceOf(AquilaStartupException.class).hasMessageContainingAll(messageParts);
    }
}
