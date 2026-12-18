package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.ParseOptions;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The Java side of the harness block types of {@code src/test/php/test-blocks.php} (the render-pipeline recording's
 * {@code lib.php}), with {@code core/paragraph} and {@code core/group} mirroring the core block.json registration
 * (attributes, supports and style handles as WordPress 7.1.3 registers them), the recording's test filters by the names
 * the php driver knows, and a PHP-flavoured JSON writer for the outputs the harness renderers print.
 */
final class TestBlocks {

    static final ObjectMapper JSON = new ObjectMapper();

    private TestBlocks() {}

    static <T extends JsonNode> T json(String text, Class<T> type) {
        try {
            return type.cast(JSON.readTree(text));
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    static ObjectNode object(String text) {
        return json(text, ObjectNode.class);
    }

    // --- block types -------------------------------------------------------------------------------------------

    static BlockType paragraph() {
        return BlockType.builder("core/paragraph")
                .apiVersion(3)
                .title("Paragraph")
                .attributes(
                        object(
                                "{\"content\":{\"type\":\"rich-text\",\"source\":\"rich-text\",\"selector\":\"p\","
                                        + "\"role\":\"content\"},\"dropCap\":{\"type\":\"boolean\",\"default\":false},"
                                        + "\"placeholder\":{\"type\":\"string\"},\"direction\":{\"type\":\"string\",\"enum\":[\"ltr\",\"rtl\"]}}"))
                .supports(
                        object(
                                "{\"align\":[\"wide\",\"full\"],\"splitting\":true,\"anchor\":true,\"className\":false,"
                                        + "\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true},"
                                        + "\"color\":{\"gradients\":true,\"link\":true,\"__experimentalDefaultControls\":{\"background\":true,\"text\":true}},"
                                        + "\"spacing\":{\"margin\":true,\"padding\":true,\"__experimentalDefaultControls\":{\"margin\":false,\"padding\":false}},"
                                        + "\"typography\":{\"fontSize\":true,\"lineHeight\":true,\"textAlign\":true,\"textColumns\":true,\"textIndent\":true,"
                                        + "\"__experimentalFontFamily\":true,\"__experimentalTextDecoration\":true,\"__experimentalFontStyle\":true,"
                                        + "\"__experimentalFontWeight\":true,\"__experimentalLetterSpacing\":true,\"__experimentalTextTransform\":true,"
                                        + "\"__experimentalWritingMode\":true,\"fitText\":true,\"__experimentalDefaultControls\":{\"fontSize\":true}},"
                                        + "\"__experimentalSelector\":\"p\",\"__unstablePasteTextInline\":true,\"interactivity\":{\"clientNavigation\":true}}"))
                // the selectors of the core block.json (the states support scopes by them)
                .selectors(
                        object(
                                "{\"root\":\"p\",\"typography\":{\"textIndent\":\".wp-block-paragraph + .wp-block-paragraph\"}}"))
                .styleHandles(List.of("wp-block-paragraph"))
                .build();
    }

    static BlockType group() {
        return BlockType.builder("core/group")
                .apiVersion(3)
                .title("Group")
                .attributes(
                        object(
                                "{\"tagName\":{\"type\":\"string\",\"default\":\"div\"},"
                                        + "\"templateLock\":{\"type\":[\"string\",\"boolean\"],\"enum\":[\"all\",\"insert\",\"contentOnly\",false]}}"))
                .supports(object(
                        "{\"__experimentalOnEnter\":true,\"__experimentalOnMerge\":true,\"__experimentalSettings\":true,"
                                + "\"align\":[\"wide\",\"full\"],\"anchor\":true,\"ariaLabel\":true,\"html\":false,"
                                + "\"background\":{\"backgroundImage\":true,\"backgroundSize\":true,\"gradient\":true,"
                                + "\"__experimentalDefaultControls\":{\"backgroundImage\":true,\"gradient\":true}},"
                                + "\"color\":{\"gradients\":true,\"heading\":true,\"button\":true,\"link\":true,"
                                + "\"__experimentalDefaultControls\":{\"background\":true,\"text\":true}},\"shadow\":true,"
                                + "\"spacing\":{\"margin\":[\"top\",\"bottom\"],\"padding\":true,\"blockGap\":true,"
                                + "\"__experimentalDefaultControls\":{\"padding\":true,\"blockGap\":true}},"
                                + "\"dimensions\":{\"minHeight\":true,\"minWidth\":true},"
                                + "\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true,"
                                + "\"__experimentalDefaultControls\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true}},"
                                + "\"position\":{\"sticky\":true},\"typography\":{\"fontSize\":true,\"lineHeight\":true,"
                                + "\"__experimentalFontFamily\":true,\"__experimentalFontWeight\":true,\"__experimentalFontStyle\":true,"
                                + "\"__experimentalTextTransform\":true,\"__experimentalTextDecoration\":true,\"__experimentalLetterSpacing\":true,"
                                + "\"__experimentalDefaultControls\":{\"fontSize\":true}},\"layout\":{\"allowSizingOnChildren\":true},"
                                + "\"interactivity\":{\"clientNavigation\":true},\"allowedBlocks\":true}"))
                .styleHandles(List.of("wp-block-group"))
                .build();
    }

    static BlockType dyn() {
        return BlockType.builder("test/dyn")
                .attributes(object("{\"label\":{\"type\":\"string\",\"default\":\"L\"}}"))
                .build();
    }

    static BlockType provider() {
        return BlockType.builder("test/provider")
                .attributes(object("{\"x\":{\"type\":\"string\",\"default\":\"dx\"},\"n\":{\"type\":\"integer\"}}"))
                .providesContext(object("{\"test/x\":\"x\",\"test/n\":\"n\"}"))
                .build();
    }

    static BlockType consumer() {
        return BlockType.builder("test/consumer")
                .usesContext(List.of("test/x", "test/n", "postId", "postType"))
                .build();
    }

    static BlockType skip() {
        return BlockType.builder("test/skip").build();
    }

    static BlockType statik() {
        return BlockType.builder("test/static")
                .attributes(object("{\"a\":{\"type\":\"string\",\"default\":\"A\"}}"))
                .build();
    }

    /** The recording's {@code test/attrs} schema (g-attrs.php). */
    static BlockType attrs() {
        return BlockType.builder("test/attrs")
                .attributes(object("{"
                        + "\"s\":{\"type\":\"string\",\"default\":\"S\"},"
                        + "\"s_nodef\":{\"type\":\"string\"},"
                        + "\"b\":{\"type\":\"boolean\",\"default\":false},"
                        + "\"i\":{\"type\":\"integer\",\"default\":3},"
                        + "\"n\":{\"type\":\"number\",\"default\":1.5},"
                        + "\"e\":{\"type\":\"string\",\"enum\":[\"a\",\"b\"],\"default\":\"a\"},"
                        + "\"e_nodef\":{\"enum\":[\"x\",1,true]},"
                        + "\"o\":{\"type\":\"object\",\"default\":{\"k\":\"v\"}},"
                        + "\"arr\":{\"type\":\"array\",\"default\":[]},"
                        + "\"nul\":{\"type\":\"null\"},"
                        + "\"multi\":{\"type\":[\"string\",\"null\"]},"
                        + "\"nulldef\":{\"type\":\"string\",\"default\":null},"
                        + "\"rt\":{\"type\":\"rich-text\",\"source\":\"rich-text\",\"selector\":\"p\"},"
                        + "\"src\":{\"type\":\"string\",\"source\":\"attribute\",\"selector\":\"a\",\"attribute\":\"href\",\"default\":\"D\"},"
                        + "\"notype\":{\"default\":\"NT\"},"
                        + "\"objstrict\":{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"additionalProperties\":false},"
                        + "\"strlen\":{\"type\":\"string\",\"minLength\":2,\"default\":\"xx\"}"
                        + "}"))
                .build();
    }

    static BlockType provider2() {
        return BlockType.builder("test/provider2")
                .attributes(object("{\"x\":{\"type\":\"string\",\"default\":\"dx\"}}"))
                .providesContext(object("{\"test/x\":\"x\"}"))
                .build();
    }

    static BlockType enq() {
        return BlockType.builder("test/enq")
                .attributes(object("{\"out\":{\"type\":\"string\"}}"))
                .styleHandles(List.of("qw-a"))
                .build();
    }

    static List<BlockType> all() {
        return List.of(
                paragraph(),
                group(),
                dyn(),
                provider(),
                consumer(),
                skip(),
                statik(),
                attrs(),
                provider2(),
                enq(),
                BlockType.builder("test/int").build(),
                BlockType.builder("test/null").build(),
                BlockType.builder("test/false").build(),
                BlockType.builder("test/postswap").build());
    }

    // --- renderers ---------------------------------------------------------------------------------------------

    /** A renderer by name and body; {@code skip} is WordPress's {@code skip_inner_blocks}. */
    record Renderer(String blockName, boolean skipInnerBlocks, Body body) implements BlockRenderer {
        interface Body {
            String render(BlockRenderContext context);
        }

        @Override
        public String render(BlockRenderContext context) {
            return body.render(context);
        }
    }

    static Map<String, BlockRenderer> renderers() {
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>();
        add(
                renderers,
                "test/dyn",
                false,
                c -> "<div class=\"dyn\" data-attrs=\"" + Kses.escAttr(j(c.attributes())) + "\">" + c.content()
                        + "</div>");
        add(
                renderers,
                "test/provider",
                false,
                c -> "<section ctx=\"" + Kses.escAttr(j(c.blockContext())) + "\">" + c.content() + "</section>");
        add(
                renderers,
                "test/consumer",
                false,
                c -> "<i ctx=\"" + Kses.escAttr(j(c.blockContext())) + "\">" + c.content() + "</i>");
        add(
                renderers,
                "test/skip",
                true,
                c -> "<s>content=" + j(JSON.getNodeFactory().textNode(c.content())) + " inner="
                        + c.block().map(b -> b.innerBlocks().size()).orElse(0) + "</s>");
        add(renderers, "test/attrs", false, c -> j(c.attributes()));
        add(
                renderers,
                "test/provider2",
                false,
                c -> "<p2 x=\"" + c.attributes().path("x").asText() + "\">" + c.content() + "</p2>");
        add(renderers, "test/enq", false, c -> {
            JsonNode out = c.attributes().get("out");
            return out == null || out.isNull() ? "" : out.asText();
        });
        add(renderers, "test/int", false, c -> "42");
        add(renderers, "test/null", false, c -> null);
        add(renderers, "test/false", false, c -> "");
        add(renderers, "test/postswap", false, c -> {
            RenderScope scope = ScopeAccess.current();
            String was = scope.blockToRender().map(Block::name).orElse("none");
            // the callback sets the global post to null; the pipeline restores it afterwards
            scope.withPost(Optional.empty(), () -> null);
            return "<u>btr=" + was + "</u>";
        });
        return renderers;
    }

    private static void add(Map<String, BlockRenderer> into, String name, boolean skip, Renderer.Body body) {
        into.put(name, new Renderer(name, skip, body));
    }

    /** The registry view of these types: attributes as {@code BlockTypeRegistry.attributes} computes them. */
    static BlockTypes types() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : all()) {
            types.put(type.name(), type);
        }
        Map<String, BlockRenderer> renderers = renderers();
        Map<String, ObjectNode> attributes = new LinkedHashMap<>();
        types.forEach((name, type) -> attributes.put(name, BlockSupports.attributes(type)));
        return new BlockTypes(
                name -> Optional.ofNullable(types.get(name)),
                name -> Optional.ofNullable(renderers.get(name)),
                type -> attributes.get(type.name()).deepCopy());
    }

