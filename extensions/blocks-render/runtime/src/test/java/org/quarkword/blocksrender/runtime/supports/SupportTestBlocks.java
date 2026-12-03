package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;

/**
 * The Java side of the probe block types of {@code src/test/php/supports-blocks.php} (the test plugins of the two
 * block-supports recordings): each type with the supports, attributes and selectors the php registers, and for the dynamic ones a
 * renderer that writes {@code <div } + the wrapper attributes + {@code >} + content + {@code </div>}, as their
 * render callbacks did with {@code get_block_wrapper_attributes} (bt.jsonl's with the case's extras, bs-*.jsonl's without). The wrapper attributes come from {@link #wrapper}:
 * until the wrapper path lands, the hook answers {@code ""}, so the output is {@code <div ></div>}.
 */
public final class SupportTestBlocks {

    /** {@code get_block_wrapper_attributes(extra)} for the block being rendered. */
    public interface Wrapper {
        String attributes(BlockRenderContext context, ObjectNode extra);
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The wrapper path; the block-supports wrapper bean replaces it. */
    public static volatile Wrapper wrapper = (context, extra) -> "";

    /** The bt.jsonl recording's {@code $GLOBALS['qw_extra']}: the extra wrapper attributes of the case being replayed. */
    public static volatile ObjectNode extra = JSON.createObjectNode();

    /** The bs-*.jsonl recording's fixed extras of {@code qw/extra}. */
    static final ObjectNode READER_C_EXTRA = object(
            "{\"class\":\"extra  qw-x\",\"style\":\" color: blue; \",\"id\":\"given\",\"data-x\":5,\"data-b\":true}");

    private static final String ALL = "{\"color\":{\"gradients\":true,\"link\":true},"
            + "\"spacing\":{\"padding\":true,\"margin\":true,\"blockGap\":true},"
            + "\"typography\":{\"fontSize\":true,\"lineHeight\":true,\"textAlign\":true,\"textColumns\":true,\"textIndent\":true,"
            + "\"__experimentalFontFamily\":true,\"__experimentalFontStyle\":true,\"__experimentalFontWeight\":true,"
            + "\"__experimentalLetterSpacing\":true,\"__experimentalTextDecoration\":true,\"__experimentalTextTransform\":true,"
            + "\"__experimentalWritingMode\":true},"
            + "\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true},"
            + "\"dimensions\":{\"minHeight\":true,\"minWidth\":true,\"height\":true,\"width\":true,\"aspectRatio\":true},"
            + "\"position\":{\"sticky\":true}}";

    private SupportTestBlocks() {}

    static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private record Probe(BlockType type, boolean dynamic, ObjectNode fixedExtra) {}

    private static final Map<String, Probe> PROBES = probes();

