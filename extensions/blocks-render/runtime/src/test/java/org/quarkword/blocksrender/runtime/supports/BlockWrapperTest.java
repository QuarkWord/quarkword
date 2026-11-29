package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsHarness;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * {@code get_block_wrapper_attributes} and {@code apply_block_supports} on the readers' probe types: the merge of the
 * support output with the caller's extras, the escaping, the nesting, and the calls outside a block render. Every
 * expected value is WordPress 7.1.3's, from the readers' items or recorded through the parity driver's
 * supports_render on theme twentytwentyfive.
 */
class BlockWrapperTest {

    private static String render(String markup, ObjectNode extra) {
        SupportTestBlocks.extra = extra;
        try {
            return SupportsHarness.doBlocks(markup);
        } finally {
            SupportTestBlocks.extra = SupportTestBlocks.object("{}");
        }
    }

    private static String render(String markup) {
        return render(markup, SupportTestBlocks.object("{}"));
    }

    private static ObjectNode extra(String json) {
        return SupportTestBlocks.object(json);
    }

    @Test
    void generatedClassAlone() {
        // BT-G1
        assertThat(render("<!-- wp:qw/dyn /-->")).isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
    }

    @Test
    void extrasMerge() {
        // BT-G3: extra classes first, extra style after the support style, extra id and aria-label win, the rest in
        // order
        assertThat(
                        render(
                                "<!-- wp:qw/dyn {\"align\":\"full\",\"anchor\":\"a1\",\"ariaLabel\":\"Support label\",\"className\":\"user\",\"style\":{\"shadow\":\"0 0 4px red\"}} /-->",
                                extra(
                                        "{\"data-x\":\"1\",\"class\":\"extra user\",\"style\":\"color:blue;\",\"id\":\"extra-id\",\"aria-label\":\"Extra label\",\"role\":\"region\"}")))
                .isEqualTo(
                        "<div style=\"box-shadow:0 0 4px red;color:blue\" class=\"extra user alignfull wp-block-qw-dyn\" id=\"extra-id\" aria-label=\"Extra label\" data-x=\"1\" role=\"region\"></div>");
        // BT-G4: an empty extra id falls back to the anchor
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":\"from-anchor\"} /-->", extra("{\"id\":\"\"}")))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" id=\"from-anchor\"></div>");
        // BT-G5: trimmed, trailing semicolons stripped, joined with ";", then safecss
        assertThat(render(
                        "<!-- wp:qw/dyn {\"style\":{\"shadow\":\"0 0 4px red\"}} /-->",
                        extra("{\"style\":\"  color:blue;;  behavior:url(x.htc); width: expression(1);\"}")))
                .isEqualTo("<div style=\"box-shadow:0 0 4px red;color:blue\" class=\"wp-block-qw-dyn\"></div>");
        // BT-G6: extra style alone
        assertThat(render("<!-- wp:qw/dyn-plain /-->", extra("{\"style\":\"margin-top:0;\"}")))
                .isEqualTo("<div style=\"margin-top:0\" class=\"wp-block-qw-dyn-plain\"></div>");
        // BT-G7: runs of white space and duplicates of the support classes
        assertThat(render(
                        "<!-- wp:qw/dyn {\"align\":\"wide\"} /-->",
                        extra("{\"class\":\"  alignwide\\t\\nwp-block-qw-dyn  is-x \"}")))
                .isEqualTo("<div class=\"alignwide wp-block-qw-dyn is-x\"></div>");
        // BT-G8: integers and floats are cast, booleans, null and arrays are dropped
        assertThat(
                        render(
                                "<!-- wp:qw/dyn-plain /-->",
                                extra(
                                        "{\"class\":0,\"data-n\":5,\"data-f\":1.5,\"data-t\":true,\"data-null\":null,\"data-arr\":[\"a\"],\"id\":false,\"tabindex\":\"0\"}")))
                .isEqualTo("<div class=\"0 wp-block-qw-dyn-plain\" data-n=\"5\" data-f=\"1.5\" tabindex=\"0\"></div>");
    }

    @Test
    void escaping() {
        // BT-G9: values through esc_attr, names as given
        assertThat(render(
                        "<!-- wp:qw/dyn {\"className\":\"a\\\"b <c>\",\"anchor\":\"x\\\" onclick=\\\"y\"} /-->",
                        extra("{\"data-q\":\"it's & \\\"quoted\\\"\",\"data-x\\\" onload=\\\"alert(1)\":\"v\"}")))
                .isEqualTo(
                        "<div class=\"a&quot;b &lt;c&gt; wp-block-qw-dyn\" id=\"x&quot; onclick=&quot;y\" data-q=\"it&#039;s &amp; &quot;quoted&quot;\" data-x\" onload=\"alert(1)=\"v\"></div>");
        // BT-G10: esc_attr keeps encoded entities
        assertThat(render("<!-- wp:qw/dyn {\"ariaLabel\":\"Fish &amp; chips & peas\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" aria-label=\"Fish &amp; chips &amp; peas\"></div>");
        // recorded with WordPress: unicode kept, a bare entity-like text re-escaped, numeric references kept
        assertThat(render("<!-- wp:qw/dyn {\"className\":\"é <b>\"} /-->"))
                .isEqualTo("<div class=\"é &lt;b&gt; wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":\"a&amp;b &#039; &notanentity; &#x41;\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" id=\"a&amp;b &#039; &amp;notanentity; &#x41;\"></div>");
    }

    @Test
    void classNameFlags() {
        // BT-G11: className:false and customClassName:false give nothing at all
        assertThat(render("<!-- wp:qw/dyn-noclass {\"className\":\"mine\"} /-->"))
                .isEqualTo("<div ></div>");
        // BT-G12: no supports: still the generated class and className; align, anchor and ariaLabel ignored
        assertThat(
                        render(
                                "<!-- wp:qw/dyn-plain {\"className\":\"mine\",\"anchor\":\"no\",\"ariaLabel\":\"no\",\"align\":\"wide\"} /-->"))
                .isEqualTo("<div class=\"mine wp-block-qw-dyn-plain\"></div>");
    }

    @Test
    void callsOutsideABlockRender() {
        ScopeAccess.run(() -> {
            // BT-G24, BT-G25
            assertThat(SupportsHarness.WRAPPER.attributes()).isEmpty();
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("class", "x");
            extra.put("style", "color:red");
            assertThat(SupportsHarness.WRAPPER.attributes(extra)).isEqualTo("style=\"color:red\" class=\"x\"");
            assertThat(SupportsHarness.WRAPPER.applyBlockSupports()).isEmpty();
            // recorded with WordPress: "0" is a value, a rejected style still prints
            assertThat(SupportsHarness.WRAPPER.attributes(Map.of("id", "0"))).isEqualTo("id=\"0\"");
            assertThat(SupportsHarness.WRAPPER.attributes(Map.of("style", "behavior:url(x)")))
                    .isEqualTo("style=\"\"");
            return null;
        });
        // no render scope at all: the same answers
        assertThat(SupportsHarness.WRAPPER.attributes()).isEmpty();
        assertThat(SupportsHarness.WRAPPER.attributes(Map.of("id", "i"))).isEqualTo("id=\"i\"");
    }

    @Test
    void unregisteredAndRawSupportOutput() {
        // BT-G26: an unregistered block to render gives no support output, the extras print
        Pipeline pipeline = SupportsHarness.pipelineWith(
                BlockType.builder("qw/none").build(), new Probe("qw/none", Map.of("id", "i")));
        assertThat(ScopeAccess.run(
                        () -> pipeline.doBlocks("<!-- wp:qw/none {\"className\":\"c\"} /-->", SupportsHarness.NO_POST)))
                .isEqualTo("<div id=\"i\"></div>");
        // BT-G27: apply_block_supports before the merge, read inside the probe's render callback: the shadow CSS
        // keeps its semicolon
        Map<String, String> raw = readRaw(
                "<!-- wp:qw/dyn {\"align\":\"wide\",\"className\":\"u\",\"style\":{\"shadow\":\"1px 1px red\"},\"anchor\":\"z\"} /-->");
        assertThat(raw)
                .containsExactly(
                        Map.entry("class", "alignwide u wp-block-qw-dyn"),
                        Map.entry("style", "box-shadow:1px 1px red;"),
                        Map.entry("id", "z"));
        assertThat(readRaw("<!-- wp:qw/dyn-noclass {\"className\":\"c\"} /-->")).isEmpty();
    }

    /** {@code apply_block_supports()} as the first dynamic probe block's render callback sees it. */
    private static Map<String, String> readRaw(String markup) {
        List<Map<String, String>> seen = new ArrayList<>();
        SupportTestBlocks.Wrapper previous = SupportTestBlocks.wrapper;
        SupportTestBlocks.wrapper = (context, extra) -> {
            seen.add(SupportsHarness.WRAPPER.applyBlockSupports());
            return "";
        };
        try {
            SupportsHarness.doBlocks(markup);
        } finally {
            SupportTestBlocks.wrapper = previous;
        }
        return seen.get(0);
    }

    @Test
    void rejectedStyleStillPrints() {
        // BT-G28
        assertThat(render("<!-- wp:qw/dyn-plain /-->", extra("{\"style\":\"behavior:url(x)\"}")))
                .isEqualTo("<div style=\"\" class=\"wp-block-qw-dyn-plain\"></div>");
        // recorded with WordPress: "0", ";" and blank extra styles print style="" unless a support style stands
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\"0\"}")))
                .isEqualTo("<div style=\"\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\";\"}")))
                .isEqualTo("<div style=\"\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\"   \"}")))
                .isEqualTo("<div style=\"\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"style\":{\"shadow\":\"1px 1px red\"}} /-->", extra("{\"style\":\"   \"}")))
                .isEqualTo("<div style=\"box-shadow:1px 1px red\" class=\"wp-block-qw-dyn\"></div>");
        // recorded with WordPress: semicolon runs and inner spaces
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\"color:red;;;  \"}")))
                .isEqualTo("<div style=\"color:red\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\"color: red ;\"}")))
                .isEqualTo("<div style=\"color: red\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn /-->", extra("{\"style\":\" ; color:red ; ; \"}")))
                .isEqualTo("<div style=\"color:red\" class=\"wp-block-qw-dyn\"></div>");
    }

    @Test
    void nestedDynamicBlocks() {
        // BT-G29: each wrapper sees its own block and the parent is restored
        assertThat(
                        render(
                                "<!-- wp:qw/dyn {\"className\":\"outer\"} --><!-- wp:qw/dyn {\"className\":\"inner\",\"align\":\"wide\"} /--><!-- /wp:qw/dyn -->"))
                .isEqualTo(
                        "<div class=\"outer wp-block-qw-dyn\"><div class=\"alignwide inner wp-block-qw-dyn\"></div></div>");
    }

    @Test
    void throwingRendererRestoresTheWrapperBlock() {
        BlockRenderer failing = new BlockRenderer() {
            @Override
            public String blockName() {
                return "qw/fails";
            }

            @Override
            public String render(org.quarkword.blocks.BlockRenderContext context) {
                assertThat(ScopeAccess.current().blockToRender().map(b -> b.name()))
                        .contains("qw/fails");
                throw new IllegalStateException("renderer failed");
            }
        };
        Pipeline pipeline =
                SupportsHarness.pipelineWith(BlockType.builder("qw/fails").build(), failing);
        ScopeAccess.run(() -> {
            assertThatThrownBy(() -> pipeline.doBlocks(
                            "<!-- wp:qw/dyn --><!-- wp:qw/fails /--><!-- /wp:qw/dyn -->", SupportsHarness.NO_POST))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("renderer failed");
            assertThat(ScopeAccess.current().blockToRender()).isEmpty();
            assertThat(SupportsHarness.WRAPPER.attributes()).isEmpty();
            // the next render in the same scope is unaffected
            assertThat(pipeline.doBlocks("<!-- wp:qw/dyn /-->", SupportsHarness.NO_POST))
                    .isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
            return null;
        });
    }

    @Test
    void mergeWithTheOtherSupportsOutput() {
        // BS-G163 (reader C, qw/extra): the merge over the colour and spacing output the later task's beans give,
        // here stood in for by two supports returning what WordPress's colors and spacing return for that block
        WrapperSupport colors = support("colors", Map.of("class", "has-text-color has-a-color"));
        WrapperSupport spacing = support("spacing", Map.of("style", "padding:1px;"));
        List<WrapperSupport> supports = new ArrayList<>(SupportsHarness.coreWrapperSupports());
        supports.add(3, colors);
        supports.add(4, spacing);
        DefaultBlockWrapper wrapper = SupportsHarness.wrapperOver(SupportTestBlocks.types(), supports);
        SupportTestBlocks.Wrapper previous = SupportTestBlocks.wrapper;
        SupportTestBlocks.wrapper = (context, extra) -> wrapper.attributes(SupportTestBlocks.extras(extra));
        try {
            assertThat(
                            SupportsHarness.doBlocks(
                                    "<!-- wp:qw/extra {\"textColor\":\"a\",\"style\":{\"spacing\":{\"padding\":\"1px\"}}} /-->"))
                    .isEqualTo(
                            "<div style=\"padding:1px;color: blue\" class=\"extra qw-x wp-block-qw-extra has-text-color has-a-color\" id=\"given\" data-x=\"5\"></div>");
            // BS-G162 (qw/all): the raw pieces join with single spaces before the merge tidies them
            ScopeAccess.run(() -> {
                WrapperSupport typography =
                        support("typography", Map.of("class", "has-c-font-size", "style", "line-height:2;"));
                List<WrapperSupport> all = new ArrayList<>(SupportsHarness.coreWrapperSupports());
                all.add(3, colors);
                all.add(4, typography);
                all.add(5, spacing);
                DefaultBlockWrapper raw = SupportsHarness.wrapperOver(SupportTestBlocks.types(), all);
                SupportTestBlocks.wrapper = (context, extra) -> {
                    Map<String, String> pieces = raw.applyBlockSupports();
                    assertThat(pieces)
                            .containsExactly(
                                    Map.entry("class", "wp-block-qw-all has-text-color has-a-color has-c-font-size"),
                                    Map.entry("style", "line-height:2; padding:1px;"));
                    return raw.attributes(SupportTestBlocks.extras(extra));
                };
                assertThat(SupportsHarness.PIPELINE.doBlocks("<!-- wp:qw/all /-->", SupportsHarness.NO_POST))
                        .isEqualTo(
                                "<div style=\"line-height:2;padding:1px\" class=\"wp-block-qw-all has-text-color has-a-color has-c-font-size\"></div>");
                return null;
            });
        } finally {
            SupportTestBlocks.wrapper = previous;
        }
    }

    @Test
    void extraValueTypes() {
        ScopeAccess.run(() -> {
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("data-a", 1.0d);
            extra.put("data-b", 1e20d);
            extra.put("data-c", 1e-7d);
            extra.put("data-d", 0.1d);
            extra.put("data-e", -0.0d);
            extra.put("data-f", new BigInteger("100000000000000000000"));
            extra.put("data-g", 7);
            extra.put("data-h", 7L);
            extra.put("data-i", Boolean.FALSE);
            extra.put("data-j", List.of("a"));
            extra.put("data-k", null);
            extra.put("data-l", "");
            extra.put("data-m", SupportTestBlocks.json("\"text\""));
            extra.put("data-n", SupportTestBlocks.json("2.5"));
            extra.put("data-o", SupportTestBlocks.json("true"));
            extra.put("", "v");
            extra.put("0", "v");
            // recorded with WordPress
            assertThat(SupportsHarness.WRAPPER.attributes(extra))
                    .isEqualTo("data-a=\"1\" data-b=\"1.0E+20\" data-c=\"1.0E-7\" data-d=\"0.1\" data-e=\"-0\""
                            + " data-f=\"1.0E+20\" data-g=\"7\" data-h=\"7\" data-l=\"\" data-m=\"text\" data-n=\"2.5\""
                            + " =\"v\" 0=\"v\"");
            // a boolean or float in the merged names: "" and the PHP cast (recorded with WordPress)
            assertThat(SupportsHarness.WRAPPER.attributes(Map.of("class", Boolean.TRUE)))
                    .isEmpty();
            assertThat(SupportsHarness.WRAPPER.attributes(Map.of("class", 0.0d)))
                    .isEqualTo("class=\"0\"");
            assertThat(SupportsHarness.WRAPPER.attributes(Map.of("id", 0))).isEqualTo("id=\"0\"");
            return null;
        });
    }

    private static WrapperSupport support(String name, Map<String, String> output) {
        return new WrapperSupport() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
                return new LinkedHashMap<>(output);
            }
        };
    }

    /** A renderer writing the wrapper with fixed extras. */
    private record Probe(String blockName, Map<String, Object> extras) implements BlockRenderer {
        @Override
        public String render(org.quarkword.blocks.BlockRenderContext context) {
            return "<div " + SupportsHarness.WRAPPER.attributes(extras) + ">" + context.content() + "</div>";
        }
    }
}
