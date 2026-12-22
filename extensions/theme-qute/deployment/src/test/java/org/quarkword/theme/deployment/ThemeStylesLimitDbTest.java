package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.theme.runtime.styles.StylePrinter;
import org.quarkword.theme.runtime.styles.ThemeStyleSource;

/**
 * {@code quarkword.theme.inline-styles-limit} set to {@code 0}: no stylesheet is inlined, every declared style of
 * {@code qwcanvas} is a link, as WordPress prints them when {@code styles_inline_size_limit} answers 0.
 */
class ThemeStylesLimitDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeStylesLimitDbTest::themes, ThemeStylesLimitDbTest.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    /** {@code qwcanvas} copied whole. */
    static void themes(JavaArchive jar) {
        Path root = Path.of("src/test/resources/jar-themes/qwcanvas");
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .forEach(file -> jar.addAsResource(
                            file.toFile(), "META-INF/quarkword/themes/qwcanvas/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Inject
    StylePrinter printer;

    @Inject
    ThemeStyleSource theme;

    @Test
    void theConfiguredLimitInlinesNothing() {
        assertThat(printer.limit()).isZero();
        List<String> queue = theme.handles();
        assertThat(queue).containsExactly("qwcanvas-style", "qwcanvas-urls");
        Set<String> printed = new HashSet<>();
        Map<String, String> inlined = printer.inline(queue, "http://example.org", printer.limit(), printed);
        assertThat(inlined).isEmpty();
        assertThat(printer.print(queue, "http://example.org", inlined, printed))
                .isEqualTo("<link rel='stylesheet' id='qwcanvas-style-css' href='http://example.org/wp-content/themes/"
                        + "qwcanvas/style.css?ver=1.0' media='all' />\n<link rel='stylesheet' id='qwcanvas-urls-css' "
                        + "href='http://example.org/wp-content/themes/qwcanvas/css/urls.css?ver=1.0' media='all' />\n");
    }
}