    static BlockType type(String name) {
        return types().find(name).orElseThrow();
    }

    static ObjectNode schema(String name) {
        BlockTypes types = types();
        return types.attributes(types.find(name).orElseThrow());
    }

    // --- pipelines and filters --------------------------------------------------------------------------------

    /** A pipeline with WordPress's core filters only. */
    static Pipeline pipeline() {
        return pipeline(List.of());
    }

    /** A pipeline with WordPress's core filters and the named test filters of the php harness. */
    static Pipeline pipeline(Collection<String> testFilters) {
        return new Pipeline(types(), filters(testFilters, List.of()));
    }

    /** The core filters, the named test filters, and {@code extra} filters (traces) first in every list. */
    static Pipeline.FilterSet filters(Collection<String> testFilters, List<Object> extra) {
        List<BlockPreRender> pre = new ArrayList<>();
        List<BlockDataFilter> data = new ArrayList<>();
        List<BlockContextFilter> context = new ArrayList<>();
        List<BlockOutputFilter> output = new ArrayList<>();
        Map<String, List<BlockOutputFilter>> named = new LinkedHashMap<>();
        for (Object filter : extra) {
            if (filter instanceof BlockPreRender f) {
                pre.add(f);
            }
            if (filter instanceof BlockDataFilter f) {
                data.add(f);
            }
            if (filter instanceof BlockContextFilter f) {
                context.add(f);
            }
            if (filter instanceof BlockOutputFilter f) {
                output.add(f);
            }
        }
        // WordPress's own callbacks, at priority 10
        context.add(new TemplateContextFilter());
        List<BlockOutputFilter> dyn = new ArrayList<>(); // render_block_test/dyn at priority 5
        List<BlockOutputFilter> named10 = new ArrayList<>(); // render_block_test/dyn at priority 10
        for (String name : testFilters) {
            switch (name) {
                case "pre" ->
                    pre.add((previous, parsed, parent, scope) -> "core/paragraph".equals(parsed.name())
                                    && parsed.innerHtml().contains("skip")
                            ? Optional.of("[PRE]")
                            : previous);
                case "pre-empty" ->
                    pre.add((previous, parsed, parent, scope) ->
                            "core/paragraph".equals(parsed.name()) ? Optional.of("") : previous);
                case "data" ->
                    data.add((parsed, source, parent, scope) -> "test/dyn".equals(parsed.name())
                            ? parsed.withAttributes(parsed.attributes().put("label", "FROM-FILTER"))
                            : parsed);
                case "data-inner" ->
                    data.add((parsed, source, parent, scope) -> "core/paragraph".equals(parsed.name())
                            ? parsed.withInnerContent(List.of(), List.of("<p>REPLACED</p>"))
                            : parsed);
                case "data-provider" ->
                    data.add((parsed, source, parent, scope) ->
                            "test/provider".equals(parsed.name()) || "test/provider2".equals(parsed.name())
                                    ? parsed.withAttributes(parsed.attributes().put("x", "via-data"))
                                    : parsed);
                case "context" ->
                    context.add((ctx, parsed, parent, scope) -> {
                        if ("test/consumer".equals(parsed.name()) && parent.isPresent()) {
                            ctx.put("extra", "E");
                            ctx.put("test/x", "filtered");
                        }
                        return ctx;
                    });
                case "context-top" ->
                    context.add((ctx, parsed, parent, scope) -> {
                        if (parent.isEmpty()) {
                            ctx.put("test/x", "top");
                            ctx.put("other", "O");
                        }
                        return ctx;
                    });
                case "output" ->
                    output.add((content, parsed, block, scope) ->
                            "[rb:" + (parsed.name() == null ? "" : parsed.name()) + ":inst]" + content);
                case "output-dyn" -> dyn.add((content, parsed, block, scope) -> content + "[rbn]");
                case "named" ->
                    named10.add((content, parsed, block, scope) -> content + " | pb.attrs="
                            + (parsed.attributesValid() ? j(parsed.attributes()) : "null") + " inst.attributes.label="
                            + block.attributes().path("label").asText());
                default -> throw new IllegalArgumentException("unknown test filter " + name);
            }
        }
        dyn.addAll(named10);
        if (!dyn.isEmpty()) {
            named.put("test/dyn", dyn);
        }
        named.put("core/paragraph", List.of(new ParagraphClassFilter()));
        return new Pipeline.FilterSet(pre, data, context, output, named);
    }

