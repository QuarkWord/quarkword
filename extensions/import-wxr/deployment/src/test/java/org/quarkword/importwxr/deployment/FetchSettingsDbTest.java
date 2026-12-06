package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A host entry of the download settings that is no host stops the application at start, naming the setting. */
class FetchSettingsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(FetchSettingsDbTest.class)
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", "old.lan,http://old.lan/uploads")
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("quarkword.import.fetch.allowed-hosts: a private host is a host or host:port, not"
                            + " \"http://old.lan/uploads\""));

    @Test
    void theStartFails() {
        // the start fails; assertException checks why
    }
}
