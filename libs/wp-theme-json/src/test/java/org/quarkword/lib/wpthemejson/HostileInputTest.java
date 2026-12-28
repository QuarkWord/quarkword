package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Hostile input never hangs, overflows the stack or throws past the API: each entry point finishes within a time bound
 * (at least eight times the time measured on a development machine) and allocates at most 200 bytes per input
 * character plus 10 MB.
 */
class HostileInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    /**
     * {@link #bounded} for work whose output is much larger than its input (a long selector repeated in every rule, a
     * scale of a million steps): at most 200 bytes per input or output character plus 10 MB.
     */
    static String boundedByOutput(String label, long size, Supplier<String> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            String result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars in, %d out)", label, size, result.length())
                    .isLessThan(200L * (size + result.length()) + 10_000_000L);
            return result;
        });
    }

    // PHP's json_decode

    @Test
    void decodingIsBounded() {
        String deep = "[".repeat(1_000_000) + "]".repeat(1_000_000);
        assertThat(bounded("1,000,000 nested lists", deep.length(), () -> PhpArrays.decode(deep))
                        .error())
                .contains("Maximum stack depth exceeded");
        String deepest = "{\"a\":".repeat(510) + "[]" + "}".repeat(510);
        assertThat(bounded("511 nested containers", deepest.length(), () -> PhpArrays.decode(deepest))
                        .value())
                .isPresent();
        String big = "{\"k\":\"" + "x".repeat(4 * 1024 * 1024) + "\"}";
        assertThat(bounded("a 4 MiB string", big.length(), () -> PhpArrays.decode(big))
                        .value())
                .isPresent();
        StringBuilder keys = new StringBuilder("{");
        for (int i = 0; i < 300_000; i++) {
            keys.append(i == 0 ? "" : ",")
                    .append("\"")
                    .append(i % 1000)
                    .append("\":")
                    .append(i);
        }
        String duplicates = keys.append('}').toString();
        JsonNode value = bounded("300,000 repeated keys", duplicates.length(), () -> PhpArrays.decode(duplicates))
                .value()
                .orElseThrow();
        assertThat(value.size()).isEqualTo(1000);
        String escapes = "\"" + "\\u00e9\\ud83d\\ude00".repeat(200_000) + "\"";
        assertThat(bounded("600,000 escapes", escapes.length(), () -> PhpArrays.decode(escapes))
                        .value())
                .isPresent();
        String digits = "1" + "0".repeat(4 * 1024 * 1024);
        assertThat(bounded("a 4 MiB number", digits.length(), () -> PhpArrays.decode(digits))
                        .value()
                        .orElseThrow()
                        .doubleValue())
                .isInfinite();
    }

    // trees built in code: copies, canonical forms and migration without recursion

    @Test
    void deepTreesAreBounded() {
        ObjectNode root = NODES.objectNode();
        root.put("version", 1);
        ObjectNode custom = root.putObject("settings").putObject("custom");
        ObjectNode node = custom;
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject("k");
        }
        node.put("leaf", true);
        int size = 100_000 * 8;
        JsonNode migrated = bounded("100,000 levels migrated", size, () -> ThemeJsonSchema.migrate(root, Origin.THEME));
        assertThat(migrated.path("version").intValue()).isEqualTo(3);
        JsonNode canonical = bounded("100,000 levels canonical", size, () -> PhpArrays.canonical(root));
        assertThat(canonical.path("settings").path("custom").path("k").isObject())
                .isTrue();
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
        JsonNode raw = bounded(
                "100,000 levels constructed",
                size,
                () -> environment.create(root, Origin.THEME).rawData());
        assertThat(raw.path("version").intValue()).isEqualTo(3);
    }

    // construction

    /** A theme.json of 3,000-entry palettes for 20 own blocks, a little over 4 MiB. */
    static String palettes() {
        StringBuilder text = new StringBuilder("{\"version\":3,\"settings\":{\"blocks\":{");
        for (int b = 0; b < 20; b++) {
            text.append(b == 0 ? "" : ",").append("\"qwtj/b").append(b).append("\":{\"color\":{\"palette\":[");
            for (int i = 0; i < 3000; i++) {
                text.append(i == 0 ? "" : ",")
                        .append("{\"slug\":\"c")
                        .append(i)
                        .append("\",\"color\":\"#")
                        .append(String.format(java.util.Locale.ROOT, "%06x", i * 4099 % 0xffffff))
                        .append("\",\"name\":\"Colour number ")
                        .append(i)
                        .append(" of the palette\"}");
            }
            text.append("]}}");
        }
        return text.append("}}}").toString();
    }

    /** The own block types {@link #palettes} uses. */
    static List<BlockTypeData> paletteBlocks() {
        List<BlockTypeData> blocks = new java.util.ArrayList<>();
        for (int b = 0; b < 20; b++) {
            blocks.add(new BlockTypeData("qwtj/b" + b, null, null, List.of()));
        }
        return blocks;
    }

    /** A text whose deepest {@code settings.custom} path nests {@code containers} containers in all. */
    static String nestedCustom(int containers) {
        int levels = containers - 2;
        return "{\"version\":3,\"settings\":{\"custom\":" + "{\"a\":".repeat(levels) + "\"var:x|y\""
                + "}".repeat(levels) + "}}";
    }

    /** A scale of one million steps adding 0.001. */
    static final String MILLION_STEPS = "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":"
            + "{\"operator\":\"+\",\"increment\":0.001,\"steps\":1000000,\"mediumStep\":1,\"unit\":\"px\"}}}}";

    @Test
    void constructionIsBounded() {
        String palettes = palettes();
        assertThat(palettes.length()).isGreaterThan(4 * 1024 * 1024);
        ThemeJsonEnvironment own = ThemeJsonEnvironment.of(paletteBlocks(), PhpSanitizeTitle.ascii());
        JsonNode built = bounded(
                "3,000-entry palettes for 20 blocks",
                palettes.length(),
                () -> own.create(ThemeJsonFiles.decode(palettes).data(), Origin.THEME)
                        .rawData());
        assertThat(built.path("settings")
                        .path("blocks")
                        .path("qwtj/b19")
                        .path("color")
                        .path("palette")
                        .path("theme")
                        .size())
                .isEqualTo(3000);

        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
        String deepest = nestedCustom(511);
        JsonNode deep = bounded(
                "511 nested containers",
                deepest.length(),
                () -> environment
                        .create(ThemeJsonFiles.decode(deepest).data(), Origin.THEME)
                        .rawData());
        JsonNode leaf = deep.path("settings").path("custom");
        for (int i = 0; i < 509; i++) {
            leaf = leaf.path("a");
        }
        assertThat(leaf.textValue()).isEqualTo("var(--wp--x--y)");
        String tooDeep = nestedCustom(512);
        ThemeJsonFiles.Decoded refused =
                bounded("512 nested containers", tooDeep.length(), () -> ThemeJsonFiles.decode(tooDeep));
        assertThat(refused.warnings()).containsExactly("Maximum stack depth exceeded");
        assertThat(Functions.comparable(refused.data())).isEqualTo("{\"version\":3}");

        ObjectNode root = NODES.objectNode().put("version", 3);
        ObjectNode node = root.putObject("settings").putObject("custom");
        ObjectNode variation = root.putObject("styles").putObject("variations").putObject("outline");
        ObjectNode shared = variation;
        // the block's own data for the shared variation, as deep, is merged into it key by key
        ObjectNode blockLevel = ((ObjectNode) root.get("styles"))
                .putObject("blocks")
                .putObject("core/button")
                .putObject("variations")
                .putObject("outline");
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject("k");
            shared = shared.putObject("k");
            blockLevel = blockLevel.putObject("k");
        }
        node.put("leaf", "var:a|b");
        shared.put("leaf", true);
        ThemeJsonEnvironment button = SanitizerTest.environment();
        JsonNode raw = bounded(
                "100,000 levels constructed",
                100_000 * 16,
                () -> button.create(root, Origin.THEME).rawData());
        assertThat(raw.path("settings").path("custom").path("k").isObject()).isTrue();
        assertThat(raw.path("styles").path("blocks").has("core/button")).isFalse();

        JsonNode scale = SanitizerTest.json(MILLION_STEPS);
        long start = System.nanoTime();
        JsonNode sizes = assertTimeoutPreemptively(
                LIMIT,
                () -> environment
                        .create(scale, Origin.THEME)
                        .rawData()
                        .path("settings")
                        .path("spacing")
                        .path("spacingSizes")
                        .path("theme"));
        assertThat(sizes.size()).isEqualTo(500_005);
        // a scale above the default cap is read as none, with a warning, at once
        ThemeJson capped = assertTimeoutPreemptively(
                LIMIT,
                () -> environment.create(
                        SanitizerTest.json(MILLION_STEPS.replace("1000000", "1000000000000000000")), Origin.THEME));
        assertThat(capped.warnings()).hasSize(1);
        assertThat(capped.rawData()
                        .path("settings")
                        .path("spacing")
                        .path("spacingSizes")
                        .path("theme")
                        .isEmpty())
                .isTrue();
        System.out.println("a one million step scale: " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    // merge

    @Test
    void mergeIsBounded() {
        String palettes = palettes();
        ThemeJsonEnvironment own = ThemeJsonEnvironment.of(paletteBlocks(), PhpSanitizeTitle.ascii());
        ThemeJson defaults = own.create(SanitizerTest.json(ThemeJsonImmutabilityTest.OWN_DEFAULT), Origin.DEFAULT);
        ThemeJson theme = own.create(ThemeJsonFiles.decode(palettes).data(), Origin.THEME);
        JsonNode data = bounded(
                "3,000-entry palettes for 20 blocks merged and viewed",
                palettes.length(),
                () -> own.empty().merge(defaults).merge(theme).merge(theme).data());
        assertThat(data.path("settings")
                        .path("blocks")
                        .path("qwtj/b19")
                        .path("color")
                        .path("palette")
                        .size())
                .isEqualTo(3000);

        ObjectNode root = NODES.objectNode().put("version", 3);
        ObjectNode custom = root.putObject("settings").putObject("custom");
        ObjectNode node = custom;
        ArrayNode lists = custom.putArray("l");
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject(i % 2 == 0 ? "k" : "0");
            lists = lists.addArray();
        }
        node.put("leaf", true);
        lists.add(1);
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
        ThemeJson deep = environment.create(root, Origin.THEME);
        // as text, each object level takes six characters and each list level two
        int size = 100_000 * 8;
        ThemeJson once =
                bounded("100,000 levels merged", size, () -> environment.empty().merge(deep));
        ThemeJson twice = bounded("100,000 levels merged twice", 2 * size, () -> once.merge(deep));
        JsonNode viewed = bounded("100,000 levels viewed", size, twice::data);
        assertThat(viewed.path("settings").path("custom").path("k").isContainerNode())
                .isTrue();
    }

    // origins

    @Test
    void originsAreBounded() {
        // a user post of 3,000-entry palettes for 20 blocks, a little over 4 MiB
        String palettes = palettes();
        String content = "{\"isGlobalStylesUserThemeJSON\":true," + palettes.substring(palettes.indexOf('{') + 1);
        ThemeJsonEnvironment own = ThemeJsonEnvironment.of(paletteBlocks(), PhpSanitizeTitle.ascii());
        UserContent.Read read = bounded("4 MiB user post", content.length(), () -> UserContent.read(own, content));
        assertThat(read.data()
                        .rawData()
                        .at("/settings/blocks/qwtj~1b19/color/palette/custom")
                        .size())
                .isEqualTo(3000);

        // 5,000 partials, each for three block types, carried into the theme origin
        List<VariationFile> files = new java.util.ArrayList<>();
        StringBuilder overrides = new StringBuilder("{\"version\":3,\"styles\":{\"variations\":{");
        for (int i = 0; i < 5_000; i++) {
            files.add(new VariationFile(
                    "p/" + i + ".json",
                    "{\"version\":3,\"title\":\"P" + i + "\",\"blockTypes\":[\"qwtj/b0\",\"qwtj/b1\",\"qwtj/b2\"],"
                            + "\"styles\":{\"color\":{\"text\":\"#00" + (i % 10) + "\"}}}"));
            overrides.append(i == 0 ? "" : ",").append("\"p").append(i).append("\":{\"border\":{\"width\":\"1px\"}}");
        }
        String themeJson = overrides.append("}}}").toString();
        long size = themeJson.length() + 5_000L * 110;
        List<StyleVariation> variations = bounded(
                "5,000 variation files listed", size, () -> StyleVariations.list(own, files, List.of(), "/c", ""));
        Partials.Registrations registrations = bounded(
                "5,000 partials registered", size, () -> Partials.registrations(variations, java.util.Map.of()));
        ThemeJsonEnvironment registered = own.withRegisteredStyles(registrations.registry(java.util.Map.of()));
        ThemeJson theme = bounded(
                "5,000 partials carried into the theme",
                size,
                () -> ThemeJsonOrigins.theme(
                        registered,
                        new ThemeSources(
                                java.util.Optional.of(themeJson),
                                java.util.Optional.empty(),
                                java.util.Optional.empty(),
                                variations,
                                java.util.Map.of())));
        assertThat(theme.rawData().at("/styles/blocks/qwtj~1b2/variations").size())
                .isEqualTo(5_000);

        // a block's default style nested 100,000 levels deep
        ObjectNode style = NODES.objectNode();
        ObjectNode node = style.putObject("color");
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject(i % 2 == 0 ? "//" : "k");
        }
        ThemeJsonEnvironment deep = ThemeJsonEnvironment.of(
                List.of(new BlockTypeData(
                        "qwtj/deep", null, NODES.objectNode().set("__experimentalStyle", style), List.of())),
                PhpSanitizeTitle.ascii());
        JsonNode blocks = bounded(
                "100,000 levels of block style",
                100_000 * 8,
                () -> ThemeJsonOrigins.blocks(deep).rawData());
        assertThat(blocks.path("version").intValue()).isEqualTo(3);
    }

    // nodes, declarations, fluid sizes, preset variables and classes

    @Test
    void presetCssIsBounded() {
        // 3,000-entry palettes for 20 blocks: 60,000 variables and 180,000 classes
        String palettes = palettes();
        ThemeJsonEnvironment own = ThemeJsonEnvironment.of(paletteBlocks(), PhpSanitizeTitle.ascii());
        ThemeJson document = own.create(ThemeJsonFiles.decode(palettes).data(), Origin.THEME);
        List<Origin> origins = List.of(Origin.values());
        String variables = bounded(
                "4 MiB of palettes as variables",
                palettes.length(),
                () -> PresetCss.variables(
                        document.tree(),
                        document.settingNodes(),
                        origins,
                        NODES.objectNode(),
                        new java.util.ArrayList<>()));
        assertThat(variables.split("--wp--preset--color--", -1)).hasSize(60_001);
        String classes = bounded(
                "4 MiB of palettes as classes",
                palettes.length(),
                () -> PresetCss.classes(document.tree(), document.settingNodes(), origins));
        assertThat(classes.split("!important;", -1)).hasSize(180_001);

        // settings.custom nested 100,000 levels deep, built in code
        ObjectNode settings = NODES.objectNode();
        ObjectNode node = settings.putObject("custom");
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject("k");
        }
        node.put("leaf", 1);
        List<Rulesets.Declaration> custom =
                bounded("100,000 levels of custom", 100_000 * 8, () -> PresetCss.themeVariables(settings));
        assertThat(custom).hasSize(1);
        assertThat(custom.get(0).name()).hasSize("--wp--custom--".length() + 100_000 * 3 + "leaf".length());

        // a selector list of 100,000 parts with a pseudo class appended to each
        String selector = ".a, ".repeat(99_999) + ".a";
        String appended =
                bounded("100,000 selector parts", selector.length(), () -> Selectors.append(selector, ":hover"));
        assertThat(appended).hasSize(selector.length() + 100_000 * ":hover".length());

        // a fluid size whose texts are a megabyte long
        String huge = "9".repeat(1_000_000) + "px";
        FluidTypography.Result result = bounded(
                "1 MB font size",
                huge.length(),
                () -> FluidTypography.fontSizeValue(
                        NODES.objectNode().put("size", huge),
                        NODES.objectNode().set("typography", NODES.objectNode().put("fluid", true)),
                        null));
        assertThat(result.value()).isPresent();
    }

    // layout, block and element rules, custom CSS and whole stylesheets

    /** A document styling one block in every way the writer reaches: declarations, elements, pseudo, viewport, CSS. */
    static String everyRule(String block) {
        return "{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":true}},\"styles\":{\"blocks\":{\""
                + block + "\":{\"color\":{\"text\":\"red\"},\"spacing\":{\"blockGap\":\"1px\"},\"css\":\"& a{b:c}\","
                + "\"elements\":{\"link\":{\"color\":{\"text\":\"blue\"},\":hover\":{\"color\":{\"text\":\"navy\"}}}},"
                + "\"@mobile\":{\"color\":{\"text\":\"lime\"}}}}}}";
    }

    @Test
    void stylesheetIsBounded() throws Exception {
        java.util.Set<StylesheetType> all = java.util.EnumSet.allOf(StylesheetType.class);
        java.util.Set<Origin> origins = java.util.EnumSet.allOf(Origin.class);
        StylesheetOptions options = StylesheetOptions.defaults();

        // the hostile theme: values closing rules and style elements, a 3,000-colour palette on one block
        String hostile = org.quarkword.testing.wporacle.OracleJson.MAPPER.writeValueAsString(TestThemes.hostile());
        ThemeJsonEnvironment blocks = ThemeJsonEnvironment.of(
                        List.of(
                                new BlockTypeData("core/paragraph", null, null, List.of()),
                                new BlockTypeData("core/group", null, null, List.of())),
                        PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        ThemeJson theme = blocks.create(ThemeJsonFiles.decode(hostile).data(), Origin.THEME);
        String sheet = bounded("the hostile theme", hostile.length(), () -> theme.stylesheet(all, origins, options));
        assertThat(sheet)
                .contains("--wp--preset--color--evil: red;}body{display:none;")
                .contains(":root :where(.wp-block-group){color: 1px};}")
                .endsWith("</style><script>alert(3)</script>body{}");
        // 3,000 variables and 9,000 classes
        assertThat(sheet.split("--wp--preset--color--c", -1)).hasSize(12_001);

        // a block whose selector list has 100,000 parts
        String selector = ".a, ".repeat(99_999) + ".a";
        ThemeJsonEnvironment wide = ThemeJsonEnvironment.of(
                        List.of(new BlockTypeData(
                                "qwtj/x",
                                NODES.objectNode().put("root", selector),
                                NODES.objectNode().put("layout", true),
                                List.of())),
                        PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        ThemeJson styled = wide.create(SanitizerTest.json(everyRule("qwtj/x")), Origin.THEME);
        String rules = boundedByOutput(
                "a 100,000-part selector", selector.length(), () -> styled.stylesheet(all, origins, options));
        assertThat(rules).contains(":root :where(.a a, .a a, ").contains(".a a:where(:not(.wp-element-button)):hover");

        // a megabyte of block custom CSS with 50,000 nested rules
        StringBuilder css = new StringBuilder();
        for (int i = 0; css.length() < 1024 * 1024; i++) {
            css.append(i % 2 == 0 ? "& .x{c:d}" : "&:hover::before{content:\"" + i % 10 + "\"}");
        }
        String custom = css.toString();
        assertThat(custom.chars().filter(c -> c == '&').count()).isGreaterThan(50_000);
        ObjectNode block = NODES.objectNode().put("version", 3);
        block.putObject("styles").putObject("blocks").putObject("qwtj/y").put("css", custom);
        ThemeJson withCss = ThemeJsonEnvironment.of(
                        List.of(new BlockTypeData("qwtj/y", null, null, List.of())), PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none())
                .create(block, Origin.THEME);
        String processed = boundedByOutput(
                "a megabyte of custom CSS",
                custom.length(),
                () -> withCss.stylesheet(java.util.EnumSet.of(StylesheetType.STYLES), origins, options));
        assertThat(processed).contains("::before{content:\"1\"}");
        String small = bounded(
                "a megabyte of custom CSS on one selector",
                custom.length(),
                () -> CustomCss.process(custom, ".wp-block-x"));
        assertThat(small.split(":root :where\\(", -1).length - 1L)
                .isEqualTo(custom.chars().filter(c -> c == '&').count());

        // the stylesheet of a one million step spacing scale (WordPress does not finish it)
        ThemeJsonEnvironment none =
                ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        ThemeJson scale = none.create(SanitizerTest.json(MILLION_STEPS), Origin.THEME);
        long start = System.nanoTime();
        String variables = boundedByOutput(
                "a one million step scale",
                MILLION_STEPS.length(),
                () -> scale.stylesheet(java.util.EnumSet.of(StylesheetType.VARIABLES), origins, options));
        assertThat(variables.split("--wp--preset--spacing--", -1)).hasSize(500_006);
        System.out.println(
                "the variables of a one million step scale: " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    // the callers: global stylesheet, front-end parts, editor entries, duotone root, resolved variables

    @Test
    void callersAreBounded() throws Exception {
        CallerFacts block = new CallerFacts(true, true, false);
        // the hostile theme through the front end and the editor
        String hostile = org.quarkword.testing.wporacle.OracleJson.MAPPER.writeValueAsString(TestThemes.hostile());
        ThemeJsonEnvironment blocks = ThemeJsonEnvironment.of(
                        List.of(
                                new BlockTypeData("core/paragraph", null, null, List.of()),
                                new BlockTypeData("core/group", null, null, List.of())),
                        PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        ThemeJson theme = blocks.create(ThemeJsonFiles.decode(hostile).data(), Origin.THEME);
        String customizer = "</style>" + "h1{a:b}".repeat(100_000);
        List<String> parts = bounded(
                "the hostile theme on the front end",
                hostile.length() + customizer.length(),
                () -> GlobalStylesheet.frontParts(theme, block, customizer, true, h -> true)
                        .parts());
        assertThat(parts.get(0)).contains("h1{a:b}h1{a:b}");
        assertThat(bounded(
                        "the hostile theme in the editor",
                        hostile.length(),
                        () -> GlobalStylesheet.editorEntries(theme, block).entries()))
                .hasSize(4);

        // a 100,000-part selector in every block item
        String selector = ".a, ".repeat(99_999) + ".a";
        ThemeJsonEnvironment wide = ThemeJsonEnvironment.of(
                        List.of(new BlockTypeData(
                                "qwtj/x",
                                NODES.objectNode().put("root", selector),
                                NODES.objectNode().put("layout", true),
                                List.of())),
                        PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        ThemeJson styled = wide.create(SanitizerTest.json(everyRule("qwtj/x")), Origin.THEME);
        String items = boundedByOutput(
                "a 100,000-part selector on the front end",
                selector.length(),
                () -> String.join(
                        "\n",
                        GlobalStylesheet.frontParts(styled, block, "", false, h -> true)
                                .parts()));
        assertThat(items).contains(":root :where(.a a, .a a, ");

        // style values of a megabyte: many references, long fallbacks, references that never close, short runs
        java.util.Map<String, String> values = java.util.Map.of("var(--wp--preset--color--base)", "#eee");
        String repeated = "var(--wp--preset--color--base) ".repeat(30_000);
        assertThat(bounded("30,000 references", repeated.length(), () -> Variables.resolve(repeated, values)))
                .isEqualTo("#eee ".repeat(30_000));
        String fallbacks = "var(--wp--preset--color--base) " + "var(a,b".repeat(100_000) + ")";
        assertThat(bounded("a long fallback", fallbacks.length(), () -> Variables.resolve(fallbacks, values)))
                .isEqualTo("#eee " + "var(a,b".repeat(100_000) + ")");
        for (String value : List.of(
                "var(--wp--preset--color--base) " + "var(".repeat(250_000),
                "var(--wp--preset--color--base) " + "var(a ".repeat(150_000),
                "var(" + "x".repeat(1_000_000) + " " + ")".repeat(1_000))) {
            String resolved = bounded("a megabyte style value", value.length(), () -> Variables.resolve(value, values));
            assertThat(resolved).hasSizeLessThanOrEqualTo(value.length());
        }

        // 10,000 duotone presets and 100,000 used slugs
        ObjectNode many = NODES.objectNode().put("version", 3);
        ArrayNode duotone = many.putObject("settings").putObject("color").putArray("duotone");
        for (int i = 0; i < 10_000; i++) {
            duotone.addObject()
                    .put("slug", "d-" + i)
                    .putArray("colors")
                    .add("#000")
                    .add("#fff");
        }
        ThemeJson presets = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none())
                .create(many, Origin.THEME);
        List<String> used = new java.util.ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            used.add("d-" + (i * 7 % 12_000));
        }
        String root = bounded("100,000 used duotone slugs", 1_000_000, () -> DuotoneRoot.css(presets, used));
        assertThat(root.split("--wp--preset--duotone--", -1)).hasSize(10_001);

        // an item of a megabyte of style tags
        String tags = "<style>".repeat(150_000) + "</style>";
        assertThat(bounded(
                        "a megabyte of style tags",
                        tags.length(),
                        () -> GlobalStylesheet.inlineItem(tags, new java.util.ArrayList<>())))
                .hasSize(tags.length() - "<style></style>".length());

        // block style variation instances: a megabyte of custom CSS with style tags, 3,000 inner blocks with
        // variations, a 100,000-part selector, a long instance name
        ThemeJsonEnvironment instances = VariationInstanceCssTest.ENVIRONMENT;
        String css = "</style><script>x</script>&{a:b}".repeat(30_000);
        ObjectNode variation = NODES.objectNode().put("css", css);
        variation.putObject("color").put("text", "red;}body{color:blue");
        String sheet = boundedByOutput(
                "a megabyte of instance CSS",
                css.length(),
                () -> VariationInstanceCss.css(
                                instances,
                                "core/group",
                                "qw-bad--1",
                                variation,
                                NODES.objectNode(),
                                NODES.objectNode(),
                                NODES.nullNode(),
                                NODES.objectNode())
                        .css());
        assertThat(sheet)
                .startsWith(":root :where(.wp-block-group.is-style-qw-bad--1){")
                .contains("<script>x</script>");
        ObjectNode inner = NODES.objectNode();
        for (int i = 0; i < 3_000; i++) {
            inner.putObject("qw/b-" + i)
                    .put("css", "a:b")
                    .putObject("variations")
                    .putObject("qw-v");
        }
        inner.putObject("core/paragraph").putObject("color").put("text", "red");
        String name = "qw-" + "x".repeat(100_000) + "--1";
        String innerSheet = boundedByOutput(
                "3,000 inner blocks on a long instance name",
                inner.toString().length() + name.length(),
                () -> VariationInstanceCss.css(
                                instances,
                                "core/group",
                                name,
                                NODES.objectNode(),
                                NODES.objectNode(),
                                inner,
                                NODES.nullNode(),
                                NODES.objectNode())
                        .css());
        assertThat(innerSheet)
                .contains(".is-style-" + name + " p){color: red;}")
                .doesNotContain("qw-v");
        String instanceItems = boundedByOutput(
                "a 100,000-part selector in an instance",
                selector.length(),
                () -> VariationInstanceCss.css(
                                wide,
                                "qwtj/x",
                                "qw-wide--1",
                                SanitizerTest.json("{\"color\":{\"text\":\"red\"},\"spacing\":{\"blockGap\":\"1px\"}}"),
                                SanitizerTest.json("{\"link\":{\"color\":{\"text\":\"blue\"}}}"),
                                NODES.objectNode(),
                                NODES.nullNode(),
                                NODES.objectNode())
                        .css());
        assertThat(instanceItems).contains(".is-style-qw-wide--1").contains("{color: red;}");
    }

    // user data safety: the content filter, remove_insecure_properties, the user-origin guard and the caps

    @Test
    void userDataSafetyIsBounded() {
        ThemeJsonEnvironment environment = InsecurePropertiesTest.ENVIRONMENT;
        // about 1.7 MB of user styles: 3,000-colour palettes at the root and on three blocks, a 505-level custom tree,
        // a megabyte of custom CSS with 50,000 nesting selectors and a deep block style variation
        ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        ObjectNode settings = content.putObject("settings");
        ObjectNode blockSettings = NODES.objectNode();
        for (String at : List.of("", "core/group", "core/button", "core/paragraph")) {
            ObjectNode node = at.isEmpty() ? settings : blockSettings.putObject(at);
            ArrayNode palette = node.putObject("color").putObject("palette").putArray("custom");
            for (int i = 0; i < 3_000; i++) {
                palette.addObject()
                        .put("slug", "c" + i)
                        .put("color", i % 2 == 0 ? "red;}body{x:y" : "url(javascript:alert(" + i + "))")
                        .put("name", "C" + i);
            }
        }
        settings.set("blocks", blockSettings);
        ObjectNode deep = settings.putObject("custom");
        for (int i = 0; i < 504; i++) {
            deep = deep.putObject("a");
        }
        ObjectNode styles = content.putObject("styles");
        styles.put("css", "& b{color:red}".repeat(50_000) + "x".repeat(300_000));
        ObjectNode outline = styles.putObject("blocks")
                .putObject("core/button")
                .putObject("variations")
                .putObject("outline");
        for (String viewport : List.of("@mobile", "@tablet")) {
            outline.putObject(viewport)
                    .putObject("blocks")
                    .putObject("core/group")
                    .putObject("elements")
                    .putObject("link")
                    .putObject("color")
                    .put("text", "red;}x{y:z");
        }
        String text = content.toString();
        assertThat(text.length()).isGreaterThan(1_000_000);
        for (boolean editCss : new boolean[] {false, true}) {
            String stored = bounded(
                            "1.7 MB of user styles through the content filter",
                            text.length(),
                            () -> GlobalStylesFilter.filter(environment, text, editCss))
                    .orElseThrow();
            assertThat(stored).contains("red;}body{x:y").doesNotContain("javascript");
            ThemeJson user = bounded(
                    "the stored user styles read",
                    stored.length(),
                    () -> UserContent.read(environment, stored).data());
            ThemeJson guarded = bounded("the guard on them", stored.length(), () -> UserOriginGuard.apply(user));
            assertThat(guarded.rawData().toString()).doesNotContain("red;}");
            assertThat(bounded(
                            "the caps on them",
                            text.length(),
                            () -> UserDataLimits.defaults().check(SheetFixtures.json(text))))
                    .contains("the user's styles nest more than 64 arrays at settings.custom" + ".a".repeat(62));
        }

        // a tree built in code 100,000 levels deep (600,000 characters as JSON text): removed, refused by the caps,
        // not encodable
        int size = 600_000;
        ObjectNode built = NODES.objectNode().put("version", 3);
        ObjectNode node = built.putObject("settings").putObject("custom");
        for (int i = 0; i < 100_000; i++) {
            node = node.putObject("k");
        }
        assertThat(bounded(
                                "a 100,000-level tree",
                                size,
                                () -> InsecureProperties.remove(environment, built, Origin.CUSTOM, true))
                        .toString())
                .isEqualTo("{\"version\":3}");
        assertThat(bounded("caps on a 100,000-level tree", size, () -> new UserDataLimits(0, 64).check(built)))
                .isPresent();
        assertThat(bounded(
                        "encoding a 100,000-level tree",
                        size,
                        () -> PhpJsonWriter.encode(built, GlobalStylesFilter.FLAGS)))
                .isEmpty();
    }

    // font faces

    /**
     * A font family with 10,000 faces (each with theme file, remote and data sources, variation settings and an
     * unknown key), a face whose source is a megabyte of one URL, and a family name of 100,000 tag openers: read from
     * the settings, written and wrapped in the element within the bounds; every theme file reference is resolved once.
     */
    @Test
    void fontFacesAreBounded() {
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
        int size = settings.toString().length();
        assertThat(size).isGreaterThan(2_000_000);
        int[] calls = {0};
        List<JsonNode> read = bounded(
                "10,000 faces read",
                size,
                () -> FontFamilies.fromSettings(settings, rest -> {
                    calls[0]++;
                    return "http://example.org/wp-content/themes/qwtj-child-fonts/" + rest;
                }));
        assertThat(calls[0]).isEqualTo(20_000);
        assertThat(read).hasSize(3);
        String element = boundedByOutput("10,000 faces written", size, () -> FontFaces.element(read));
        assertThat(element.split("@font-face\\{", -1)).hasSize(10_003);
        assertThat(element).startsWith("<style class=\"wp-fonts-local\">\n").endsWith("\n</style>\n");
    }
}
