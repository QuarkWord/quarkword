package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The heading, list and shortcode blocks and the details filter, each render a request of its own. The values are
 * WordPress 7.1.3's for the same markup with {@code do_blocks} on a classic theme; an empty output queues nothing, as
 * a render in a fresh WordPress process shows.
 */
class TextBlocksTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(TextBlocksTest.class, CoreRenders.class);

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    @Test
    void headingClassGoesOnTheFirstHeadingTag() {
        Rendered after = render("<!-- wp:heading {\"level\":3} --><span>x</span><h3 class=\"has-x\">T</h3><h2>u</h2>"
                + "<!-- /wp:heading -->");
        assertThat(after)
                .isEqualTo(new Rendered(
                        "<span>x</span><h3 class=\"has-x wp-block-heading\">T</h3><h2>u</h2>",
                        List.of("wp-block-heading"),
                        List.of(),
                        Map.of(),
                        Map.of(),
                        "",
                        List.of()));

        // no heading tag: the content as it is
        Rendered noHeading = render("<!-- wp:heading --><p>T</p><!-- /wp:heading -->");
        assertThat(noHeading.html()).isEqualTo("<p>T</p>");
        assertThat(noHeading.styles()).containsExactly("wp-block-heading");

        // a void block and the content 0 render nothing and queue nothing
        for (String markup : List.of("<!-- wp:heading /-->", "<!-- wp:heading -->0<!-- /wp:heading -->")) {
            Rendered empty = render(markup);
            assertThat(empty.html()).as(markup).isEmpty();
            assertThat(empty.styles()).as(markup).isEmpty();
        }
    }

    @Test
    void listClassGoesOnEachListBlock() {
        Rendered nested = render("<!-- wp:list --><ul><!-- wp:list-item --><li>a<!-- wp:list {\"ordered\":true} --><ol>"
                + "<!-- wp:list-item --><li>b</li><!-- /wp:list-item --></ol><!-- /wp:list --></li>"
                + "<!-- /wp:list-item --></ul><!-- /wp:list -->");
        assertThat(nested.html())
                .isEqualTo("<ul class=\"wp-block-list\"><li>a<ol class=\"wp-block-list\"><li>b</li></ol></li></ul>");
        assertThat(nested.styles()).containsExactly("wp-block-list-item", "wp-block-list");
    }

    @Test
    void detailsClosedGivesImagesLowPriority() {
        String image =
                "<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"http://example.org/x.jpg\" alt=\"\"/>"
                        + "</figure><!-- /wp:image -->";
        String layout = "<details class=\"wp-block-details is-layout-flow wp-block-details-is-layout-flow\"";

        // closed: every img gets fetchpriority low, an existing value replaced
        Rendered closed = render("<!-- wp:details --><details class=\"wp-block-details\"><summary>S</summary>" + image
                + "<img src=y fetchpriority=high></details><!-- /wp:details -->");
        assertThat(closed.html())
                .isEqualTo(layout + "><summary>S</summary><figure class=\"wp-block-image\"><img fetchpriority=\"low\""
                        + " src=\"http://example.org/x.jpg\" alt=\"\"/></figure><img src=y fetchpriority=\"low\">"
                        + "</details>");
        assertThat(closed.styles()).containsExactly("wp-block-image", "wp-block-details");

        // open: unchanged
        Rendered open = render("<!-- wp:details {\"showContent\":true} --><details class=\"wp-block-details\" open>"
                + "<summary>S</summary>" + image + "</details><!-- /wp:details -->");
        assertThat(open.html())
                .isEqualTo(layout + " open><summary>S</summary><figure class=\"wp-block-image\"><img"
                        + " src=\"http://example.org/x.jpg\" alt=\"\"/></figure></details>");

        // a saved showContent the block's schema rejects still counts as saved: "yes" is truthy
        Rendered invalid = render("<!-- wp:details {\"showContent\":\"yes\"} --><details class=\"wp-block-details\">"
                + "<summary>S</summary>" + image + "</details><!-- /wp:details -->");
        assertThat(invalid.html())
                .isEqualTo(layout + "><summary>S</summary><figure class=\"wp-block-image\"><img"
                        + " src=\"http://example.org/x.jpg\" alt=\"\"/></figure></details>");
    }

    @Test
    void shortcodeBlockIsAutopOnly() {
        Rendered text = render("<!-- wp:shortcode -->\n[yr]\nline two\n\nPara\n<!-- /wp:shortcode -->");
        assertThat(text.html()).isEqualTo("<p>[yr]<br />\nline two</p>\n<p>Para</p>\n");
        // the handle WordPress registers without a file is queued as WordPress queues it
        assertThat(text.styles()).containsExactly("wp-block-shortcode");

        Rendered empty = render("<!-- wp:shortcode /-->");
        assertThat(empty.html()).isEmpty();
        assertThat(empty.styles()).isEmpty();
    }
}
