package org.quarkword.core.deployment.theme;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.deployment.Failures;

/**
 * The synthetic theme's lists know only WordPress's values: WordPress's seven {@code html5} markup kinds, and its nine
 * post formats beyond {@code standard}. {@code none} is not one of them (an unset key declares nothing), so an unknown
 * value in either list fails the start, naming the key and the value.
 */
class SyntheticThemeConfigTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(SyntheticThemeConfigTest.class, Failures.class))
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.html5", "none,caption,nope")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.post-formats", "aside,nope")
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("quarkword.theme.synthetic.html5 names none")
                    .contains("quarkword.theme.synthetic.html5 names nope")
                    .contains("quarkword.theme.synthetic.post-formats names nope"));

    @Test
    void theApplicationDoesNotStart() {
        // assertException above checks the failure
    }
}