    /** A render context for a site, with or without a current post. */
    record Context(Optional<RenderPost> post) implements RenderContext {
        static final Context NONE = new Context(Optional.empty());

        static Context of(long id, String type) {
            return new Context(Optional.of(TestBlocks.post(id, type)));
        }

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    static RenderPost post(long id, String type) {
        return new RenderPost(PostId.of(id), type, "publish", Optional.empty(), "", "", "", Map.of());
    }

    // --- PHP-flavoured JSON --------------------------------------------------------------------------------------

    /**
     * {@code json_encode($v, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION)} of a
     * value decoded from JSON into PHP arrays: an empty map is {@code []}, floats keep a fraction, control
     * characters and U+2028/U+2029 are {@code \\u} escapes with lower-case hex digits.
     */
    static String j(JsonNode node) {
        StringBuilder out = new StringBuilder();
        write(node, out);
        return out.toString();
    }

    private static void write(JsonNode node, StringBuilder out) {
        if (node == null || node.isNull()) {
            out.append("null");
        } else if (node.isBoolean()) {
            out.append(node.booleanValue());
        } else if (node.isIntegralNumber() && node.canConvertToLong()) {
            out.append(node.longValue());
        } else if (node.isNumber()) {
            // an integer beyond 64 bits is a float in PHP (lib-wp-blocks README D10)
            out.append(phpFloat(node.doubleValue()));
        } else if (node.isTextual()) {
            writeString(node.textValue(), out);
        } else if (node.isArray()) {
            out.append('[');
            boolean first = true;
            for (JsonNode item : node) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                write(item, out);
            }
            out.append(']');
        } else if (node.isObject()) {
            if (node.isEmpty()) {
                out.append("[]");
                return;
            }
            out.append('{');
            boolean first = true;
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                writeString(entry.getKey(), out);
                out.append(':');
                write(entry.getValue(), out);
            }
            out.append('}');
        } else {
            throw new IllegalArgumentException("not a JSON value: " + node.getNodeType());
        }
    }

    static String phpFloat(double d) {
        if (d == 0 && 1 / d < 0) {
            return "-0.0";
        }
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return new BigDecimal(d).toPlainString() + ".0";
        }
        String text = Double.toString(d);
        if (Math.abs(d) < 1e15 && Math.abs(d) >= 1e-4) {
            return new BigDecimal(text).toPlainString();
        }
        int e = text.indexOf('E');
        if (e < 0) {
            return text;
        }
        String exponent = text.substring(e + 1);
        return text.substring(0, e) + "e" + (exponent.startsWith("-") ? exponent : "+" + exponent);
    }

    private static void writeString(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        out.append("\\u").append(String.format("%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    /** An instance's name for traces: {@code null} for free text, {@code none} for no parent. */
    static String nm(Optional<BlockInstance> block) {
        return block.map(b -> b.name().orElse("null")).orElse("none");
    }

    static String nm(Block block) {
        return block.name() == null ? "null" : block.name();
    }
    // --- the hooked types of test-blocks.php, registered per case by the names the driver knows ------------

    /** The hooked test types by the driver's names, in the driver's registration order for the names given. */
    static List<BlockType> hookedTypes(Collection<String> names) {
        List<BlockType> types = new ArrayList<>();
        for (String name : names) {
            types.add(
                    switch (name) {
                        case "hooked" ->
                            hooked("test/hooked", "{\"core/paragraph\":\"after\",\"core/group\":\"last_child\"}", null);
                        case "single" ->
                            hooked("test/single", "{\"core/paragraph\":\"before\"}", "{\"multiple\":false}");
                        case "first" ->
                            hooked(
                                    "test/first",
                                    "{\"core/post-content\":\"first_child\",\"core/block\":\"last_child\","
                                            + "\"core/navigation\":\"first_child\",\"core/group\":\"first_child\"}",
                                    null);
                        case "before" ->
                            hooked("test/before", "{\"core/paragraph\":\"before\",\"core/heading\":\"after\"}", null);
                        case "sep" -> hooked("test/separator-hook", "{\"core/heading\":\"before\"}", null);
                        case "single2" ->
                            hooked(
                                    "test/single2",
                                    "{\"core/post-content\":\"first_child\",\"core/paragraph\":\"before\",\"core/group\":\"last_child\"}",
                                    "{\"multiple\":false}");
                        case "pc" ->
                            hooked("test/pc", "{\"core/post-content\":\"before\",\"core/block\":\"after\"}", null);
                        case "pc2" -> hooked("test/pc2", "{\"core/post-content\":\"after\"}", null);
                        case "m0" -> hooked("test/m0", "{\"core/heading\":\"before\"}", "{\"multiple\":0}");
                        case "mnull" -> hooked("test/mnull", "{\"core/heading\":\"before\"}", "{\"multiple\":null}");
                        case "marr" -> hooked("test/marr", "{\"core/heading\":\"before\"}", "{\"multiple\":[]}");
                        case "mstr" -> hooked("test/mstr", "{\"core/heading\":\"before\"}", "{\"multiple\":\"a\"}");
                        case "coreshort" -> hooked("core/qw-hooked", "{\"test/static\":\"after\"}", null);
                        case "badpos" -> hooked("test/badpos", "{\"test/static\":\"inside\"}", null);
                        case "s3" ->
                            hooked(
                                    "test/s3",
                                    "{\"core/group\":\"after\",\"core/paragraph\":\"before\",\"core/post-content\":\"last_child\"}",
                                    "{\"multiple\":false}");
                        default -> throw new IllegalArgumentException("unknown hooked test type " + name);
                    });
        }
        return types;
    }

    private static BlockType hooked(String name, String blockHooks, String supports) {
        BlockType.Builder builder = BlockType.builder(name).blockHooks(object(blockHooks));
        if (supports != null) {
            builder.supports(object(supports));
        }
        return builder.build();
    }

    /** The block-hooks pass over the harness types plus the named hooked types, registered after them. */
    static BlockHooks blockHooks(Collection<String> hookedNames) {
        List<BlockType> types = new ArrayList<>(all());
        types.addAll(hookedTypes(hookedNames));
        return new BlockHooks(types);
    }

    /** A post with meta, each value a stored JSON value. */
    static RenderPost post(long id, String type, Map<String, List<JsonNode>> meta) {
        return new RenderPost(PostId.of(id), type, "publish", Optional.empty(), "", "", "", meta);
    }

    // --- a provider of a large object attribute and a static consumer of it (HostileRenderTest) -------

    /** {@code test/bigprovider}: its {@code big} object attribute is provided as {@code test/big}. */
    static BlockType bigProvider() {
        return BlockType.builder("test/bigprovider")
                .attributes(object("{\"big\":{\"type\":\"object\"}}"))
                .providesContext(object("{\"test/big\":\"big\"}"))
                .build();
    }

    /** {@code test/bigconsumer}: uses {@code test/big}, has no renderer, so it renders as its (empty) saved HTML. */
    static BlockType bigConsumer() {
        return BlockType.builder("test/bigconsumer")
                .usesContext(List.of("test/big"))
                .build();
    }

    // --- WordPress's core block types with bindings sources ---------------------------------------------------

    /** Every WordPress core block type, as WordPress registers them all; built once. */
    private static final class CoreTypes {
        static final List<BlockType> ALL = CoreBlockFixtures.all().blockTypes();

        private CoreTypes() {}
    }

    /**
     * {@code test/repeat}: its renderer skips its inner blocks and renders the first one ten times through
     * {@code BlockInstance.render()}, each a render started from inside a render, as a loop renders its items.
     */
    static BlockType repeat() {
        return BlockType.builder("test/repeat").build();
    }

    /**
     * The core types with test renderers: {@code core/post-date} (a supported block whose bound {@code datetime} has no
     * HTML source) writes its {@code datetime} attribute and its context, and {@link #repeat()}.
     */
    static BlockTypes coreTypes() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : CoreTypes.ALL) {
            types.put(type.name(), type);
        }
        types.put("test/repeat", repeat());
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>();
        add(
                renderers,
                "core/post-date",
                false,
                c -> "<time ctx='" + c.blockContext() + "'>" + c.attributes().get("datetime") + "</time>");
        add(renderers, "test/repeat", true, c -> {
            BlockInstance inner = c.block().orElseThrow().innerBlocks().get(0);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 10; i++) {
                out.append(inner.render());
            }
            return out.toString();
        });
        Map<String, ObjectNode> attributes = new LinkedHashMap<>();
        types.forEach((name, type) -> attributes.put(name, BlockSupports.attributes(type)));
        return new BlockTypes(
                name -> Optional.ofNullable(types.get(name)),
                name -> Optional.ofNullable(renderers.get(name)),
                type -> attributes.get(type.name()).deepCopy());
    }

    /** A pipeline over {@link #coreTypes()} with {@code sources}, WordPress's paragraph class filter and no other. */
    static Pipeline pipelineWithCoreTypes(List<BlockBindingSource> sources) {
        return pipelineWithCoreTypes(sources, List.of(), RenderBudget.DEFAULTS);
    }

    /**
     * A pipeline over {@link #coreTypes()} with {@code sources}, the {@code extra} filters (first in their lists) and
     * WordPress's paragraph class filter, within {@code budget}.
     */
    static Pipeline pipelineWithCoreTypes(List<BlockBindingSource> sources, List<Object> extra, RenderBudget budget) {
        return new Pipeline(
                coreTypes(), filters(List.of(), extra), ParseOptions.DEFAULTS, budget, BindingSources.of(sources));
    }

    /** {@link #types()} plus {@code extra} types without renderers. */
    static BlockTypes typesWith(List<BlockType> extra) {
        BlockTypes base = types();
        Map<String, BlockType> added = new LinkedHashMap<>();
        Map<String, ObjectNode> attributes = new LinkedHashMap<>();
        for (BlockType type : extra) {
            added.put(type.name(), type);
            attributes.put(type.name(), BlockSupports.attributes(type));
        }
        return new BlockTypes(
                name -> added.containsKey(name) ? Optional.of(added.get(name)) : base.find(name),
                base::renderer,
                type -> attributes.containsKey(type.name())
                        ? attributes.get(type.name()).deepCopy()
                        : base.attributes(type));
    }
}
