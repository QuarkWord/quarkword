package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderedAssets;

/**
 * The fallback page's password form under a block theme: the submit button wrapped as WordPress wraps it when
 * {@code wp_is_block_theme()} holds, then passed through the content filters, and the {@code wp-block-button}
 * stylesheet queued with it (WordPress's answer, recorded with PHP on a block theme). A single site with plain
 * permalinks whose {@code home} and {@code siteurl} carry the test port.
 */
class FallbackBlockThemeFormDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.withBlocksRender(
                    FallbackBlockThemeFormDbTest.class, QueuedStyles.class)
            .overrideConfigKey("quarkword.blocks-render.theme.block-theme", "true");

    /**
     * The page's late head markup names each style handle the request's rendering queued, so the test sees the queue
     * (a queued handle without inline CSS prints nothing of its own).
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class QueuedStyles implements RenderedAssets {

        @Inject
        BlockRenders renders;

        @Override
        public String lateHeadMarkup() {
            StringBuilder html = new StringBuilder();
            for (String handle : renders.scope().assets().styles()) {
                html.append("<!-- queued style: ").append(handle).append(" -->");
            }
            return html.toString();
        }

        @Override
        public String footerMarkup() {
            return "";
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void theFormWrapsItsButtonUnderABlockTheme() {
        String home = "http://localhost:" + RestAssured.port;
        TestData.textOption(dataSource, TestData.MAIN, "home", home);
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", home);
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        PostId id = TestData.post(
                dataSource, TestData.MAIN, "post", "publish", "locked", null, null, "2026-03-01T10:00:00Z", false);
        Jdbc.update(
                dataSource,
                "update qw_post set title = 'Locked', content = 'SECRET CONTENT', password = 's3' where id = ?",
                id.value());
        String page = Http.at("localhost:" + RestAssured.port, null)
                .get("/?p=" + id.value())
                .then()
                .statusCode(200)
                .extract()
                .asString();
        int start = page.indexOf("<div class=\"entry-content\">") + "<div class=\"entry-content\">".length();
        String content = page.substring(start, page.indexOf("</div>\n</article>", start));
        assertThat(content)
                .isEqualTo(
                        "<form action=\"" + home + "/wp-login.php?action=postpass\" class=\"post-password-form\""
                                + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"" + home
                                + "/?p="
                                + id.value()
                                + "\" /></p>\n<p>This content is password-protected. To view it, please enter the"
                                + " password below.</p>\n<p><label for=\"pwbox-" + id.value() + "\">Password: <input"
                                + " name=\"post_password\" id=\"pwbox-" + id.value()
                                + "\" type=\"password\" spellcheck=\"false\" required size=\"20\" /></label> <span"
                                + " class=\"wp-block-button\"><input type=\"submit\" name=\"Submit\""
                                + " class=\"wp-block-button__link wp-element-button\" value=\"Enter\" /></span></p>\n</form>\n");
        assertThat(page).doesNotContain("SECRET CONTENT").contains("<!-- queued style: wp-block-button -->");
    }
}
