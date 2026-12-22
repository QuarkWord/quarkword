package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A negative {@code quarkword.theme.inline-styles-limit} stops the start with a message naming the key. */
class InlineStylesLimitRefusedDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeStylesLimitDbTest::themes, Failures.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "-1")
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains("quarkword.theme.inline-styles-limit must be at least 0, not -1"));

    @Test
    void theStartFails() {
        // assertException above checks the failure
    }
}
