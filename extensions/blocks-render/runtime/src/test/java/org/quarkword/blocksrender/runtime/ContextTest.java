package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.core.RenderContext;

/**
 * Block context against the reader's recorded outputs (RP-G24–RP-G35, {@code g-context.out}): providers, consumers,
 * the post's context, the {@code wp_template} rule, the asymmetry of the context filter and the stale attributes of a
 * nested provider. {@code core/group}'s layout classes (E3, README D1) are left out of the expectations.
 */
class ContextTest {

    private static final String CONSUMER = "<!-- wp:test/consumer /-->";

    static String render(String content) {
        return PipelineTest.doBlocks(content);
    }

    static String render(List<String> filters, String content, RenderContext ctx) {
        return ScopeAccess.run(() -> TestBlocks.pipeline(filters).doBlocks(content, ctx));
    }

    @Test
    void providerDefaultFlowsToConsumer() {
        assertThat(render("<!-- wp:test/provider -->" + CONSUMER + "<!-- /wp:test/provider -->"))
                .isEqualTo("<section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;dx&quot;}\"></i></section>");
    }

    @Test
    void unsetAttributeWithoutDefaultIsNotProvided() {
        assertThat(render("<!-- wp:test/provider {\"x\":\"X1\"} -->" + CONSUMER + "<!-- /wp:test/provider -->"))
                .isEqualTo("<section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;X1&quot;}\"></i></section>");
    }

    @Test
    void invalidProviderAttributeFallsBackBeforeProviding() {
        assertThat(render("<!-- wp:test/provider {\"x\":5,\"n\":\"7\"} -->" + CONSUMER + "<!-- /wp:test/provider -->"))
                .isEqualTo(
                        "<section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;dx&quot;,&quot;test/n&quot;:&quot;7&quot;}\"></i></section>");
    }

    @Test
    void contextPassesThroughABlockThatDoesNotUseIt() {
        assertThat(render("<!-- wp:test/provider {\"x\":\"deep\"} --><!-- wp:group --><div>" + CONSUMER
                        + "</div><!-- /wp:group --><!-- /wp:test/provider -->"))
                .isEqualTo(
                        "<section ctx=\"[]\"><div><i ctx=\"{&quot;test/x&quot;:&quot;deep&quot;}\"></i></div></section>");
    }

    @Test
    void nearestProviderWins() {
        assertThat(render("<!-- wp:test/provider {\"x\":\"outer\"} --><!-- wp:test/provider {\"x\":\"inner\"} -->"
                        + CONSUMER + "<!-- /wp:test/provider --><!-- /wp:test/provider -->"))
                .isEqualTo(
                        "<section ctx=\"[]\"><section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;inner&quot;}\"></i></section></section>");
    }

    @Test
    void providerDoesNotSeeItsOwnContext() {
        assertThat(
                        render(
                                "<!-- wp:test/provider {\"x\":\"self\"} --><!-- wp:paragraph --><p>c</p><!-- /wp:paragraph --><!-- /wp:test/provider -->"))
                .isEqualTo("<section ctx=\"[]\"><p class=\"wp-block-paragraph\">c</p></section>");
    }

    @Test
    void consumerOutsideAProviderGetsNothing() {
        assertThat(render(CONSUMER)).isEqualTo("<i ctx=\"[]\"></i>");
    }

    @Test
    void topLevelContextComesFromThePost() {
        RenderContext page = TestBlocks.Context.of(12, "page");
        assertThat(render(List.of(), CONSUMER, page))
                .isEqualTo("<i ctx=\"{&quot;postId&quot;:12,&quot;postType&quot;:&quot;page&quot;}\"></i>");
        assertThat(render(List.of(), "<!-- wp:group --><div>" + CONSUMER + "</div><!-- /wp:group -->", page))
                .isEqualTo("<div><i ctx=\"{&quot;postId&quot;:12,&quot;postType&quot;:&quot;page&quot;}\"></i></div>");
    }

    @Test
    void templatePostTypeStripsThePostContext() {
        assertThat(render(List.of(), CONSUMER, TestBlocks.Context.of(3, "wp_template")))
                .isEqualTo("<i ctx=\"[]\"></i>");
    }

    /** RP-G33: on an inner block the filter sees the reduced context, and keys it adds stay. */
    @Test
    void innerContextFilterKeepsExtraKeys() {
        assertThat(render(
                        List.of("context"),
                        "<!-- wp:test/provider -->" + CONSUMER + "<!-- /wp:test/provider -->",
                        TestBlocks.Context.NONE))
                .isEqualTo(
                        "<section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;filtered&quot;,&quot;extra&quot;:&quot;E&quot;}\"></i></section>");
    }

    /** RP-G34: at the top level the filter sees the available context, and only the used keys reach the block. */
    @Test
    void topLevelContextFilterIsReducedToUsedKeys() {
        assertThat(render(List.of("context-top"), CONSUMER, TestBlocks.Context.NONE))
                .isEqualTo("<i ctx=\"{&quot;test/x&quot;:&quot;top&quot;}\"></i>");
        assertThat(render(
                        List.of("context-top"),
                        "<!-- wp:group --><div>" + CONSUMER + "</div><!-- /wp:group -->",
                        TestBlocks.Context.NONE))
                .isEqualTo("<div><i ctx=\"{&quot;test/x&quot;:&quot;top&quot;}\"></i></div>");
    }

    /** RP-G35: a data filter on a top-level provider changes the context; on a nested provider it is stale. */
    @Test
    void dataFilterOnProviderIsStaleWhenNested() {
        assertThat(render(
                        List.of("data-provider"),
                        "<!-- wp:test/provider -->" + CONSUMER + "<!-- /wp:test/provider -->",
                        TestBlocks.Context.NONE))
                .isEqualTo("<section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;via-data&quot;}\"></i></section>");
        assertThat(render(
                        List.of("data-provider"),
                        "<!-- wp:group --><div><!-- wp:test/provider -->" + CONSUMER
                                + "<!-- /wp:test/provider --></div><!-- /wp:group -->",
                        TestBlocks.Context.NONE))
                .isEqualTo(
                        "<div><section ctx=\"[]\"><i ctx=\"{&quot;test/x&quot;:&quot;dx&quot;}\"></i></section></div>");
    }

    /** RP-G60: the nested provider with children keeps its stale attributes; the leaf provider sees the change. */
    @Test
    void nestedProviderWithChildrenKeepsStaleAttributes() {
        assertThat(render(
                        List.of("data-provider"),
                        "<!-- wp:group --><div><!-- wp:test/provider2 -->" + CONSUMER
                                + "<!-- /wp:test/provider2 --><!-- wp:test/provider2 /--></div><!-- /wp:group -->",
                        TestBlocks.Context.NONE))
                .isEqualTo(
                        "<div><p2 x=\"dx\"><i ctx=\"{&quot;test/x&quot;:&quot;dx&quot;}\"></i></p2><p2 x=\"via-data\"></p2></div>");
    }
}
