package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsHarness;
import org.quarkword.blocksrender.runtime.supports.wrapper.GeneratedClassNameSupport;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The wrapper-only supports (align, anchor, aria-label, custom and generated class names, shadow) on the readers'
 * probe types, the bean order, the untouched static blocks and the attributes the supports register. Every expected
 * value is WordPress 7.1.3's: reader D's items, or its output recorded through the parity driver's supports_render
 * on theme twentytwentyfive.
 */
class WrapperSupportsTest {

    private static String render(String markup) {
        SupportTestBlocks.extra = SupportTestBlocks.object("{}");
        return SupportsHarness.doBlocks(markup);
    }

    @Test
    void beansRunInRegistryOrder() {
        List<WrapperSupport> beans = SupportsHarness.coreWrapperSupports();
        assertThat(beans.stream().map(WrapperSupport::name))
                .containsExactly(
                        "align",
                        "custom-classname",
                        "generated-classname",
                        "colors",
                        "typography",
                        "border",
                        "spacing",
                        "dimensions",
                        "shadow",
                        "aria-label",
                        "anchor");
        for (WrapperSupport bean : beans) {
            assertThat(SupportsHarness.priority(bean))
                    .as(bean.name())
                    .isEqualTo(SupportOrder.WRAPPER_POSITIONS.get(bean.name()));
        }
        // the registry positions are the whole WordPress order, highest first
        List<Integer> positions = new ArrayList<>(SupportOrder.WRAPPER_POSITIONS.values());
        positions.sort(null);
        assertThat(positions).containsExactly(100, 200, 300, 400, 500, 600, 700, 800, 900, 1000, 1100);
    }

