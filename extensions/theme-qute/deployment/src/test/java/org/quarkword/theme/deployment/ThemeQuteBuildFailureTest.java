package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A theme Qute file that reaches past the Qute API stops the build, naming the file, the line and the expression: a
 * theme packaged in the application and a theme in a directory alike, wherever the file stands in the theme.
 */
class ThemeQuteBuildFailureTest {

    static final String THEMES = "META-INF/quarkword/themes/";

    /** A directory root made for this test, holding the theme {@code qwbaddir}. */
    static final Path ROOT = Path.of("target/theme-qute-build-failure").toAbsolutePath();

    static final String PREPARED = prepare();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeQuteBuildFailureTest::themes, Failures.class)
            .overrideConfigKey("quarkus.datasource.\"quarkword\".devservices.enabled", "false")
            .overrideConfigKey("quarkword.theme.directories", PREPARED)
            .overrideConfigKey("quarkword.theme.default", "qwbad")
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains("QuarkWord theme: the application!/" + THEMES + "qwbad/qute/index.html: line 1: the"
                            + " namespace config: is not available to a theme file, in {config:x}")
                    .contains("QuarkWord theme: the application!/" + THEMES + "qwbad/qute/single.html: line 2: no"
                            + " section helper found for {#include /etc/passwd /}")
                    .contains("QuarkWord theme: the application!/" + THEMES + "qwbad/qute/sub/page.html: line 3:"
                            + " site.name has no member raw")
                    .contains("QuarkWord theme: the application!/" + THEMES + "qwbad/qute/document.html: line 1:"
                            + " the document shell has no root nosuch")
                    .contains("QuarkWord theme: " + PREPARED + "/qwbaddir/qute/index.html: line 1: the namespace"
                            + " config: is not available to a theme file, in {config:x}")
                    .contains("QuarkWord theme: " + PREPARED + "/qwbaddir/qute/page.html: line 1: a template has no"
                            + " root bodyClass")
                    .doesNotContain("qwgood"));

    /** The packaged themes: {@code qwbad}, whose files each hold one way out of the API, and {@code qwgood}. */
    static void themes(JavaArchive jar) {
        add(jar, "qwbad/style.css", "/*\nTheme Name: QW Bad\nVersion: 1.0\n*/\n");
        add(jar, "qwbad/qute/index.html", "{config:x}\n");
        add(jar, "qwbad/qute/single.html", "<p>ok</p>\n{#include /etc/passwd /}\n");
        add(jar, "qwbad/qute/sub/page.html", "<p>\n{#if false}\n{site.name.raw}{/if}</p>\n");
        add(jar, "qwbad/qute/document.html", "<html>{nosuch}{body}</html>\n");
        add(jar, "qwgood/style.css", "/*\nTheme Name: QW Good\nVersion: 1.0\n*/\n");
        add(jar, "qwgood/qute/index.html", "{#loop}{post.title}{#else}none{/loop}\n");
    }

    private static void add(JavaArchive jar, String path, String text) {
        jar.addAsResource(new StringAsset(text), THEMES + path);
    }

    /** The directory theme {@code qwbaddir}, made before the application is built. */
    static String prepare() {
        try {
            ThemeApp.deleteTree(ROOT);
            Path theme = ROOT.resolve("qwbaddir");
            Files.createDirectories(theme.resolve("qute"));
            Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QW Bad Directory\nVersion: 1.0\n*/\n");
            Files.writeString(theme.resolve("qute/index.html"), "{config:x}\n");
            Files.writeString(theme.resolve("qute/page.html"), "{bodyClass}\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ROOT.toString();
    }

    @Test
    void theBuildFails() {
        // assertException above checks the failure
    }
}
