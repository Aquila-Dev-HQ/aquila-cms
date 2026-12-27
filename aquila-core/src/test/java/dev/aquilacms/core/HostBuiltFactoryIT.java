package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.example.coreapp.docs.base.AbstractDoc;
import com.example.coreapp.docs.hostemf.HostEmfDocsApp;
import org.junit.jupiter.api.Test;

/**
 * An application that builds its own {@code EntityManagerFactory} never receives Aquila's plan, so base-typed
 * associations aren't supported there. What matters is that it refuses to start, rather than running with a
 * relation that points nowhere.
 *
 * <p>The {@code no-assertions} execution in {@code pom.xml} runs this class, in a JVM without {@code -ea}, like a
 * real site's. With {@code -ea} (an IDE's usual setting) an internal Hibernate {@code assert} fails first, with no
 * message, so this test fails there.
 */
class HostBuiltFactoryIT {

    @Test
    void hostBuiltFactoryFailsAtStartup() {
        // close() is only reached if the application starts; then nothing is thrown, and the assertion fails.
        Throwable failure = catchThrowable(() -> DocsAssertions.start(HostEmfDocsApp.class).close());

        // Hibernate's own error comes before Aquila's check, which needs a started Hibernate. Naming the base
        // rules out an unrelated failure, such as the database. The exception type and the rest of the wording are
        // Hibernate's to change, so they aren't pinned.
        assertThat(failure).isNotNull().rootCause().hasMessageContaining(AbstractDoc.class.getName());
    }
}