    @Test
    void align() {
        // BT-G13: the enum is fixed whatever the list says
        assertThat(render("<!-- wp:qw/dyn-alignw {\"align\":\"left\"} /-->"))
                .isEqualTo("<div class=\"alignleft wp-block-qw-dyn-alignw\"></div>");
        // BT-G14: outside the enum, dropped by validation
        assertThat(render("<!-- wp:qw/dyn {\"align\":\"bogus\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
        // BT-G15: a block's own align without an enum takes any string
        assertThat(render("<!-- wp:qw/dyn-ownalign {\"align\":\"bogus value\"} /-->"))
                .isEqualTo("<div class=\"alignbogus value wp-block-qw-dyn-ownalign\"></div>");
        // BT-G16: "" is in the enum
        assertThat(render("<!-- wp:qw/dyn {\"align\":\"\"} /-->"))
                .isEqualTo("<div class=\"align wp-block-qw-dyn\"></div>");
        // BT-G17
        assertThat(render("<!-- wp:qw/dyn {\"align\":\"center\"} /--><!-- wp:qw/dyn {\"align\":\"right\"} /-->"))
                .isEqualTo(
                        "<div class=\"aligncenter wp-block-qw-dyn\"></div><div class=\"alignright wp-block-qw-dyn\"></div>");
        // recorded with WordPress
        assertThat(render("<!-- wp:qw/dyn-ownalign {\"align\":\"0\"} /-->"))
                .isEqualTo("<div class=\"align0 wp-block-qw-dyn-ownalign\"></div>");
        assertThat(render("<!-- wp:qw/dyn-ownalign {\"align\":\"\"} /-->"))
                .isEqualTo("<div class=\"align wp-block-qw-dyn-ownalign\"></div>");
    }

    @Test
    void anchor() {
        // BT-G18, BT-G19, BT-G20
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":\"\"} /-->")).isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":5} /-->")).isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":\"Über uns & mehr\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" id=\"Über uns &amp; mehr\"></div>");
        // recorded with WordPress: "0" is a non-empty string
        assertThat(render("<!-- wp:qw/dyn {\"anchor\":\"0\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" id=\"0\"></div>");
    }

    @Test
    void ariaLabel() {
        // BT-G21, BT-G22
        assertThat(render("<!-- wp:qw/dyn {\"ariaLabel\":\"\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn-skip {\"ariaLabel\":\"Hidden\",\"style\":{\"shadow\":\"0 0 2px red\"}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn-skip\"></div>");
        // recorded with WordPress: "0" is kept, and an empty extra does not hide it
        assertThat(render("<!-- wp:qw/dyn {\"ariaLabel\":\"0\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\" aria-label=\"0\"></div>");
        SupportTestBlocks.extra = SupportTestBlocks.object("{\"aria-label\":\"\"}");
        try {
            assertThat(SupportsHarness.doBlocks("<!-- wp:qw/dyn {\"ariaLabel\":\"0\"} /-->"))
                    .isEqualTo("<div class=\"wp-block-qw-dyn\" aria-label=\"0\"></div>");
        } finally {
            SupportTestBlocks.extra = SupportTestBlocks.object("{}");
        }
    }

    @Test
    void customClassName() {
        // BT-G23: verbatim, the final merge de-duplicates
        assertThat(render("<!-- wp:qw/dyn {\"className\":\"  a   a b  \"} /-->"))
                .isEqualTo("<div class=\"a b wp-block-qw-dyn\"></div>");
        // recorded with WordPress
        assertThat(render("<!-- wp:qw/dyn {\"className\":\"0\"} /-->"))
                .isEqualTo("<div class=\"0 wp-block-qw-dyn\"></div>");
        SupportTestBlocks.extra = SupportTestBlocks.object("{\"class\":\"x x y\"}");
        try {
            assertThat(SupportsHarness.doBlocks("<!-- wp:qw/dyn {\"className\":\"x\"} /-->"))
                    .isEqualTo("<div class=\"x y wp-block-qw-dyn\"></div>");
        } finally {
            SupportTestBlocks.extra = SupportTestBlocks.object("{}");
        }
    }

    @Test
    void classSplitsOnAsciiWhitespaceOnly() {
        // \v, \f and \r separate; NBSP, U+2003 and U+0085 do not
        try {
            for (String separator : List.of("\u000b", "\f", "\r", "\t", "\n", " ")) {
                SupportTestBlocks.extra = SupportTestBlocks.object("{}").put("class", "a" + separator + "b");
                assertThat(SupportsHarness.doBlocks("<!-- wp:qw/dyn /-->"))
                        .as("separator U+%04X", (int) separator.charAt(0))
                        .isEqualTo("<div class=\"a b wp-block-qw-dyn\"></div>");
            }
            for (String kept : List.of("\u00a0", "\u2003", "\u0085")) {
                SupportTestBlocks.extra = SupportTestBlocks.object("{}").put("class", "a" + kept + "b");
                assertThat(SupportsHarness.doBlocks("<!-- wp:qw/dyn /-->"))
                        .as("kept U+%04X", (int) kept.charAt(0))
                        .isEqualTo("<div class=\"a" + kept + "b wp-block-qw-dyn\"></div>");
            }
        } finally {
            SupportTestBlocks.extra = SupportTestBlocks.object("{}");
        }
    }

    @Test
    void generatedClassName() {
        // BT-G34–BT-G39
        assertThat(GeneratedClassNameSupport.defaultClassName("core/group")).isEqualTo("wp-block-group");
        assertThat(GeneratedClassNameSupport.defaultClassName("core-embed/youtube"))
                .isEqualTo("wp-block-embed-youtube");
        assertThat(GeneratedClassNameSupport.defaultClassName("my-plugin/foo-bar"))
                .isEqualTo("wp-block-my-plugin-foo-bar");
        assertThat(GeneratedClassNameSupport.defaultClassName("core/navigation-link"))
                .isEqualTo("wp-block-navigation-link");
        assertThat(GeneratedClassNameSupport.defaultClassName("acme/core-thing"))
                .isEqualTo("wp-block-acme-core-thing");
        assertThat(GeneratedClassNameSupport.defaultClassName("plain")).isEqualTo("wp-block-plain");
        // recorded with WordPress: core- is removed once, every slash is replaced
        assertThat(GeneratedClassNameSupport.defaultClassName("core/core-x")).isEqualTo("wp-block-core-x");
        assertThat(GeneratedClassNameSupport.defaultClassName("core-x/y")).isEqualTo("wp-block-x-y");
        assertThat(GeneratedClassNameSupport.defaultClassName("")).isEqualTo("wp-block-");
        assertThat(GeneratedClassNameSupport.defaultClassName("a/b/c")).isEqualTo("wp-block-a-b-c");
    }

    @Test
    void shadow() {
        // BT-G41–BT-G44
        assertThat(render("<!-- wp:qw/dyn {\"style\":{\"shadow\":\"var:preset|shadow|deep\"}} /-->"))
                .isEqualTo(
                        "<div style=\"box-shadow:var(--wp--preset--shadow--deep)\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"style\":{\"shadow\":\"6px 6px 9px rgba(0, 0, 0, 0.2)\"}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
        assertThat(
                        render(
                                "<!-- wp:qw/dyn {\"style\":{\"shadow\":\"\"}} /--><!-- wp:qw/dyn {\"style\":{\"shadow\":[\"a\"]}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div><div class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn-plain {\"style\":{\"shadow\":\"1px 1px red\"}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn-plain\"></div>");
        // recorded with WordPress: "0" and 0 give nothing, a smuggled declaration passes, a tag is cut, a non-object
        // style is dropped by validation
        assertThat(
                        render(
                                "<!-- wp:qw/dyn {\"style\":{\"shadow\":\"0\"}} /--><!-- wp:qw/dyn {\"style\":{\"shadow\":0}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div><div class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"style\":{\"shadow\":\"red;color:blue\"}} /-->"))
                .isEqualTo("<div style=\"box-shadow:red;color:blue\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"style\":{\"shadow\":\"a</style>\"}} /-->"))
                .isEqualTo("<div style=\"box-shadow:a\" class=\"wp-block-qw-dyn\"></div>");
        assertThat(render("<!-- wp:qw/dyn {\"style\":\"notobject\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-dyn\"></div>");
    }

    @Test
    void staticBlocksAreUntouched() {
        // BT-G31: core/paragraph keeps its saved markup (plus its own paragraph class filter)
        assertThat(
                        render(
                                "<!-- wp:paragraph {\"align\":\"wide\",\"className\":\"lead\",\"anchor\":\"p1\"} --><p>Hello</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">Hello</p>");
        // BT-G32: a shadow attribute on a static group is not re-applied (the layout classes are Task 5's)
        assertThat(
                        render(
                                "<!-- wp:group {\"style\":{\"shadow\":\"var:preset|shadow|natural\"}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->"))
                .startsWith("<div class=\"wp-block-group")
                .doesNotContain("box-shadow");
        // BT-G45: core/button skips the shadow serialization; the saved markup is used as is
        assertThat(
                        render(
                                "<!-- wp:button {\"style\":{\"shadow\":\"var:preset|shadow|natural\"}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Go</a></div><!-- /wp:button -->"))
                .isEqualTo(
                        "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Go</a></div>");
        assertThat(CoreBlockFixtures.types().stream().map(BlockType::name)).contains("core/button", "core/group");
    }

    @Test
    void registeredAttributes() {
        // BT-G46: shadow adds no attribute (it only re-declares a style or shadow attribute the type declares, see
        // shadowRedeclaresDeclaredStyleAndShadow); the other supports add their attributes in WordPress's order
        ObjectNode dyn = BlockSupports.attributes(SupportTestBlocks.type("qw/dyn"));
        List<String> keys = new ArrayList<>();
        dyn.fieldNames().forEachRemaining(keys::add);
        assertThat(keys)
                .containsExactly(
                        "lock",
                        "metadata",
                        "align",
                        "className",
                        "style",
                        "backgroundColor",
                        "textColor",
                        "ariaLabel",
                        "anchor");
        assertThat(dyn.get("style").toString()).isEqualTo("{\"type\":\"object\"}");
        assertThat(dyn.get("shadow")).isNull();
        assertThat(dyn.get("align").toString())
                .isEqualTo("{\"type\":\"string\",\"enum\":[\"left\",\"center\",\"right\",\"wide\",\"full\",\"\"]}");
        // BT-G157: autoRegister marks the scalar, unsourced, non-local attributes
        ObjectNode auto = BlockSupports.attributes(SupportTestBlocks.type("qw/auto"));
        Map<String, Boolean> flags = Map.ofEntries(
                Map.entry("title", true),
                Map.entry("count", true),
                Map.entry("ratio", true),
                Map.entry("on", true),
                Map.entry("items", false),
                Map.entry("obj", false),
                Map.entry("html", false),
                Map.entry("priv", false),
                Map.entry("multi", false),
                Map.entry("lock", false),
                Map.entry("metadata", false),
                Map.entry("className", false),
                Map.entry("style", false));
        flags.forEach((name, marked) -> {
            JsonNode definition = auto.get(name);
            assertThat(definition).as(name).isNotNull();
            assertThat(definition.path("autoGenerateControl").asBoolean(false))
                    .as(name)
                    .isEqualTo(marked);
        });
        // BT-G158: without autoRegister nothing is marked
        ObjectNode noauto = BlockSupports.attributes(SupportTestBlocks.type("qw/noauto"));
        assertThat(noauto.toString())
                .isEqualTo(
                        "{\"title\":{\"type\":\"string\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"}}");
        // BT-G159: wp_mark_auto_generate_control_attributes leaves non-array attributes alone; a Java type always has
        // an
        // attributes object, so the equivalent is a type with autoRegister and no declared attributes: nothing is
        // marked
        BlockType odd = BlockType.builder("qw/odd")
                .supports(SupportTestBlocks.object("{\"autoRegister\":true}"))
                .build();
        assertThat(BlockSupports.attributes(odd).toString())
                .isEqualTo(
                        "{\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"}}");
    }

    /**
     * Shadow's attribute registration replaces a declared {@code style} by {@code {type: object}} and a declared
     * {@code shadow} by {@code {type: string}}, in place, dropping a declared type, default or autoRegister mark; a
     * shadow support that is false or not a list or object leaves them. WordPress 7.1.3's registered attributes and
     * output, recorded with php after registering each type and re-running the supports' attribute registration.
     */
    @Test
    void shadowRedeclaresDeclaredStyleAndShadow() {
        assertThat(attributesOf(
                        "{\"shadow\":true}",
                        "{\"style\":{\"type\":\"object\",\"default\":{\"shadow\":\"var:preset|shadow|natural\"}}}"))
                .isEqualTo(
                        "{\"style\":{\"type\":\"object\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"}}");
        assertThat(attributesOf(
                        "{\"shadow\":true}",
                        "{\"shadow\":{\"type\":\"number\",\"default\":3},\"title\":{\"type\":\"string\"}}"))
                .isEqualTo(
                        "{\"shadow\":{\"type\":\"string\"},\"title\":{\"type\":\"string\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"}}");
        assertThat(attributesOf(
                        "{\"shadow\":{\"__experimentalSkipSerialization\":true}}",
                        "{\"style\":{\"type\":\"string\",\"default\":\"x\"}}"))
                .isEqualTo(
                        "{\"style\":{\"type\":\"object\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"}}");
        for (String off : List.of("false", "1")) {
            assertThat(attributesOf("{\"shadow\":" + off + "}", "{\"style\":{\"type\":\"string\",\"default\":\"x\"}}"))
                    .as("shadow %s", off)
                    .isEqualTo(
                            "{\"style\":{\"type\":\"string\",\"default\":\"x\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"}}");
        }
        assertThat(attributesOf(
                        "{\"shadow\":true,\"color\":{\"text\":true}}",
                        "{\"style\":{\"type\":\"string\",\"default\":\"x\"},\"z\":{\"type\":\"string\"}}"))
                .isEqualTo(
                        "{\"style\":{\"type\":\"object\"},\"z\":{\"type\":\"string\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"backgroundColor\":{\"type\":\"string\"},\"textColor\":{\"type\":\"string\"}}");
        assertThat(attributesOf(
                        "{\"shadow\":true,\"autoRegister\":true}",
                        "{\"style\":{\"type\":\"string\"},\"shadow\":{\"type\":\"string\",\"default\":\"a\"}}"))
                .isEqualTo(
                        "{\"style\":{\"type\":\"object\"},\"shadow\":{\"type\":\"string\"},\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"}}");
        // the wrapper: a declared default shadow is gone, and a style declared as a string accepts the shadow object
        assertThat(renderOwn(
                        "{\"shadow\":true}",
                        "{\"style\":{\"type\":\"object\",\"default\":{\"shadow\":\"var:preset|shadow|natural\"}}}",
                        "{}"))
                .isEqualTo("<div class=\"wp-block-qw-own\"></div>");
        assertThat(renderOwn(
                        "{\"shadow\":true}",
                        "{\"style\":{\"type\":\"string\"}}",
                        "{\"style\":{\"shadow\":\"1px 1px red\"}}"))
                .isEqualTo("<div style=\"box-shadow:1px 1px red\" class=\"wp-block-qw-own\"></div>");
    }

    /**
     * A support key set to {@code null} is not set: {@code customClassName: null} keeps the {@code className} schema
     * (so a number there is dropped), {@code customCSS: null} keeps {@code style}, {@code color.text: null} keeps
     * {@code textColor} and {@code color.background: null} keeps {@code backgroundColor}. WordPress 7.1.3, recorded
     * with php as above.
     */
    @Test
    void nullSupportIsUnset() {
        assertThat(attributesOf("{\"customClassName\":null}", "{}"))
                .isEqualTo(
                        "{\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"}}");
        assertThat(attributesOf("{\"customCSS\":null}", "{}"))
                .isEqualTo(
                        "{\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"}}");
        assertThat(attributesOf("{\"color\":{\"text\":null}}", "{}"))
                .isEqualTo(
                        "{\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"},\"backgroundColor\":{\"type\":\"string\"},\"textColor\":{\"type\":\"string\"}}");
        assertThat(attributesOf("{\"color\":{\"background\":null,\"text\":false}}", "{}"))
                .isEqualTo(
                        "{\"lock\":{\"type\":\"object\"},\"metadata\":{\"type\":\"object\"},\"className\":{\"type\":\"string\"},\"style\":{\"type\":\"object\"},\"backgroundColor\":{\"type\":\"string\"}}");
        assertThat(renderOwn("{\"customClassName\":null}", "{}", "{\"className\":3}"))
                .isEqualTo("<div class=\"wp-block-qw-own\"></div>");
    }

    private static String attributesOf(String supports, String attributes) {
        return BlockSupports.attributes(own(supports, attributes)).toString();
    }

    private static BlockType own(String supports, String attributes) {
        return BlockType.builder("qw/own")
                .apiVersion(3)
                .supports(SupportTestBlocks.object(supports))
                .attributes(SupportTestBlocks.object(attributes))
                .build();
    }

    /** A dynamic {@code qw/own} type rendered through the module's wrapper beans, as reader D's probes are. */
    private static String renderOwn(String supports, String attributes, String blockAttributes) {
        BlockType type = own(supports, attributes);
        DefaultBlockWrapper wrapper = SupportsHarness.wrapperOver(List.of(type), SupportsHarness.coreWrapperSupports());
        BlockRenderer renderer = new BlockRenderer() {
            @Override
            public String blockName() {
                return "qw/own";
            }

            @Override
            public String render(BlockRenderContext context) {
                return "<div " + wrapper.attributes() + ">" + context.content() + "</div>";
            }
        };
        String json = "{}".equals(blockAttributes) ? "" : " " + blockAttributes;
        return ScopeAccess.run(() -> SupportsHarness.pipelineWith(type, renderer)
                .doBlocks("<!-- wp:qw/own" + json + " /-->", SupportsHarness.NO_POST));
    }
}
