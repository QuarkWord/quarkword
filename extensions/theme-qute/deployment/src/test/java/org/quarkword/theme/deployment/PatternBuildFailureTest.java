package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A theme pattern file WordPress would skip stops the build instead, naming the file: one without a {@code Slug}, one
 * whose {@code Title} is missing or empty (also when its first {@code Title:} line is empty and a later one is not, as
 * WordPress reads only the first), and a Qute pattern whose header comment is never closed or which prints a root a
 * pattern does not have. A slug WordPress only warns about does not stop it.
 */
class PatternBuildFailureTest {

    static final String THEMES = "META-INF/quarkword/themes/";

    static final String WHERE = "QuarkWord theme: the application!/" + THEMES + "qwbadpatterns/patterns/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(PatternBuildFailureTest::themes, Failures.class)
            .overrideConfigKey("quarkus.datasource.\"quarkword\".devservices.enabled", "false")
            .overrideConfigKey("quarkword.theme.default", "qwbadpatterns")
            .assertException(e -> assertThat(Failures.messages(e))
                    .contains(WHERE + "noslug.html: the pattern has no Slug")
                    .contains(WHERE + "notitle.html: the pattern has no Title")
                    .contains(WHERE + "sub/emptytitle.html: the pattern has no Title")
                    .contains(WHERE + "zerotitle.html: the pattern has no Title")
                    .contains(
                            WHERE + "unclosed.qute.html: line 5: unexpected non-text buffer at the end of the template"
                                    + " - unexpected state [COMMENT]: !\n")
                    .doesNotContain("<p>u</p>")
                    .contains(WHERE + "request.qute.html: line 5: a pattern has no root request")
                    .doesNotContain("badslug")
                    .doesNotContain("qwgoodpatterns"));

    /** {@code qwbadpatterns}, whose pattern files each lack something, and {@code qwgoodpatterns}. */
    static void themes(JavaArchive jar) {
        add(jar, "qwbadpatterns/style.css", "/*\nTheme Name: QW Bad Patterns\nVersion: 1.0\n*/\n");
        add(jar, "qwbadpatterns/templates/index.html", "<!-- wp:paragraph --><p>i</p><!-- /wp:paragraph -->\n");
        add(jar, "qwbadpatterns/patterns/noslug.html", "<!--\n * Title: No Slug\n-->\n<p>b-noslug</p>\n");
        add(jar, "qwbadpatterns/patterns/notitle.html", "<!--\n * Slug: qwbad/notitle\n-->\n<p>c-notitle</p>\n");
        add(
                jar,
                "qwbadpatterns/patterns/sub/emptytitle.html",
                "<!--\n * Title: \n * Title: Later\n * Slug: qwbad/emptytitle\n-->\n<p>p-emptytitle</p>\n");
        add(jar, "qwbadpatterns/patterns/zerotitle.html", "<!--\n * Title: 0\n * Slug: qwbad/zero\n-->\n<p>0</p>\n");
        add(
                jar,
                "qwbadpatterns/patterns/badslug.html",
                "<!--\n * Title: Bad Slug\n * Slug: qwbad/bad slug!\n-->\n<p/>\n");
        add(jar, "qwbadpatterns/patterns/unclosed.qute.html", "{!\nTitle: Unclosed\nSlug: qwbad/unclosed\n<p>u</p>\n");
        add(
                jar,
                "qwbadpatterns/patterns/request.qute.html",
                "{!\nTitle: Request\nSlug: qwbad/request\n!}\n<p>{request.search}</p>\n");
        add(jar, "qwgoodpatterns/style.css", "/*\nTheme Name: QW Good Patterns\nVersion: 1.0\n*/\n");
        add(jar, "qwgoodpatterns/templates/index.html", "<!-- wp:paragraph --><p>i</p><!-- /wp:paragraph -->\n");
        add(
                jar,
                "qwgoodpatterns/patterns/site.qute.html",
                "{!\nTitle: Site\nSlug: qwgood/site\n!}\n<p>{site.name} {theme:asset('a.png')}</p>\n");
    }

    private static void add(JavaArchive jar, String path, String text) {
        jar.addAsResource(new StringAsset(text), THEMES + path);
    }

    @Test
    void theBuildFails() {
        // assertException above checks the failure
    }
}
