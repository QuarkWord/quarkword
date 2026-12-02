package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/** The README "Usage" examples, exactly as printed there, with their outputs. */
class ReadmeExampleTest {

    // README "Usage": a shortcode of your own
    @ApplicationScoped
    public static class YearShortcode implements ShortcodeProvider {

        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of(
                    "year",
                    (shortcode, context) -> shortcode.attributes().get("of").orElse("2026"));
        }
    }

    // README "Usage": a render_block_core/paragraph filter at WordPress's priority 10, after the core ones
    @ApplicationScoped
    @ForBlock("core/paragraph")
    @Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 50)
    public static class LeadParagraph implements BlockOutputFilter {

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            if (!block.attributes().path("lead").asBoolean(false)) {
                return content;
            }
            var tags = new HtmlTagProcessor(content);
            if (tags.nextTag("p")) {
                tags.addClass("is-lead");
            }
            return tags.getUpdatedHtml();
        }
    }

    @Test
    void theShortcodeJoinsTheContentChain() {
        TestChain chain = TestChain.builder().provider(new YearShortcode()).build();
        assertThat(chain.run("Since [year] -- or [year of=\"1999\"]")).isEqualTo("<p>Since 2026 &#8212; or 1999</p>\n");
    }

    @Test
    void theOutputFilterRunsForParagraphsOnly() {
        // @ForBlock("core/paragraph") as the container reads it: the filter is render_block_core/paragraph
        Pipeline.FilterSet filters = new Pipeline.FilterSet(
                List.of(), List.of(), List.of(), List.of(), Map.of("core/paragraph", List.of(new LeadParagraph())));
        Pipeline pipeline = new Pipeline(TestBlocks.types(), filters);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:paragraph {\"lead\":true} --><p>First</p><!-- /wp:paragraph -->"
                        + "<!-- wp:paragraph --><p>Second</p><!-- /wp:paragraph -->"
                        + "<!-- wp:test/static {\"lead\":true} --><p>Static</p><!-- /wp:test/static -->",
                TestBlocks.Context.NONE));
        assertThat(out).isEqualTo("<p class=\"is-lead\">First</p><p>Second</p><p>Static</p>");
    }
}
