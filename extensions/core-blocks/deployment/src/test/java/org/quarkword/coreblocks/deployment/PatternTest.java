package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;

/**
 * {@code core/pattern} as WordPress 7.1.3 renders it (its php runs, with the same patterns registered): the registered
 * pattern's blocks in place of the block with no wrapper, nothing for a slug naming no registered pattern, and the
 * request's guard on the slug.
 */
class PatternTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(PatternTest.class, CoreRenders.class, SitePatterns.class);

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";

    @Inject
    BlockRendering rendering;

    @Test
    void registered() {
        // nested patterns resolve, the quotes stay as written, no wrapper, the pattern's style queued
        CoreRenders.Rendered html = render("<!-- wp:pattern {\"slug\":\"qw-test/nest\"} /-->"
                + "<!-- wp:pattern {\"slug\":\"qw-test/greeting\"} /-->");
        assertThat(html.html())
                .isEqualTo(P_OPEN + "outer</p>\n" + P_OPEN + "\"Hi\" -- :)</p>\n\n" + P_OPEN + "\"Hi\" -- :)</p>\n");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-pattern");
    }

    @Test
    void unknown() {
        // no slug, an empty one, an unregistered one, and a registered name in another case or with a space
        CoreRenders.Rendered html = render("[none]<!-- wp:pattern /-->[empty]<!-- wp:pattern {\"slug\":\"\"} /-->"
                + "[unknown]<!-- wp:pattern {\"slug\":\"qw-test/none\"} /-->"
                + "[case]<!-- wp:pattern {\"slug\":\"QW-TEST/GREETING\"} /-->"
                + "[space]<!-- wp:pattern {\"slug\":\" qw-test/greeting\"} /-->[end]");
        assertThat(html.html()).isEqualTo("[none][empty][unknown][case][space][end]");
        assertThat(html.styles()).isEmpty();
    }

    @Test
    void slugsThatAreNoText() {
        // the attribute schema drops a slug that is not a text
        String markup = "";
        for (String slug :
                new String[] {"5", "true", "[\"qw-test/greeting\"]", "{\"a\":\"qw-test/greeting\"}", "null", "0", "1.5"
                }) {
            markup += "[" + slug + "]<!-- wp:pattern {\"slug\":" + slug + "} /-->";
        }
        assertThat(render(markup + "[end]").html())
                .isEqualTo("[5][true][[\"qw-test/greeting\"]][{\"a\":\"qw-test/greeting\"}][null][0][1.5][end]");
    }

    @Test
    void ring() {
        // a pattern holding itself shows once; a ring a -> b -> a shows a, then b
        CoreRenders.Rendered html = render("<!-- wp:pattern {\"slug\":\"qw-test/self\"} /-->"
                + "<!-- wp:pattern {\"slug\":\"qw-test/ring-a\"} /-->");
        assertThat(html.html()).isEqualTo(P_OPEN + "self</p>\n" + P_OPEN + "a</p>\n\n\n\n" + P_OPEN + "b</p>\n\n\n");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-pattern");
    }

    @Test
    void corePatternAbsent() {
        // WordPress registers its core patterns, and renders this one as a Query of the latest post; they are not
        // registered before the theme engine (D75)
        CoreRenders.Rendered html = render("<!-- wp:pattern {\"slug\":\"core/query-standard-posts\"} /-->");
        assertThat(html.html()).isEmpty();
        assertThat(html.styles()).isEmpty();
    }

    private CoreRenders.Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }
}