    private static Map<String, Probe> probes() {
        Map<String, Probe> out = new LinkedHashMap<>();
        // the bs-*.jsonl probes (api_version 3, every one dynamic)
        readerC(out, "qw/all", ALL, null);
        readerC(out, "qw/extra", ALL, READER_C_EXTRA);
        readerC(out, "qw/color-true", "{\"color\":true}", null);
        readerC(out, "qw/color-textonly", "{\"color\":{\"background\":false}}", null);
        readerC(
                out,
                "qw/skip-color-all",
                "{\"color\":{\"gradients\":true,\"__experimentalSkipSerialization\":true}}",
                null);
        readerC(
                out,
                "qw/skip-color-text",
                "{\"color\":{\"gradients\":true,\"__experimentalSkipSerialization\":[\"text\"]}}",
                null);
        readerC(out, "qw/skip-color-plain", "{\"color\":{\"gradients\":true,\"skipSerialization\":true}}", null);
        readerC(
                out,
                "qw/skip-spacing",
                "{\"spacing\":{\"padding\":true,\"margin\":true,\"__experimentalSkipSerialization\":[\"padding\"]}}",
                null);
        readerC(
                out,
                "qw/skip-spacing-all",
                "{\"spacing\":{\"padding\":true,\"margin\":true,\"__experimentalSkipSerialization\":true}}",
                null);
        readerC(
                out,
                "qw/skip-typo",
                "{\"typography\":{\"fontSize\":true,\"lineHeight\":true,\"textAlign\":true,\"__experimentalSkipSerialization\":[\"fontSize\",\"textAlign\"]}}",
                null);
        readerC(
                out,
                "qw/skip-typo-all",
                "{\"typography\":{\"fontSize\":true,\"lineHeight\":true,\"__experimentalSkipSerialization\":true}}",
                null);
        readerC(
                out,
                "qw/skip-border",
                "{\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"width\":true,\"style\":true,\"__experimentalSkipSerialization\":[\"radius\",\"color\"]}}",
                null);
        readerC(
                out,
                "qw/skip-border-all",
                "{\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"width\":true,\"style\":true,\"__experimentalSkipSerialization\":true}}",
                null);
        readerC(
                out,
                "qw/skip-border-key",
                "{\"__experimentalBorder\":{\"color\":true,\"radius\":true},\"border\":{\"__experimentalSkipSerialization\":true}}",
                null);
        readerC(out, "qw/border-true", "{\"__experimentalBorder\":true}", null);
        readerC(out, "qw/border-plain", "{\"border\":{\"color\":true,\"radius\":true}}", null);
        readerC(
                out,
                "qw/skip-dims",
                "{\"dimensions\":{\"minHeight\":true,\"width\":true,\"aspectRatio\":true,\"__experimentalSkipSerialization\":[\"minHeight\",\"aspectRatio\"]}}",
                null);
        readerC(out, "qw/layout", "{\"layout\":true,\"spacing\":{\"blockGap\":true}}", null);
        readerC(
                out,
                "qw/layout-skipgap",
                "{\"layout\":true,\"spacing\":{\"blockGap\":true,\"__experimentalSkipSerialization\":[\"blockGap\"]}}",
                null);
        readerC(
                out,
                "qw/layout-skipgap-plain",
                "{\"layout\":true,\"spacing\":{\"blockGap\":true,\"skipSerialization\":[\"blockGap\"]}}",
                null);
        readerC(out, "qw/layout-exp", "{\"__experimentalLayout\":{\"default\":{\"type\":\"flex\"}}}", null);
        readerC(
                out,
                "qw/layout-default-gap",
                "{\"layout\":{\"default\":{\"type\":\"grid\"}},\"spacing\":{\"blockGap\":{\"__experimentalDefault\":\"3rem\"}}}",
                null);
        readerC(out, "acme/box", "{\"layout\":true}", null);
        readerC(out, "qw/nothing", "{}", null);
        readerC(out, "qw/margin-tb", "{\"spacing\":{\"margin\":[\"top\",\"bottom\"],\"padding\":false}}", null);
        // the bt.jsonl probes (api_version 3; the static ones have no render callback)
        readerD(
                out,
                "qw/dyn",
                "{\"align\":true,\"anchor\":true,\"ariaLabel\":true,\"shadow\":true,\"color\":{\"text\":true,\"background\":true},\"spacing\":{\"padding\":true}}",
                true,
                null,
                null);
        readerD(out, "qw/dyn-plain", "{}", true, null, null);
        readerD(out, "qw/dyn-noclass", "{\"className\":false,\"customClassName\":false}", true, null, null);
        readerD(
                out,
                "qw/dyn-skip",
                "{\"shadow\":{\"__experimentalSkipSerialization\":true},\"ariaLabel\":{\"__experimentalSkipSerialization\":true}}",
                true,
                null,
                null);
        readerD(out, "qw/dyn-alignw", "{\"align\":[\"wide\"]}", true, null, null);
        readerD(out, "qw/dyn-ownalign", "{\"align\":true}", true, "{\"align\":{\"type\":\"string\"}}", null);
        readerD(out, "qw/bg", "{\"background\":{\"backgroundImage\":true,\"gradient\":true}}", false, null, null);
        readerD(out, "qw/bg-img", "{\"background\":{\"backgroundImage\":true}}", false, null, null);
        readerD(
                out,
                "qw/bg-skipgrad",
                "{\"background\":{\"backgroundImage\":true,\"gradient\":true,\"__experimentalSkipSerialization\":[\"gradient\"]}}",
                false,
                null,
                null);
        readerD(
                out,
                "qw/bg-skipall",
                "{\"background\":{\"backgroundImage\":true,\"gradient\":true,\"__experimentalSkipSerialization\":true}}",
                false,
                null,
                null);
        readerD(out, "qw/nocss", "{\"customCSS\":false}", false, null, null);
        readerD(out, "qw/novis", "{\"visibility\":false}", false, null, null);
        readerD(out, "qw/settings", "{\"__experimentalSettings\":true}", false, null, null);
        readerD(
                out,
                "qw/elskip",
                "{\"color\":{\"link\":true,\"heading\":true,\"__experimentalSkipSerialization\":[\"link\"]}}",
                false,
                null,
                null);
        readerD(
                out,
                "qw/duo",
                "{\"filter\":{\"duotone\":true}}",
                true,
                null,
                "{\"filter\":{\"duotone\":\".wp-block-qw-duo img, .wp-block-qw-duo .placeholder\"}}");
        // the duotone probes of supports-driver.php (registered there on "duotoneProbes")
        readerD(out, "qw/duo-bare", "{\"filter\":{\"duotone\":true}}", true, null, null);
        readerD(
                out,
                "qw/duo-legacy",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":\"img, .x , figure\"}}",
                true,
                null,
                null);
        readerD(
                out,
                "qw/duo-legtrue",
                "{\"filter\":{\"duotone\":true},\"color\":{\"__experimentalDuotone\":true}}",
                true,
                null,
                "{\"root\":\".duo-root, .r2\"}");
        readerD(out, "qw/duo-legonly", "{\"color\":{\"__experimentalDuotone\":\"img\"}}", true, null, null);
        readerD(
                out,
                "qw/duo-exp",
                "{\"filter\":{\"duotone\":true},\"__experimentalSelector\":\"figure.duo-exp,img\"}",
                true,
                null,
                null);
        readerD(
                out,
                "qw/duo-root",
                "{\"filter\":{\"duotone\":true}}",
                true,
                null,
                "{\"root\":\" .a ,b, ,\",\"filter\":{\"duotone\":\"\"}}");
        readerD(out, "qw/duo-feature", "{\"filter\":{\"duotone\":[]}}", true, null, "{\"filter\":\".feat > img\"}");
        readerD(out, "qw/duo-off", "{\"filter\":{\"duotone\":false}}", true, null, "{\"filter\":{\"duotone\":\".x\"}}");
        readerD(out, "qw/duo-static", "{\"filter\":{\"duotone\":true}}", false, null, null);
        readerD(
                out,
                "qw/duo-commas",
                "{\"filter\":{\"duotone\":true}}",
                true,
                null,
                "{\"filter\":{\"duotone\":\"" + ",".repeat(100_000) + "\"}}");
        // qw/auto and qw/noauto keep WordPress's default api_version (1)
        out.put(
                "qw/auto",
                new Probe(
                        BlockType.builder("qw/auto")
                                .supports(object("{\"autoRegister\":true}"))
                                .attributes(object(
                                        "{\"title\":{\"type\":\"string\"},\"count\":{\"type\":\"integer\"},\"ratio\":{\"type\":\"number\"},"
                                                + "\"on\":{\"type\":\"boolean\"},\"items\":{\"type\":\"array\"},\"obj\":{\"type\":\"object\"},"
                                                + "\"html\":{\"type\":\"string\",\"source\":\"html\",\"selector\":\"p\"},\"priv\":{\"type\":\"string\",\"role\":\"local\"},"
                                                + "\"multi\":{\"type\":[\"string\",\"number\"]}}"))
                                .build(),
                        true,
                        null));
        out.put(
                "qw/noauto",
                new Probe(
                        BlockType.builder("qw/noauto")
                                .attributes(object("{\"title\":{\"type\":\"string\"}}"))
                                .build(),
                        false,
                        null));
        return out;
    }

