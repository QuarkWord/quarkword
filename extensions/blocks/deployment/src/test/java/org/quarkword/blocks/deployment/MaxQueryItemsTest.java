package org.quarkword.blocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A block query item cap outside 1 to 10,000 stops the application at start-up. */
class MaxQueryItemsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Failures.class))
            .overrideConfigKey("quarkword.blocks.max-query-items", "0")
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("quarkword.blocks.max-query-items must be between 1 and 10000, not 0"));

    @Test
    void startUpFails() {
        // assertException above checks the failure
    }
}
