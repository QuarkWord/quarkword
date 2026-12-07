package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class BodyLimitWarningTest {

    @Test
    void anImportLimitAboveTheBodyLimitIsWarnedAbout() {
        assertThat(ImportWorker.bodyLimitWarning(Optional.of(20L * 1024 * 1024), 10L * 1024 * 1024))
                .hasValueSatisfying(text -> assertThat(text)
                        .contains("quarkword.import.max-size (20971520 bytes)")
                        .contains("quarkus.http.limits.max-body-size (10485760 bytes)")
                        .contains("quarkword.import.allowed-directories"));
    }

    @Test
    void noLimitOrOneWithinTheBodyLimitIsNot() {
        assertThat(ImportWorker.bodyLimitWarning(Optional.empty(), 1024)).isEmpty();
        assertThat(ImportWorker.bodyLimitWarning(Optional.of(1024L), 1024)).isEmpty();
        assertThat(ImportWorker.bodyLimitWarning(Optional.of(10L), 1024)).isEmpty();
    }
}