    /** The bs-*.jsonl callbacks pass no extras ({@code get_block_wrapper_attributes()}), except {@code qw/extra}'s fixed ones. */
    private static void readerC(Map<String, Probe> out, String name, String supports, ObjectNode fixedExtra) {
        out.put(
                name,
                new Probe(
                        BlockType.builder(name)
                                .apiVersion(3)
                                .supports(object(supports))
                                .build(),
                        true,
                        fixedExtra != null ? fixedExtra : JSON.createObjectNode()));
    }

    private static void readerD(
            Map<String, Probe> out,
            String name,
            String supports,
            boolean dynamic,
            String attributes,
            String selectors) {
        BlockType.Builder builder = BlockType.builder(name).apiVersion(3).supports(object(supports));
        if (attributes != null) {
            builder.attributes(object(attributes));
        }
        if (selectors != null) {
            builder.selectors(object(selectors));
        }
        out.put(name, new Probe(builder.build(), dynamic, null));
    }

    /** The probe types, in the php registration order. */
    public static List<BlockType> types() {
        List<BlockType> types = new ArrayList<>(PROBES.size());
        for (Probe probe : PROBES.values()) {
            types.add(probe.type());
        }
        return List.copyOf(types);
    }

    /** The type named {@code name}. */
    public static BlockType type(String name) {
        Probe probe = PROBES.get(name);
        if (probe == null) {
            throw new IllegalArgumentException("no probe block type " + name);
        }
        return probe.type();
    }

