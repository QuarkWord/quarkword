package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportContext;
import org.quarkword.importwxr.runtime.ImportStep;

/** Two steps for one phase stop the application at start, before any job runs. */
class DuplicateStepsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    DuplicateStepsDbTest.class, FirstAuthors.class, SecondAuthors.class)
            .assertException(failure ->
                    assertThat(Failures.messages(failure)).contains("two import steps for the phase AUTHORS"));

    @Test
    void theStartFails() {
        // the start fails; assertException checks why
    }

    @ApplicationScoped
    public static class FirstAuthors implements ImportStep {
        @Override
        public ImportPhase phase() {
            return ImportPhase.AUTHORS;
        }

        @Override
        public void run(ImportContext context) {}
    }

    @ApplicationScoped
    public static class SecondAuthors implements ImportStep {
        @Override
        public ImportPhase phase() {
            return ImportPhase.AUTHORS;
        }

        @Override
        public void run(ImportContext context) {}
    }
}
