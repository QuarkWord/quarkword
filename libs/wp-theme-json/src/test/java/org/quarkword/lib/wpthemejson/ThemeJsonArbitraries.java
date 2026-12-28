package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import org.quarkword.testing.gen.Gen;

/**
 * Generators of the generated parity cases: theme.json documents shaped by the schema over own slugs and the session's
 * block names (every preset kind, spacing scales, references, {@code var:} values, elements, pseudo classes, viewports,
 * variations and custom CSS); the same documents with one to three positions given another JSON type, and texts with
 * {@code 1e999}, lone surrogate escapes and 511 or 512 nested containers; user documents with presets keyed by any
 * origin name and hostile values; style variation file sets; font families and faces; block custom CSS and selector
 * lists.
 *
 * <p>Shapes where WordPress stops with a PHP error are generated (the parity test compares them as such), apart from
 * two kinds of input the README lists as differences:
 * <ul>
 *   <li>key sets PHP's sort compares inconsistently ({@code "01"}, {@code "0x1A"}, {@code "1 "} among free keys): every
 *       free key generated here is letters and dashes only;
 *   <li>values of half a megabyte, where WordPress stops resolving variables: every generated value is short.
 * </ul>
 * Every value is QuarkWord's own; no core or default theme value is used.
 */
final class ThemeJsonArbitraries {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private ThemeJsonArbitraries() {}

    /** Core block names the generated documents style (names only, as the registry knows them). */
    static final List<String> CORE_BLOCKS = List.of(
            "core/group",
            "core/button",
            "core/buttons",
            "core/paragraph",
            "core/heading",
            "core/navigation-link",
            "core/quote",
            "core/pullquote",
            "core/image",
            "core/separator",
            "core/columns",
            "core/cover",
            "core/list",
            "core/search",
            "core/site-title",
            "core/post-title",
            "core/table");

    /** The spacing scale units generated documents use: their {@code sanitize_title} comes from php before a run. */
    static final List<String> UNITS = List.of("px", "rem", "em", "%", "vw", "vh", "Rem Units", "PX");

    static final List<String> SLUGS = List.of("qa", "qb", "qc", "base", "x-large", "qw-accent", "2", "qwSlug");
    static final List<String> ORIGIN_NAMES = List.of("default", "blocks", "theme", "custom", "nope");
    static final List<String> TYPES = List.of("variables", "styles", "presets", "base-layout-styles", "custom-css");

    private static final List<String> COLORS =
            List.of("#0a0b0c", "#fff", "rgb(1, 2, 3)", "red", "var(--qw)", "transparent", "");
    private static final List<String> GRADIENTS = List.of(
            "linear-gradient(135deg, #0a0b0c 0%, #fff 100%)", "radial-gradient(red, blue)", "var(--qw-gradient)");
    private static final List<String> SIZES = List.of(
            "1px",
            "1.5rem",
            "2em",
            "0",
            "12px",
            "clamp(1rem, 2vw, 3rem)",
            "calc(1px + 2%)",
            "var:preset|spacing|qa",
            "100%",
            "min(10px, 5vw)");
    private static final List<String> FONT_SIZES =
            List.of("13px", "1rem", "1.25em", "2.5rem", "40px", "0.875rem", "3vw", "var(--qw-size)", "20");
    private static final List<String> FONT_STACKS =
            List.of("\"Qw Sans\", sans-serif", "Qw Serif, serif", "monospace", "system-ui", "'Qw Mono'");
    private static final List<String> SHADOWS = List.of("0 1px 2px #0a0b0c", "inset 0 0 0 1px red", "none");
    private static final List<String> VALUES = List.of(
            "red",
            "#0a0b0c",
            "1rem",
            "2px",
            "0",
            "50%",
            "var:preset|color|qa",
            "var:preset|spacing|qb",
            "var:preset|font-size|qa",
            "var:preset|font-family|qb",
            "var:custom|qw|gap",
            "var(--qw)",
            "unset",
            "italic",
            "700",
            "1.5",
            "calc(1px + 2%)",
            "none",
            "uppercase",
            "",
            " 9px ");
    private static final List<String> ELEMENTS =
            List.of("link", "heading", "h1", "h2", "h6", "button", "caption", "cite", "textInput", "select");
    private static final List<String> PSEUDO =
            List.of(":hover", ":focus", ":focus-visible", ":active", ":link", ":any-link", ":visited");
    private static final List<String> VIEWPORTS = List.of("@mobile", "@tablet", "@desktop");
    private static final List<String> VARIATION_NAMES = List.of("outline", "fill", "qwtj-soft", "qwtj-bold");
    private static final List<String> CSS = List.of(
            "a:b",
            "& a{b:c}",
            "&:hover{x:y}",
            "&::before{c:d}",
            "color:red;& p{margin:0}",
            "& a, & b{x:y}",
            "&{a",
            "x;&>p{q:r}&.y{z}",
            "");
    private static final List<String> REFS = List.of(
            "styles.color.text",
            "styles.color.background",
            "styles.elements.link.color.text",
            "styles.blocks.core/group.color.background",
            "styles.missing",
            "settings.color.palette");
    private static final List<String> CUSTOM_KEYS =
            List.of("gap", "line-height", "qw", "fooBar", "baz", "body", "tight", "x", "spacing-unit");
    private static final List<String> HOSTILE = List.of(
            "red;}body{color:blue",
            "</style><script>x</script>",
            "url(javascript:alert(1))",
            "expression(alert(1))",
            "\\3c/style\\3e",
            "a{b}",
            "1px; background:url(x)",
            "var(--x)\"'",
            "<img src=x onerror=y>",
            "&amp;",
            "\u2028\u00e9",
            "#fff",
            "1rem",
            "red");

    /** The style features, each with its sub-keys ({@code null}: the feature takes a value itself). */
    private static final Map<String, List<String>> FEATURES = features();

    private static Map<String, List<String>> features() {
        Map<String, List<String>> f = new LinkedHashMap<>();
        f.put("color", List.of("text", "background", "gradient"));
        f.put(
                "typography",
                List.of(
                        "fontSize",
                        "lineHeight",
                        "fontWeight",
                        "fontStyle",
                        "fontFamily",
                        "letterSpacing",
                        "textDecoration",
                        "textTransform",
                        "textIndent",
                        "writingMode",
                        "textColumns"));
        f.put("spacing", List.of("margin", "padding", "blockGap"));
        f.put("border", List.of("radius", "color", "width", "style", "top"));
        f.put("dimensions", List.of("width", "minHeight", "aspectRatio", "height"));
        f.put("filter", List.of("duotone"));
        f.put("shadow", null);
        f.put("background", List.of("backgroundImage", "backgroundSize", "backgroundPosition", "backgroundRepeat"));
        f.put("outline", List.of("color", "width", "style", "offset"));
        return f;
    }