    /** The renderers of the dynamic probe types, by block name. */
    public static Map<String, BlockRenderer> renderers() {
        Map<String, BlockRenderer> out = new LinkedHashMap<>();
        for (Probe probe : PROBES.values()) {
            if (probe.dynamic()) {
                out.put(probe.type().name(), new WrapperRenderer(probe.type().name(), probe.fixedExtra()));
            }
        }
        return out;
    }

    /** {@code '<div ' . get_block_wrapper_attributes($extra) . '>' . $content . '</div>'}. */
    private record WrapperRenderer(String blockName, ObjectNode fixedExtra) implements BlockRenderer {
        @Override
        public String render(BlockRenderContext context) {
            ObjectNode extras =
                    fixedExtra != null ? fixedExtra : Objects.requireNonNullElseGet(extra, JSON::createObjectNode);
            return "<div " + wrapper.attributes(context, extras.deepCopy()) + ">" + context.content() + "</div>";
        }
    }

    /**
     * The bt.jsonl recording's {@code (array) $in['extra']}: the extra wrapper attributes of a case as Java values, the way a
     * {@code BlockWrapper} caller passes them: text, {@code Long} (a {@code BigInteger} beyond 64 bits), {@code Double},
     * {@code Boolean}, {@code null}, and the container nodes themselves for lists and objects.
     */
    public static Map<String, Object> extras(ObjectNode extra) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : extra.properties()) {
            JsonNode value = entry.getValue();
            Object converted;
            if (value.isTextual()) {
                converted = value.textValue();
            } else if (value.isIntegralNumber()) {
                converted = value.canConvertToLong() ? (Object) value.longValue() : value.bigIntegerValue();
            } else if (value.isNumber()) {
                converted = value.doubleValue();
            } else if (value.isBoolean()) {
                converted = value.booleanValue();
            } else if (value.isNull()) {
                converted = null;
            } else {
                converted = value;
            }
            out.put(entry.getKey(), converted);
        }
        return out;
    }

    /** The probe types' names. */
    public static List<String> names() {
        return List.copyOf(PROBES.keySet());
    }

    static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
