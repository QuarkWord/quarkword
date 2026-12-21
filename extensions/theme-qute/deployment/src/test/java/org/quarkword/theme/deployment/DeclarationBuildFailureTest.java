package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A {@code quarkword-theme.json} with an unknown key stops the build, naming the file and the key's place. */
class DeclarationBuildFailureTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.buildOnly(Failures.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("qwa-baddecl"))
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains("QuarkWord theme: " + ThemeApp.root("qwa-baddecl")
                            + "/qwa-baddecl/quarkword-theme.json: /colour: unknown key"));

    @Test
    void theBuildFails() {
        // assertException above checks the failure
    }
}