    // ---- helpers

    static <T> T pick(RandomGenerator r, List<T> values) {
        return values.get(r.nextInt(values.size()));
    }

    static boolean chance(RandomGenerator r, int percent) {
        return r.nextInt(100) < percent;
    }

    /** {@code count} distinct values of {@code values} in a random order. */
    static <T> List<T> some(RandomGenerator r, List<T> values, int count) {
        List<T> pool = new ArrayList<>(values);
        List<T> out = new ArrayList<>();
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            out.add(pool.remove(r.nextInt(pool.size())));
        }
        return out;
    }

    private static JsonNode value(RandomGenerator r) {
        if (chance(r, 5)) {
            return NODES.objectNode().put("ref", pick(r, REFS));
        }
        return NODES.textNode(pick(r, VALUES));
    }

    // ---- theme documents

    /** Schema-shaped theme.json documents over own slugs and {@code blocks}. */
    static Gen<JsonNode> themeDocuments(List<String> blocks) {
        return r -> themeDocument(r, blocks);
    }

    static ObjectNode themeDocument(RandomGenerator r, List<String> blocks) {
        ObjectNode d = NODES.objectNode();
        d.put("version", chance(r, 10) ? 2 : 3);
        if (chance(r, 85)) {
            d.set("settings", settings(r, blocks));
        }
        if (chance(r, 90)) {
            d.set("styles", rootStyles(r, blocks));
        }
        if (chance(r, 5)) {
            d.putArray("templateParts").addObject().put("name", "qwtj-header").put("area", "header");
        }
        if (chance(r, 5)) {
            d.put("title", "QW Generated");
        }
        return d;
    }

    private static ObjectNode settings(RandomGenerator r, List<String> blocks) {
        ObjectNode s = NODES.objectNode();
        if (chance(r, 20)) {
            s.put("appearanceTools", chance(r, 80));
        }
        if (chance(r, 20)) {
            s.put("useRootPaddingAwareAlignments", chance(r, 70));
        }
        if (chance(r, 50)) {
            s.set("color", colorSettings(r));
        }
        if (chance(r, 50)) {
            s.set("typography", typographySettings(r));
        }
        if (chance(r, 40)) {
            s.set("spacing", spacingSettings(r));
        }
        if (chance(r, 30)) {
            ObjectNode layout = s.putObject("layout");
            if (chance(r, 80)) {
                layout.put("contentSize", pick(r, List.of("640px", "40rem", "calc(100% - 2rem)", "0")));
            }
            if (chance(r, 60)) {
                layout.put("wideSize", pick(r, List.of("1200px", "80rem", "calc(100% - 1px)", "100%")));
            }
        }
        if (chance(r, 15)) {
            ObjectNode shadow = s.putObject("shadow");
            shadow.set("presets", presets(r, "shadow"));
            if (chance(r, 50)) {
                shadow.put("defaultPresets", chance(r, 50));
            }
        }
        if (chance(r, 15)) {
            ObjectNode border = s.putObject("border");
            border.put("radius", chance(r, 50)).put("color", chance(r, 50));
            if (chance(r, 50)) {
                border.set("radiusSizes", presets(r, "size"));
            }
        }
        if (chance(r, 15)) {
            ObjectNode dimensions = s.putObject("dimensions");
            if (chance(r, 50)) {
                dimensions.set("aspectRatios", presets(r, "ratio"));
            }
            if (chance(r, 50)) {
                dimensions.set("dimensionSizes", presets(r, "size"));
            }
            if (chance(r, 30)) {
                dimensions.put("minHeight", true);
            }
        }
        if (chance(r, 25)) {
            s.set("custom", custom(r, 3));
        }
        if (chance(r, 20)) {
            ObjectNode viewport = s.putObject("viewport");
            viewport.put("mobile", pick(r, List.of("480px", "40em", "600px")));
            if (chance(r, 70)) {
                viewport.put("tablet", pick(r, List.of("782px", "64em", "900px")));
            }
        }
        if (chance(r, 25)) {
            ObjectNode byBlock = s.putObject("blocks");
            for (String block : some(r, blocks, 1 + r.nextInt(2))) {
                ObjectNode b = byBlock.putObject(block);
                if (chance(r, 60)) {
                    b.putObject("color").set("palette", presets(r, "color"));
                }
                if (chance(r, 40)) {
                    b.putObject("typography").set("fontSizes", presets(r, "size"));
                }
                if (chance(r, 30)) {
                    b.putObject("spacing").put("blockGap", chance(r, 50));
                }
                if (chance(r, 20)) {
                    b.set("custom", custom(r, 2));
                }
            }
        }
        return s;
    }

    private static ObjectNode colorSettings(RandomGenerator r) {
        ObjectNode color = NODES.objectNode();
        if (chance(r, 70)) {
            color.set("palette", presets(r, "color"));
        }
        if (chance(r, 30)) {
            color.set("gradients", presets(r, "gradient"));
        }
        if (chance(r, 25)) {
            color.set("duotone", presets(r, "duotone"));
        }
        for (String flag : List.of("defaultPalette", "defaultGradients", "defaultDuotone", "custom", "link", "text")) {
            if (chance(r, 15)) {
                color.put(flag, chance(r, 50));
            }
        }
        return color;
    }

    private static ObjectNode typographySettings(RandomGenerator r) {
        ObjectNode typography = NODES.objectNode();
        if (chance(r, 70)) {
            typography.set("fontSizes", presets(r, "fontSize"));
        }
        if (chance(r, 30)) {
            ArrayNode families = typography.putArray("fontFamilies");
            for (int i = r.nextInt(2); i >= 0; i--) {
                families.add(fontFamily(r, false));
            }
        }
        if (chance(r, 30)) {
            if (chance(r, 50)) {
                typography.put("fluid", chance(r, 70));
            } else {
                ObjectNode fluid = typography.putObject("fluid");
                if (chance(r, 60)) {
                    fluid.put("minFontSize", pick(r, List.of("14px", "1rem", "10px")));
                }
                if (chance(r, 50)) {
                    fluid.put("maxViewportWidth", pick(r, List.of("1200px", "80rem")));
                }
                if (chance(r, 40)) {
                    fluid.put("minViewportWidth", pick(r, List.of("320px", "20rem")));
                }
            }
        }
        for (String flag : List.of("defaultFontSizes", "customFontSize", "lineHeight", "dropCap")) {
            if (chance(r, 15)) {
                typography.put(flag, chance(r, 50));
            }
        }
        if (chance(r, 10)) {
            typography.put("textIndent", pick(r, List.of("all", "subsequent")));
        }
        return typography;
    }

    private static ObjectNode spacingSettings(RandomGenerator r) {
        ObjectNode spacing = NODES.objectNode();
        if (chance(r, 40)) {
            spacing.set("spacingSizes", presets(r, "size"));
        }
        if (chance(r, 40)) {
            spacing.set("spacingScale", scale(r));
        }
        if (chance(r, 30)) {
            spacing.put("blockGap", pick(r, List.of(true, false, true)));
        }
        if (chance(r, 20)) {
            ArrayNode units = spacing.putArray("units");
            some(r, List.of("px", "em", "rem", "%", "vw"), 1 + r.nextInt(3)).forEach(units::add);
        }
        for (String flag : List.of("padding", "margin", "defaultSpacingSizes", "customSpacingSize")) {
            if (chance(r, 15)) {
                spacing.put(flag, chance(r, 50));
            }
        }
        return spacing;
    }

    /** A spacing scale; steps stay small so every stylesheet of it is cheap in WordPress too. */
    static ObjectNode scale(RandomGenerator r) {
        ObjectNode s = NODES.objectNode();
        if (chance(r, 90)) {
            s.put("operator", pick(r, List.of("+", "*", "*", "+")));
        }
        if (chance(r, 90)) {
            s.put("increment", pick(r, List.of(1.5, 0.25, 2.0, 1.0, 0.5)));
        }
        if (chance(r, 90)) {
            s.put("steps", r.nextInt(9));
        }
        if (chance(r, 90)) {
            s.put("mediumStep", pick(r, List.of(1.5, 1.0, 2.0, 4.0)));
        }
        if (chance(r, 90)) {
            s.put("unit", pick(r, UNITS));
        }
        return s;
    }

    /** A preset list of the given kind: one to three items with own slugs, sometimes without a name. */
    static ArrayNode presets(RandomGenerator r, String kind) {
        ArrayNode list = NODES.arrayNode();
        for (int i = r.nextInt(3); i >= 0; i--) {
            ObjectNode p = list.addObject();
            p.put("slug", pick(r, SLUGS));
            if (chance(r, 80)) {
                p.put("name", "QW " + pick(r, List.of("One", "Two", "Accent", "Base")));
            }
            switch (kind) {
                case "color" -> p.put("color", pick(r, COLORS));
                case "gradient" -> p.put("gradient", pick(r, GRADIENTS));
                case "duotone" -> p.putArray("colors").add(pick(r, COLORS)).add(pick(r, COLORS));
                case "shadow" -> p.put("shadow", pick(r, SHADOWS));
                case "ratio" -> p.put("ratio", pick(r, List.of("16/9", "4/3", "1")));
                case "fontSize" -> {
                    p.put("size", pick(r, FONT_SIZES));
                    if (chance(r, 25)) {
                        if (chance(r, 40)) {
                            p.put("fluid", chance(r, 50));
                        } else {
                            ObjectNode fluid = p.putObject("fluid");
                            if (chance(r, 70)) {
                                fluid.put("min", pick(r, FONT_SIZES));
                            }
                            if (chance(r, 70)) {
                                fluid.put("max", pick(r, FONT_SIZES));
                            }
                        }
                    }
                }
                default -> p.put("size", pick(r, SIZES));
            }
        }
        return list;
    }

    /** Free custom keys (letters and dashes only) with short values. */
    private static ObjectNode custom(RandomGenerator r, int depth) {
        ObjectNode c = NODES.objectNode();
        for (String key : some(r, CUSTOM_KEYS, 1 + r.nextInt(3))) {
            if (depth > 1 && chance(r, 40)) {
                c.set(key, custom(r, depth - 1));
            } else {
                switch (r.nextInt(4)) {
                    case 0 -> c.put(key, pick(r, SIZES));
                    case 1 -> c.put(key, pick(r, List.of(1.6, 0, 2, 1.25)).doubleValue());
                    case 2 -> c.put(key, pick(r, VALUES));
                    default -> c.put(key, "var(--wp--custom--" + pick(r, CUSTOM_KEYS) + ")");
                }
            }
        }
        return c;
    }

    private static ObjectNode styleNode(RandomGenerator r) {
        ObjectNode n = NODES.objectNode();
        for (String feature : some(r, new ArrayList<>(FEATURES.keySet()), r.nextInt(4))) {
            List<String> keys = FEATURES.get(feature);
            if (keys == null) {
                n.set(feature, chance(r, 70) ? NODES.textNode(pick(r, SHADOWS)) : value(r));
                continue;
            }
            ObjectNode group = n.putObject(feature);
            for (String key : some(r, keys, 1 + r.nextInt(keys.size()))) {
                group.set(key, featureValue(r, feature, key));
            }
        }
        if (chance(r, 25)) {
            n.put("css", pick(r, CSS));
        }
        return n;
    }

    private static JsonNode featureValue(RandomGenerator r, String feature, String key) {
        switch (key) {
            case "blockGap" -> {
                return pick(
                        r,
                        List.<JsonNode>of(
                                NODES.textNode("1px"),
                                NODES.textNode("0"),
                                NODES.numberNode(0),
                                NODES.textNode("2em"),
                                NODES.objectNode().put("top", "1px").put("left", "2px"),
                                NODES.objectNode().put("top", "3px"),
                                NODES.objectNode().put("left", "1px"),
                                NODES.textNode("var:preset|spacing|qa"),
                                NODES.objectNode().put("ref", "styles.spacing.blockGap")));
            }
            case "margin", "padding", "top" -> {
                if (chance(r, 50)) {
                    ObjectNode sides = NODES.objectNode();
                    for (String side : some(r, List.of("top", "right", "bottom", "left"), 1 + r.nextInt(4))) {
                        sides.set(side, value(r));
                    }
                    if (key.equals("top") && chance(r, 50)) {
                        sides.removeAll();
                        sides.put("color", pick(r, COLORS)).put("width", "1px").put("style", "solid");
                    }
                    return sides;
                }
                return value(r);
            }
            case "backgroundImage" -> {
                return pick(
                        r,
                        List.<JsonNode>of(
                                NODES.objectNode().put("url", "https://example.org/qw.png"),
                                NODES.objectNode().put("url", "file:./assets/qw.png"),
                                NODES.objectNode()
                                        .put("url", "https://example.org/qw-2.png")
                                        .put("id", 3),
                                NODES.textNode("url(qw.png)"),
                                NODES.textNode("linear-gradient(red, blue)")));
            }
            case "duotone" -> {
                return NODES.textNode(pick(r, List.of("var:preset|duotone|qa", "unset", "var(--qw-filter)")));
            }
            case "radius" -> {
                if (chance(r, 30)) {
                    return NODES.objectNode().put("topLeft", "1px").put("bottomRight", pick(r, SIZES));
                }
                return value(r);
            }
            case "fontSize" -> {
                return chance(r, 50) ? NODES.textNode(pick(r, FONT_SIZES)) : value(r);
            }
            default -> {
                return feature.equals("color") && chance(r, 40) ? NODES.textNode(pick(r, COLORS)) : value(r);
            }
        }
    }

    private static ObjectNode elementNode(RandomGenerator r) {
        ObjectNode n = styleNode(r);
        if (chance(r, 40)) {
            for (String pseudo : some(r, PSEUDO, 1 + r.nextInt(2))) {
                n.set(pseudo, styleNode(r));
            }
        }
        return n;
    }

    private static ObjectNode elements(RandomGenerator r, int max) {
        ObjectNode elements = NODES.objectNode();
        for (String element : some(r, ELEMENTS, 1 + r.nextInt(max))) {
            elements.set(element, elementNode(r));
        }
        return elements;
    }

    private static ObjectNode blockNode(RandomGenerator r, String name, int depth) {
        ObjectNode n = styleNode(r);
        if (depth == 0) {
            if (chance(r, 30)) {
                n.set("elements", elements(r, 3));
            }
            if (chance(r, 35)) {
                ObjectNode variations = n.putObject("variations");
                for (String v : some(r, VARIATION_NAMES, 1 + r.nextInt(2))) {
                    variations.set(v, variationNode(r));
                }
            }
            if (chance(r, 25)) {
                n.set(pick(r, VIEWPORTS), blockNode(r, name, 1));
            }
            if (chance(r, 30)) {
                n.set(pick(r, List.of(":hover", ":focus", ":active")), styleNode(r));
            }
            if (name.equals("core/navigation-link") && chance(r, 40)) {
                ObjectNode current = styleNode(r);
                current.set(":hover", styleNode(r));
                n.set("-current", current);
            }
        } else if (chance(r, 30)) {
            n.set("elements", elements(r, 1));
        }
        return n;
    }

    private static ObjectNode variationNode(RandomGenerator r) {
        ObjectNode n = styleNode(r);
        for (String pseudo : some(r, List.of(":hover", ":focus", ":active"), r.nextInt(2))) {
            n.set(pseudo, styleNode(r));
        }
        if (chance(r, 30)) {
            ObjectNode viewport = styleNode(r);
            if (chance(r, 40)) {
                viewport.set("elements", elements(r, 2));
            }
            n.set(pick(r, List.of("@mobile", "@tablet")), viewport);
        }
        if (chance(r, 20)) {
            n.set("elements", elements(r, 1));
        }
        return n;
    }

    private static ObjectNode rootStyles(RandomGenerator r, List<String> blocks) {
        ObjectNode styles = styleNode(r);
        if (chance(r, 60)) {
            styles.set("elements", elements(r, 4));
        }
        if (chance(r, 80)) {
            ObjectNode byBlock = styles.putObject("blocks");
            for (String block : some(r, blocks, r.nextInt(5))) {
                byBlock.set(block, blockNode(r, block, 0));
            }
        }
        if (chance(r, 15)) {
            ObjectNode shared = styles.putObject("variations");
            ObjectNode variation = variationNode(r);
            ArrayNode types = NODES.arrayNode();
            some(r, blocks, 1 + r.nextInt(2)).forEach(types::add);
            if (chance(r, 50)) {
                variation.set("blockTypes", types);
            }
            shared.set(pick(r, VARIATION_NAMES), variation);
        }
        if (chance(r, 15)) {
            styles.set(pick(r, List.of("@mobile", "@tablet")), styleNode(r));
        }
        return styles;
    }

    // ---- block style variation instances

    /** The block types the generated variation instances style. */
    static final List<String> INSTANCE_BLOCKS = List.of(
            "core/group",
            "core/columns",
            "core/column",
            "core/button",
            "core/paragraph",
            "core/heading",
            "core/quote",
            "core/image",
            "core/social-links");

    /**
     * The data of one block style variation as the merged styles hold it, without {@code ref} values: style
     * properties (block gaps as text and as objects, font sizes fluid typography can scale, borders, filters), custom
     * CSS with {@code &} parts, pseudo classes and viewports, {@code link} (with {@code :hover}), {@code heading} and
     * {@code button} elements, and inner blocks whose own variations WordPress never prints.
     */
    static Gen<ObjectNode> variationInstances() {
        return r -> {
            ObjectNode v = variationNode(r);
            if (chance(r, 35)) {
                objectAt(v, "spacing")
                        .set(
                                "blockGap",
                                pick(
                                        r,
                                        List.<JsonNode>of(
                                                NODES.textNode("2rem"),
                                                NODES.textNode("0"),
                                                NODES.objectNode()
                                                        .put("top", "1px")
                                                        .put("left", "2px"),
                                                NODES.objectNode().put("left", "3px"),
                                                NODES.textNode("var:preset|spacing|qa"))));
            }
            if (chance(r, 35)) {
                objectAt(v, "typography").put("fontSize", pick(r, List.of("1.75rem", "40px", "0.8rem", "13px", "3vw")));
            }
            if (chance(r, 25)) {
                objectAt(v, "border")
                        .put("width", pick(r, List.of("1px", "2px")))
                        .put("style", pick(r, List.of("solid", "dashed")));
            }
            if (chance(r, 15)) {
                objectAt(v, "filter").put("duotone", pick(r, List.of("var:preset|duotone|qa", "unset")));
            }
            if (chance(r, 30)) {
                v.put("css", pick(r, List.of("& p{margin:0}", "& .x{a:b}", "&:hover{x:y}", "color:red;& a{b:c}")));
            }
            if (chance(r, 50)) {
                ObjectNode elements = v.putObject("elements");
                for (String element : some(r, List.of("link", "heading", "button"), 1 + r.nextInt(3))) {
                    ObjectNode e = styleNode(r);
                    if (element.equals("link") && chance(r, 50)) {
                        e.set(":hover", styleNode(r));
                    }
                    elements.set(element, e);
                }
            }
            if (chance(r, 50)) {
                ObjectNode blocks = v.putObject("blocks");
                for (String inner : some(r, INSTANCE_BLOCKS, 1 + r.nextInt(3))) {
                    ObjectNode b = styleNode(r);
                    if (chance(r, 30)) {
                        b.set("elements", elements(r, 1));
                    }
                    if (chance(r, 50)) {
                        ObjectNode variations = b.putObject("variations");
                        for (String name : some(r, VARIATION_NAMES, 1 + r.nextInt(2))) {
                            variations.set(name, styleNode(r));
                        }
                    }
                    blocks.set(inner, b);
                }
            }
            return withoutRefs(v);
        };
    }

    /** The object at {@code key} of {@code node}, put there when the key holds none. */
    private static ObjectNode objectAt(ObjectNode node, String key) {
        return node.get(key) instanceof ObjectNode object ? object : node.putObject(key);
    }

    /** The node with every {@code {"ref": ...}} value removed, at any depth. */
    static ObjectNode withoutRefs(ObjectNode node) {
        List<String> refs = new ArrayList<>();
        node.properties().forEach(e -> {
            if (e.getValue() instanceof ObjectNode child) {
                if (child.has("ref")) {
                    refs.add(e.getKey());
                } else {
                    withoutRefs(child);
                }
            }
        });
        refs.forEach(node::remove);
        return node;
    }

    // ---- type chaos

    /** One JSON value of the given kind: 0 string, 1 number, 2 boolean, 3 null, 4 list, 5 object. */
    static JsonNode ofKind(RandomGenerator r, int kind) {
        return switch (kind) {
            case 0 -> NODES.textNode(pick(r, List.of("x", "", "0", "1px", "var:preset|color|qa", " 1")));
            case 1 ->
                pick(
                        r,
                        List.<JsonNode>of(
                                NODES.numberNode(0),
                                NODES.numberNode(7),
                                NODES.numberNode(-1),
                                NODES.numberNode(1.5),
                                NODES.numberNode(1e20)));
            case 2 -> NODES.booleanNode(chance(r, 50));
            case 3 -> NODES.nullNode();
            case 4 ->
                chance(r, 50) ? NODES.arrayNode() : NODES.arrayNode().add("x").add(1);
            default -> chance(r, 50) ? NODES.objectNode() : NODES.objectNode().put("x", "y");
        };
    }

    /** The documents of {@code base} with one to three positions given another JSON type (any of the six). */
    static Gen<JsonNode> typeChaos(Gen<JsonNode> base) {
        return r -> {
            JsonNode document = base.next(r);
            for (int i = 1 + r.nextInt(3); i > 0; i--) {
                replaceOne(r, document);
            }
            return document;
        };
    }

    /** Replaces one position of {@code document} (an object or list member at any depth) by a value of a kind. */
    private static void replaceOne(RandomGenerator r, JsonNode document) {
        List<JsonNode> parents = new ArrayList<>();
        java.util.ArrayDeque<JsonNode> work = new java.util.ArrayDeque<>();
        work.push(document);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isContainerNode() && !node.isEmpty()) {
                parents.add(node);
                node.elements().forEachRemaining(work::push);
            }
        }
        if (parents.isEmpty()) {
            return;
        }
        JsonNode parent = pick(r, parents);
        JsonNode value = ofKind(r, r.nextInt(6));
        if (parent instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            object.set(pick(r, names), value);
        } else {
            ((ArrayNode) parent).set(r.nextInt(parent.size()), value);
        }
    }

    private static final String INF = "qwtj-gen-inf";
    private static final String NEG_INF = "qwtj-gen-neg-inf";
    private static final String LONE_HIGH = "qwtj-gen-lone-high";
    private static final String LONE_LOW = "qwtj-gen-lone-low";

    /**
     * JSON texts of type chaos documents: some with {@code 1e999} or {@code -1e999} at a value position, some with a
     * lone surrogate escape in a string, some nesting 511 or 512 containers, a byte order mark, cut short, or plain.
     */
    static Gen<String> chaosTexts(Gen<JsonNode> documents) {
        return r -> {
            JsonNode document = documents.next(r);
            int kind = r.nextInt(10);
            if (kind == 6) {
                return HostileInputTest.nestedCustom(chance(r, 50) ? 511 : 512);
            }
            if (kind == 7) {
                return "\ufeff" + document;
            }
            if (kind <= 2 && document.isContainerNode()) {
                String marker = kind == 0 ? INF : kind == 1 ? NEG_INF : chance(r, 50) ? LONE_HIGH : LONE_LOW;
                placeAt(r, document, NODES.textNode(marker));
                return document.toString()
                        .replace("\"" + INF + "\"", "1e999")
                        .replace("\"" + NEG_INF + "\"", "-1e999")
                        .replace("\"" + LONE_HIGH + "\"", "\"a\\ud800\"")
                        .replace("\"" + LONE_LOW + "\"", "\"\\udc00b\"");
            }
            String text = document.toString();
            if (kind == 8) {
                return text.substring(0, r.nextInt(Math.max(1, text.length())));
            }
            return text;
        };
    }

    /** Puts {@code value} at a random position of {@code document}: a member replaced, or added to an object. */
    private static void placeAt(RandomGenerator r, JsonNode document, JsonNode value) {
        List<JsonNode> containers = new ArrayList<>();
        java.util.ArrayDeque<JsonNode> work = new java.util.ArrayDeque<>();
        work.push(document);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isContainerNode()) {
                containers.add(node);
                node.elements().forEachRemaining(work::push);
            }
        }
        JsonNode parent = pick(r, containers);
        if (parent instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            object.set(names.isEmpty() || chance(r, 30) ? "qwtjGen" : pick(r, names), value);
        } else if (parent.isEmpty()) {
            ((ArrayNode) parent).add(value);
        } else {
            ((ArrayNode) parent).set(r.nextInt(parent.size()), value);
        }
    }

    // ---- user documents

    /** The user's global styles: presets keyed by any origin name, hostile values and custom CSS. */
    static Gen<JsonNode> userDocuments(List<String> blocks) {
        return r -> userDocument(r, blocks);
    }

    static ObjectNode userDocument(RandomGenerator r, List<String> blocks) {
        ObjectNode d = themeDocument(r, blocks);
        if (chance(r, 90)) {
            d.put("isGlobalStylesUserThemeJSON", true);
        } else if (chance(r, 50)) {
            d.put("isGlobalStylesUserThemeJSON", pick(r, List.of("1", "")));
        }
        if (chance(r, 10)) {
            d.remove("version");
        }
        ObjectNode settings = d.has("settings") ? (ObjectNode) d.get("settings") : d.putObject("settings");
        if (chance(r, 60)) {
            ObjectNode palette = NODES.objectNode();
            for (String origin : some(r, ORIGIN_NAMES, 1 + r.nextInt(2))) {
                ArrayNode list = presets(r, "color");
                if (chance(r, 40)) {
                    ((ObjectNode) list.get(0)).put("color", pick(r, HOSTILE));
                }
                if (chance(r, 20)) {
                    ((ObjectNode) list.get(0)).put("name", pick(r, HOSTILE));
                }
                palette.set(origin, list);
            }
            settings.putObject("color").set("palette", palette);
        }
        if (chance(r, 30)) {
            ObjectNode sizes = NODES.objectNode();
            ArrayNode list = presets(r, "fontSize");
            if (chance(r, 40)) {
                ((ObjectNode) list.get(0)).put("size", pick(r, HOSTILE));
            }
            sizes.set(pick(r, List.of("custom", "theme")), list);
            ObjectNode typography = settings.has("typography")
                    ? (ObjectNode) settings.get("typography")
                    : settings.putObject("typography");
            typography.set("fontSizes", sizes);
        }
        if (chance(r, 30)) {
            settings.putObject("custom").put(pick(r, CUSTOM_KEYS), pick(r, HOSTILE));
        }
        ObjectNode styles = d.has("styles") ? (ObjectNode) d.get("styles") : d.putObject("styles");
        if (chance(r, 50)) {
            styles.putObject("color").put(pick(r, List.of("text", "background")), pick(r, HOSTILE));
        }
        if (chance(r, 30)) {
            styles.put("css", pick(r, List.of("a{b:c}</style><p>", "@import url(x);", "& p{x:y}", "body{color:red}")));
        }
        if (chance(r, 25) && !blocks.isEmpty()) {
            ObjectNode byBlock = styles.has("blocks") && styles.get("blocks").isObject()
                    ? (ObjectNode) styles.get("blocks")
                    : styles.putObject("blocks");
            ObjectNode block = byBlock.putObject(pick(r, blocks));
            block.putObject("typography").put("fontSize", pick(r, HOSTILE));
            if (chance(r, 50)) {
                block.put("css", pick(r, List.of("&{x:y}", "& a{b:c}</style>", "color:red;}")));
            }
        }
        return d;
    }

    /** The stored content of a user post: a user document's text, sometimes a type chaos text. */
    static Gen<String> userContents(List<String> blocks) {
        Gen<String> chaos = chaosTexts(typeChaos(userDocuments(blocks)));
        return r -> chance(r, 70) ? userDocument(r, blocks).toString() : chaos.next(r);
    }

    // ---- style variation files

    private static final List<String> VARIATION_PATHS = List.of(
            "styles/qwtj-a.json",
            "styles/qwtj-b.json",
            "styles/sub/qwtj-c.json",
            "styles/blocks/qwtj-d.json",
            "styles/blocks/qwtj-e.json",
            "styles/QWTJ-F.JSON",
            "styles/qwtj-g.txt",
            "styles/typography/qwtj-h.json",
            "styles/colors/qwtj-i.json");

    /** A theme's style variation files (path below the theme folder, text): theme and block scope, odd ones too. */
    static Gen<Map<String, String>> variationFileSets(List<String> blocks) {
        Gen<JsonNode> chaos = typeChaos(r -> variationDocument(r, blocks));
        return r -> {
            Map<String, String> files = new LinkedHashMap<>();
            for (String path : some(r, VARIATION_PATHS, 1 + r.nextInt(4))) {
                int kind = r.nextInt(10);
                String text = kind == 0
                        ? chaos.next(r).toString()
                        : kind == 1
                                ? "{\"version\":3,\"title\":"
                                : variationDocument(r, blocks).toString();
                files.put(path, text);
            }
            return files;
        };
    }

    private static ObjectNode variationDocument(RandomGenerator r, List<String> blocks) {
        ObjectNode d = themeDocument(r, blocks);
        d.put("version", 3);
        if (chance(r, 85)) {
            d.put("title", pick(r, List.of("QW Soft", "qwtj soft", "Alpha & Beta", "QW Bold", "Style 9")));
        } else if (chance(r, 50)) {
            d.set("title", ofKind(r, r.nextInt(6)));
        }
        if (chance(r, 20)) {
            d.put("slug", pick(r, List.of("qwtj-slug", "has space", "")));
        }
        if (chance(r, 40)) {
            ArrayNode types = d.putArray("blockTypes");
            some(r, blocks, 1 + r.nextInt(2)).forEach(types::add);
        }
        return d;
    }

    // ---- fonts

    private static final List<String> FONT_SOURCES = List.of(
            "file:./assets/fonts/qw-sans.woff2",
            "file:./assets/fonts/missing.ttf",
            "https://fonts.example/qw.woff2?v=1",
            "https://fonts.example/qw.WOFF2",
            "https://fonts.example/qw.otf#x",
            "data:font/woff2;base64,AAAA",
            " data:font/ttf;base64,AA",
            "https://fonts.example/</style>.woff2",
            "javascript:alert(1)",
            "/qw/relative.woff",
            "https://fonts.example/a.woff2/",
            "https://fonts.example/x'y).ttf");
    private static final List<String> FONT_NAMES = List.of(
            "\"Qw Sans\", sans-serif", "Qw Serif", "'Qw Mono', monospace", "Evil')x", "</style>", "0", "a;b{c}");

    /** A theme.json font family: slug, name, family and faces, the faces' sources theme files or URLs. */
    static ObjectNode fontFamily(RandomGenerator r, boolean withFaces) {
        ObjectNode family = NODES.objectNode();
        family.put("slug", pick(r, SLUGS));
        if (chance(r, 70)) {
            family.put("name", "QW " + pick(r, List.of("Sans", "Serif", "Mono")));
        }
        family.put("fontFamily", chance(r, 85) ? pick(r, FONT_STACKS) : pick(r, FONT_NAMES));
        if (withFaces || chance(r, 20)) {
            ArrayNode faces = family.putArray("fontFace");
            for (int i = r.nextInt(3); i >= 0; i--) {
                faces.add(themeFace(r));
            }
        }
        return family;
    }

    private static ObjectNode themeFace(RandomGenerator r) {
        ObjectNode face = NODES.objectNode();
        if (chance(r, 30)) {
            face.put("fontFamily", pick(r, FONT_NAMES));
        }
        if (chance(r, 50)) {
            ArrayNode src = face.putArray("src");
            some(r, FONT_SOURCES, 1 + r.nextInt(3)).forEach(src::add);
        } else {
            face.put("src", pick(r, FONT_SOURCES));
        }
        if (chance(r, 70)) {
            face.set(
                    "fontWeight",
                    chance(r, 80) ? NODES.textNode(pick(r, List.of("400", "100 900", "bold"))) : NODES.numberNode(700));
        }
        if (chance(r, 50)) {
            face.put("fontStyle", pick(r, List.of("normal", "italic", "oblique 10deg")));
        }
        if (chance(r, 40)) {
            face.put("fontDisplay", pick(r, List.of("swap", "fallback", "SWAP", "optional", "bogus")));
        }
        if (chance(r, 30)) {
            face.put("unicodeRange", pick(r, List.of("U+0-FF", "U+0000-00FF, U+0131", "</style>")));
        }
        if (chance(r, 20)) {
            if (chance(r, 50)) {
                face.putObject("fontVariationSettings").put("wght", 400).put("wdth", 100);
            } else {
                face.put("fontVariationSettings", "\"wght\" 400");
            }
        }
        if (chance(r, 15)) {
            face.put("fontStretch", pick(r, List.of("condensed", "75% 125%")));
        }
        if (chance(r, 15)) {
            face.put(pick(r, List.of("ascentOverride", "sizeAdjust", "fontFeatureSettings")), "90%");
        }
        if (chance(r, 10)) {
            face.put("notAProperty", 1);
        }
        return face;
    }

    /** Theme.json settings with font families keyed by origin name (or listed), as the font resolver reads them. */
    static Gen<JsonNode> fontFamilies() {
        return r -> {
            ObjectNode settings = NODES.objectNode();
            ObjectNode typography = settings.putObject("typography");
            if (chance(r, 85)) {
                ObjectNode byOrigin = typography.putObject("fontFamilies");
                for (String origin : some(r, ORIGIN_NAMES, 1 + r.nextInt(2))) {
                    ArrayNode list = byOrigin.putArray(origin);
                    for (int i = r.nextInt(3); i >= 0; i--) {
                        list.add(fontFamily(r, chance(r, 80)));
                    }
                }
            } else {
                ArrayNode list = typography.putArray("fontFamilies");
                list.add(fontFamily(r, true));
            }
            return settings;
        };
    }

    private static final List<String> FACE_KEYS = List.of(
            "font-family",
            "font-weight",
            "font-style",
            "font-display",
            "unicode-range",
            "font-variation-settings",
            "font-stretch",
            "ascent-override",
            "descent-override",
            "line-gap-override",
            "size-adjust",
            "font-feature-settings",
            "notAProperty");

    /** What {@code wp_print_font_faces} is given: families, each a list of faces with CSS property names. */
    static Gen<JsonNode> fontFaces() {
        return r -> {
            ArrayNode fonts = NODES.arrayNode();
            for (int f = r.nextInt(3); f >= 0; f--) {
                ArrayNode family = fonts.addArray();
                for (int i = r.nextInt(3); i >= 0; i--) {
                    ObjectNode face = family.addObject();
                    String name = pick(r, FONT_NAMES);
                    if (chance(r, 50)) {
                        ArrayNode src = face.putArray("src");
                        some(r, FONT_SOURCES, 1 + r.nextInt(3)).forEach(src::add);
                    } else {
                        face.put("src", pick(r, FONT_SOURCES));
                    }
                    for (String key : some(r, FACE_KEYS, r.nextInt(5))) {
                        switch (key) {
                            case "font-family" -> face.put(key, name);
                            case "font-weight" -> face.put(key, pick(r, List.of("400", "100 900", "")));
                            case "font-display" -> face.put(key, pick(r, List.of("swap", "SWAP", "block")));
                            case "font-variation-settings" -> {
                                if (chance(r, 50)) {
                                    face.putObject(key).put("wght", 400);
                                } else {
                                    face.put(key, "\"wght\" 400");
                                }
                            }
                            default -> face.put(key, pick(r, List.of("normal", "90%", "U+0-FF", "x")));
                        }
                    }
                    if (!face.has("font-family") && chance(r, 80)) {
                        face.put("font-family", name);
                    }
                }
            }
            return fonts;
        };
    }

    /**
     * Theme.json settings of one family with 10,000 faces (theme file, remote and data sources, variation settings, an
     * unknown key), a face whose source is a megabyte of one URL and a family name of 100,000 tag openers.
     */
    static ObjectNode manyFontFaces() {
        ObjectNode settings = NODES.objectNode();
        ArrayNode families =
                settings.putObject("typography").putObject("fontFamilies").putArray("theme");
        ArrayNode faces =
                families.addObject().put("fontFamily", "\"Qw Many\", serif").putArray("fontFace");
        for (int i = 0; i < 10_000; i++) {
            ObjectNode face = faces.addObject().put("fontWeight", Integer.toString(100 + i % 9 * 100));
            face.putArray("src")
                    .add("file:./assets/fonts/qw-" + i + ".woff2")
                    .add("https://fonts.example/qw-" + i + ".woff?v=" + i)
                    .add("data:font/woff2;base64,AAAA")
                    .add("file:./assets/fonts/qw-" + i + ".ttf");
            face.putObject("fontVariationSettings").put("wght", i).put("wdth", 100);
            face.put("notAProperty", "x");
        }
        families.addObject()
                .put("fontFamily", "QwLong")
                .putArray("fontFace")
                .addObject()
                .put("src", "https://fonts.example/" + "a".repeat(1_000_000) + ".woff2");
        families.addObject()
                .put("fontFamily", "<".repeat(100_000))
                .putArray("fontFace")
                .addObject()
                .put("src", "https://fonts.example/qw.woff2");
        return settings;
    }

    // ---- custom CSS and selectors

    private static final List<String> SELECTOR_PARTS = List.of(
            ".a",
            ".b",
            "p",
            ".wp-block-qw",
            "a:is(.x, .y)",
            "x(\"a,b\")",
            "[data-x=\"1,2\"]",
            ":where(.q)",
            "::before",
            ",",
            ", ",
            " ",
            "\t",
            "\n",
            " > ",
            "0",
            "(",
            ")",
            "'");

    /** Selector lists: parts joined with commas, combinators, parentheses and quotes. */
    static Gen<String> selectorsLists() {
        return r -> {
            StringBuilder s = new StringBuilder();
            for (int i = r.nextInt(6); i > 0; i--) {
                s.append(pick(r, SELECTOR_PARTS));
            }
            return s.toString();
        };
    }

    private static final List<String> CSS_PARTS = List.of(
            "&",
            "& ",
            "a",
            "{",
            "}",
            "b:c",
            "color:red",
            ";",
            ":hover",
            "::before",
            ",",
            " ",
            ">",
            "\"",
            "'",
            "(",
            ")",
            "/*",
            "*/",
            "\\",
            "&.x",
            "@media (min-width:1px){",
            "\n",
            "\t");

    /** Block custom CSS ({@code css}) with a block selector ({@code selector}). */
    static Gen<ObjectNode> customCss() {
        Gen<String> selectors = selectorsLists();
        return r -> {
            StringBuilder css = new StringBuilder();
            for (int i = r.nextInt(14); i > 0; i--) {
                css.append(pick(r, CSS_PARTS));
            }
            return NODES.objectNode().put("css", css.toString()).put("selector", selectors.next(r));
        };
    }

    /** The arguments of one selector helper call: {@code name} and {@code args}. */
    static Gen<ObjectNode> selectorCalls() {
        Gen<String> selectors = selectorsLists();
        return r -> {
            ObjectNode call = NODES.objectNode();
            ArrayNode args = NODES.arrayNode();
            switch (r.nextInt(5)) {
                case 0 -> {
                    call.put("name", "scope_selector");
                    args.add(selectors.next(r)).add(selectors.next(r));
                }
                case 1 -> {
                    call.put("name", "append_to_selector");
                    args.add(selectors.next(r)).add(pick(r, List.of(":hover", " .x", "::before", "", "0")));
                }
                case 2 -> {
                    call.put("name", "prepend_to_selector");
                    args.add(selectors.next(r)).add(pick(r, List.of(".p ", "body ", "", "0", ":root ")));
                }
                case 3 -> {
                    call.put("name", "split_selector_list");
                    args.add(selectors.next(r));
                }
                default -> {
                    call.put("name", "get_block_style_variation_selector");
                    args.add(pick(r, List.of("v", "0", "", "qwtj-soft"))).add(selectors.next(r));
                }
            }
            call.set("args", args);
            return call;
        };
    }

    // ---- stylesheet calls

    /** The arguments of a {@code get_stylesheet} call beside its document: types, origins, options and filters. */
    static Gen<ObjectNode> stylesheetArgs() {
        return r -> {
            ObjectNode in = NODES.objectNode();
            ArrayNode types = in.putArray("types");
            some(r, TYPES, 1 + r.nextInt(TYPES.size())).forEach(types::add);
            if (chance(r, 20)) {
                ArrayNode origins = in.putArray("origins");
                some(r, List.of("default", "blocks", "theme", "custom"), 1 + r.nextInt(4))
                        .forEach(origins::add);
            }
            ObjectNode options = in.putObject("options");
            if (chance(r, 20)) {
                options.put("scope", pick(r, List.of(".qw-scope", ".a, .b", "0", " x ")));
            }
            if (chance(r, 20)) {
                options.put("root_selector", pick(r, List.of(".qw-root", "html", "0")));
            }
            for (String flag :
                    List.of("include_block_style_variations", "skip_root_layout_styles", "base_layout_styles")) {
                if (chance(r, 25)) {
                    options.put(flag, true);
                }
            }
            if (chance(r, 15)) {
                in.put("excludeBlockNodes", true);
            }
            if (chance(r, 10)) {
                in.put("disableLayoutStyles", true);
            }
            if (chance(r, 25)) {
                in.put("origin", pick(r, List.of("default", "custom", "blocks", "theme")));
            }
            return in;
        };
    }

    // ---- block types with selectors and supports of every JSON type

    /** The positions a block type's selectors are read from, by WordPress's keys. */
    static final List<String> SELECTOR_POSITIONS =
            List.of("root", "experimental", "feature", "subfeature", "duotone", "experimentalDuotone");

    /** The values a block type's selector is given at each position, by name: every kind of JSON value. */
    static final Map<String, JsonNode> SELECTOR_VALUES = selectorValues();

    private static Map<String, JsonNode> selectorValues() {
        Map<String, JsonNode> values = new LinkedHashMap<>();
        values.put("string", NODES.textNode(".qw-x"));
        values.put("empty-string", NODES.textNode(""));
        values.put("zero-string", NODES.textNode("0"));
        values.put("number", NODES.numberNode(5));
        values.put("zero", NODES.numberNode(0));
        values.put("float", NODES.numberNode(1.5));
        values.put("large", NODES.numberNode(1e20));
        values.put("true", NODES.booleanNode(true));
        values.put("false", NODES.booleanNode(false));
        values.put("null", NODES.nullNode());
        values.put("list", NODES.arrayNode().add(".qw-l"));
        values.put("object", NODES.objectNode().put("x", ".qw-o"));
        return values;
    }

    /** An own block type {@code qwtj/sel} whose selector at {@code position} is {@code value}, the rest strings. */
    static ObjectNode blockTypeWith(String position, JsonNode value) {
        ObjectNode type = NODES.objectNode().put("name", "qwtj/sel");
        ObjectNode selectors = NODES.objectNode().put("root", ".qw-sel");
        ObjectNode supports = NODES.objectNode();
        switch (position) {
            case "root" -> selectors.set("root", value);
            case "experimental" -> {
                selectors = null;
                supports.set("__experimentalSelector", value);
            }
            case "feature" -> selectors.set("color", value);
            case "subfeature" ->
                selectors.putObject("typography").put("root", ".qw-t").set("fontSize", value);
            case "duotone" -> selectors.putObject("filter").set("duotone", value);
            default -> supports.putObject("color").set("__experimentalDuotone", value);
        }
        if (selectors != null) {
            type.set("selectors", selectors);
        }
        if (!supports.isEmpty()) {
            type.set("supports", supports);
        }
        return type;
    }

    /** A document styling {@code qwtj/sel} in every feature its selectors name, with a duotone preset. */
    static ObjectNode selectorDocument() {
        ObjectNode d = NODES.objectNode().put("version", 3);
        d.putObject("settings")
                .putObject("color")
                .putArray("duotone")
                .addObject()
                .put("slug", "qa")
                .put("name", "QW")
                .putArray("colors")
                .add("#0a0b0c")
                .add("#fff");
        ObjectNode block = d.putObject("styles").putObject("blocks").putObject("qwtj/sel");
        block.putObject("color").put("text", "red");
        block.putObject("typography").put("fontSize", "2px");
        block.putObject("filter").put("duotone", "var:preset|duotone|qa");
        block.put("css", "a:b");
        return d;
    }
}
