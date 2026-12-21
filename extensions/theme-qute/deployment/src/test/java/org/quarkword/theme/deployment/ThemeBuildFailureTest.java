package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A theme whose parent is not installed stops the build with WordPress's message, naming its style sheet. */
class ThemeBuildFailureTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.buildOnly(Failures.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("qwa-orphan"))
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains("QuarkWord theme: " + ThemeApp.root("qwa-orphan") + "/qwa-orphan/style.css: The parent"
                            + " theme is missing. Please install the \"qwa-missing\" parent theme."));

    @Test
    void theBuildFails() {
        // assertException above checks the failure
    }
}
