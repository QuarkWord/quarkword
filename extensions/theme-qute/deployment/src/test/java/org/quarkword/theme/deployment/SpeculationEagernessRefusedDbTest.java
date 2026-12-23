package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A {@code quarkword.theme.speculation.eagerness} of {@code immediate}, which WordPress refuses for the rules it
 * prints, stops the start with a message naming the key.
 */
class SpeculationEagernessRefusedDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeStylesLimitDbTest::themes, Failures.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.speculation.eagerness", "immediate")
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains("quarkword.theme.speculation.eagerness must be auto, conservative, moderate or eager,"
                            + " not immediate"));

    @Test
    void theStartFails() {
        // assertException above checks the failure
    }
}
