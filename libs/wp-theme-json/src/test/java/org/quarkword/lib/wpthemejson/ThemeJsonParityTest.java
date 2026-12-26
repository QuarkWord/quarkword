package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.DeltaShrinker;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * Compares the library with WordPress 7.1.3 booted from the pinned release (one php process per session, see
 * {@link ParityCases}) on QuarkWord's own input, hand-written and generated ({@link ThemeJsonArbitraries}). The
 * comparison is active only with {@code -Pwp-parity}; the skip list's labels are checked in every build.
 */
class ThemeJsonParityTest {

    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /**
     * The green run's 7,898 comparisons (3,496 hand-written, the rest generated), rounded down to a multiple of 1,000:
     * a run that lost its generated cases, or most of a corpus, fails.
     */
    static final int MIN_COMPARISONS = 7_000;
    /**
     * The bound of the whole comparison: eight times its time on the machine it was measured on (164 s; the CI
     * runners are about two and a half times slower), rounded up to whole minutes.
     */
    static final int BOUND_MINUTES = 22;

    static final ParityCases.Session EMPTY = ParityCases.Session.of("qwtj-empty");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    @Timeout(value = BOUND_MINUTES, unit = TimeUnit.MINUTES)
    void matchesWordPress() throws Exception {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        cases.addAll(decodeCases());
        cases.addAll(numberCases());
        cases.addAll(migrationCases());
        cases.addAll(constructionCases());
        cases.addAll(mergeCases());
        cases.addAll(originCases());
        cases.addAll(styleCases());
        cases.addAll(userDataCases());
        cases.addAll(fontCases());

        Generated generated = generatedCases();

        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        List<String> unitTexts = units(cases);
        unitTexts.addAll(unitsIn(generated.inputs()));
        PhpSanitizeTitle titles = PhpSanitizeTitle.fromPhp(EMPTY, unitTexts);
        Map<String, ThemeJsonEnvironment> environments = new HashMap<>();
        ParityRun run = new ParityRun("lib-wp-theme-json", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        for (ParityCases.ParityCase c : cases) {
            JsonNode wordpress = answers.get(c.id()).value();
            ThemeJsonEnvironment environment = environments.get(c.session().key());
            if (environment == null) {
                // WordPress has no caps: the parity runs read every document without them
                environment = ParityCases.environment(c.session(), titles).withLimits(UserDataLimits.none());
                environments.put(c.session().key(), environment);
            }
            String ours;
            try {
                ours = Functions.comparable(Functions.ours(c.fn(), c.in(), environment));
            } catch (RuntimeException e) {
                throwsSeen.add(c.id() + ": " + e);
                ours = "threw " + e;
            }
            run.compare(c.id(), c.fn(), Functions.comparable(wordpress), ours);
        }
        int all = cases.size() + compareGenerated(generated, run, titles, throwsSeen);
        System.out.println("lib-wp-theme-json parity: " + all + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    private static ParityCases.ParityCase parityCase(String id, String fn, ObjectNode in) {
        return new ParityCases.ParityCase(id, fn, in, EMPTY);
    }

    // PHP's json_decode

    /** Texts whose decoding shows PHP's rules: array shapes, keys, depth, escapes, numbers and errors. */
    static Map<String, String> decodeTexts() {
        Map<String, String> t = new LinkedHashMap<>();
        t.put("empty-list", "[]");
        t.put("empty-object", "{}");
        t.put("list-keys", "{\"0\":\"a\",\"1\":\"b\"}");
        t.put("one-key", "{\"1\":\"a\"}");
        t.put("reversed-keys", "{\"1\":\"a\",\"0\":\"b\"}");
        t.put("duplicates", "{\"a\":1,\"b\":2,\"a\":3}");
        t.put("nested-duplicates", "{\"x\":{\"a\":1,\"a\":{\"b\":2}},\"x\":{\"c\":3,\"c\":4}}");
        t.put("depth-511", "[".repeat(511) + "]".repeat(511));
        t.put("depth-512", "[".repeat(512) + "]".repeat(512));
        t.put("depth-511-objects", "{\"a\":".repeat(510) + "{}" + "}".repeat(510));
        t.put("depth-512-objects", "{\"a\":".repeat(511) + "{}" + "}".repeat(511));
        t.put("depth-511-scalar", "[".repeat(511) + "1" + "]".repeat(511));
        t.put("depth-512-then-error", "[".repeat(512) + "x");
        t.put("lone-high", "\"\\ud800\"");
        t.put("lone-low", "\"\\udc00\"");
        t.put("pair", "\"\\ud83d\\ude00\"");
        t.put("high-then-letter", "\"\\ud800\\u0041\"");
        t.put("high-then-text", "\"\\ud800x\"");
        t.put("bom", "\ufeff{}");
        t.put("null", "null");
        t.put("string", "\"x\"");
        t.put("number", "5");
        t.put("bigint", "9223372036854775808");
        t.put("minint", "-9223372036854775808");
        t.put("maxint", "9223372036854775807");
        t.put("inf", "1e999");
        t.put("neg-inf", "-1e999");
        t.put("digits-2001", "1" + "0".repeat(2000));
        t.put("minus-zero", "-0");
        t.put("minus-zero-float", "-0.0");
        t.put("long-key", "{\"" + "k".repeat(60_000) + "\":1}");
        t.put("numeric-keys", "{\"-1\":1,\"01\":2,\" 0\":3,\"\":4,\"9223372036854775808\":5,\"0\":6}");
        t.put("empty-text", "");
        t.put("spaces", "  ");
        t.put("trailing", "[1] x");
        t.put("trailing-space", " [1] \n");
        t.put("leading-zero", "01");
        t.put("dot", "1.");
        t.put("exponent-only", "1e");
        t.put("plus", "+1");
        t.put("control-in-string", "\"a\u0001b\"");
        t.put("nul-outside", "[1]\u0000");
        t.put("tab-in-string", "\"a\tb\"");
        t.put("escapes", "\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u00e9\"");
        t.put("bad-escape", "\"\\x\"");
        t.put("short-unicode", "\"\\u12\"");
        t.put("upper-literal", "TRUE");
        t.put("nested-error-after-string", "[\"\\ud800\"]");
        t.put("unexpected-string", "[1 \"\\ud800\"]");
        t.put("trailing-comma", "[1,]");
        t.put("object-number-key", "{1:2}");
        t.put("float-exp", "1.5e3");
        t.put("small", "1e-999");
        t.put("frac", "0.1");
        t.put("key-zero-escape", "{\"\\u0000\":1}");
        t.put("control-alone", "\u0001");
        t.put("control-after-value", "[1]\u0001");
        t.put("form-feed-before", "\f[1]");
        t.put("vertical-tab-before", "\u000b[1]");
        t.put("control-in-list", "[1,\u001f2]");
        t.put("unterminated", "\"abc");
        t.put("unterminated-line-feed", "\"a\n");
        t.put("unterminated-letter", "\"A");
        t.put("unterminated-key", "{\"a");
        t.put("backslash-at-end", "\"\\");
        return t;
    }

    private static List<ParityCases.ParityCase> decodeCases() {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        decodeTexts()
                .forEach((id, text) -> cases.add(
                        parityCase("decode-" + id, "decode", NODES.objectNode().put("text", text))));
        return cases;
    }

    // PHP's float texts and rounding

    static final double[] STRING_VALUES = {
        1.5,
        1.0,
        0.1,
        1e25,
        -0.0,
        1.0 / 3,
        1.2345678901235e17,
        1e15,
        1e14,
        0.0001,
        0.00001,
        123456789012345.67,
        9.223372036854776e18,
        0.1 + 0.2,
        1e-7,
        -2.5,
        100.0,
        Double.MIN_VALUE,
        Double.MAX_VALUE,
        0.5,
        12345678901234.5
    };

    static final double[][] ROUND_VALUES = {
        {0.285, 2},
        {1.955, 2},
        {-0.5, 0},
        {2.5, 0},
        {1234.5678, -2},
        {5.055, 2},
        {0.1 + 0.2, 1},
        {-0.4, 0},
        {1.45, 1},
        {-1.45, 1},
        {2.675, 2},
        {1e20, 2},
        {0.49999999999999994, 0},
        {12345.6789, 3},
        {7.0, 0}
    };

    private static List<ParityCases.ParityCase> numberCases() {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (int i = 0; i < STRING_VALUES.length; i++) {
            cases.add(parityCase("string-" + i, "php_string", NODES.objectNode().put("value", STRING_VALUES[i])));
        }
        for (int i = 0; i < ROUND_VALUES.length; i++) {
            cases.add(parityCase(
                    "round-" + i,
                    "php_round",
                    NODES.objectNode().put("value", ROUND_VALUES[i][0]).put("places", (int) ROUND_VALUES[i][1])));
        }
        return cases;
    }

    // schema migration and construction

    /** Own documents for migration, each run for every origin name and without one. */
    static final String MIGRATION_INPUTS = """
            {
              "no-version": {"settings": {"a": 1}},
              "null-version": {"version": null, "settings": {"a": 1}},
              "v1": {"version": 1, "settings": {
                  "border": {"customRadius": true, "color": true},
                  "spacing": {"customMargin": true, "customPadding": false, "margin": "old"},
                  "typography": {"customLineHeight": null, "lineHeight": "kept",
                    "fontSizes": [{"slug": "s", "size": "1px"}]},
                  "color": {"custom": true},
                  "blocks": {"core/group": {"border": {"customRadius": false, "radius": "x"},
                      "typography": {"customLineHeight": true}},
                    "core/paragraph": "not-an-object", "core/quote": {"spacing": {"customPadding": true}}}},
                "styles": {"border": {"customRadius": "1px"}, "spacing": {"customMargin": "2px"}}},
              "v1-in-place": {"version": 1, "settings": {"border": {"radius": "x", "customRadius": true, "color": true},
                "blocks": {"core/group": {"spacing": {"margin": "m", "padding": "p", "customMargin": "cm"}}}}},
              "v1-settings-string": {"version": 1, "settings": "x"},
              "v1-blocks-string": {"version": 1, "settings": {"blocks": "x", "border": "y"}},
              "v1-blocks-list": {"version": 1, "settings": {"blocks": [{"border": {"customRadius": true}}]}},
              "v2": {"version": 2, "settings": {"typography": {"fontSizes": [], "defaultFontSizes": true},
                "spacing": {"spacingScale": {"steps": 2}, "defaultSpacingSizes": true, "spacingSizes": []}}},
              "v2-null-sizes": {"version": 2, "settings": {"typography": {"fontSizes": null},
                "spacing": {"spacingSizes": null, "spacingScale": null}}},
              "v2-scale-only": {"version": 2, "settings": {"spacing": {"spacingScale": {"steps": 2}}}},
              "v2-block-sizes": {"version": 2, "settings": {"blocks": {"core/group": {"typography": {"fontSizes": [1]},
                "spacing": {"spacingSizes": [1]}}}}},
              "v2-typography-string": {"version": 2, "settings": {"typography": "x", "spacing": ["spacingSizes"]}},
              "v3": {"version": 3, "settings": {"typography": {"fontSizes": []}}}
            }
            """;

    /** Version values, each in a document with one renamed setting and font sizes. */
    static final String VERSION_INPUTS = """
            {"string-2": "2", "float-2": 2.0, "float-1": 1.0, "true": true, "space-1": " 1", "1-space": "1 ",
             "exp-1": "1e0", "string-1": "1", "tab-1": "\\t1", "plus-1": "+1", "dot-1": "1.", "string-1.0": "1.0",
             "zero": 0, "four": 4, "1abc": "1abc", "false": false, "list-1": [1], "object-1": {"a": 1},
             "hex-1": "0x1", "empty-string": "", "neg-1": -1, "two-point-five": 2.5, "string-02": "02"}
            """;

    /** Documents whose construction, before sanitising, is their migration. */
    static final String CONSTRUCTION_INPUTS = """
            {"no-version": {"settings": {"a": 1}}, "null-version": {"version": null}, "v1": {"version": 1},
             "v2": {"version": 2}, "v3": {"version": 3}, "v0": {"version": 0}, "v4": {"version": 4},
             "v1abc": {"version": "1abc"}, "vfalse": {"version": false}, "vlist": {"version": [1]},
             "vtrue": {"version": true}, "v2-string": {"version": "2"}, "scalar": "x", "null": null, "list": [1, 2],
             "empty": {}}
            """;

    static Map<String, JsonNode> migrationDocuments() {
        Map<String, JsonNode> documents = new LinkedHashMap<>();
        try {
            OracleJson.MAPPER
                    .readTree(MIGRATION_INPUTS)
                    .properties()
                    .forEach(e -> documents.put(e.getKey(), e.getValue()));
            OracleJson.MAPPER.readTree(VERSION_INPUTS).properties().forEach(e -> {
                ObjectNode d = NODES.objectNode();
                d.set("version", e.getValue());
                d.putObject("settings").putObject("border").put("customRadius", true);
                ((ObjectNode) d.get("settings")).putObject("typography").putArray("fontSizes");
                documents.put("version-" + e.getKey(), d);
            });
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return documents;
    }

    private static List<ParityCases.ParityCase> migrationCases() throws java.io.IOException {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        migrationDocuments().forEach((name, data) -> {
            for (String origin : List.of("theme", "custom", "default", "blocks", "nope")) {
                ObjectNode in = NODES.objectNode().put("origin", origin);
                in.set("data", data);
                cases.add(parityCase("migrate-" + name + "-" + origin, "migrate", in));
            }
            ObjectNode in = NODES.objectNode();
            in.set("data", data);
            cases.add(parityCase("migrate-" + name + "-noarg", "migrate", in));
        });
        Map<String, JsonNode> scalars = new LinkedHashMap<>();
        scalars.put("scalar", NODES.textNode("x"));
        scalars.put("null", NODES.nullNode());
        scalars.put("list", NODES.arrayNode().add(1).add(2));
        scalars.put("number", NODES.numberNode(5));
        scalars.forEach((name, data) -> {
            ObjectNode in = NODES.objectNode().put("origin", "theme");
            in.set("data", data);
            cases.add(parityCase("migrate-" + name, "migrate", in));
        });
        OracleJson.MAPPER.readTree(CONSTRUCTION_INPUTS).properties().forEach(e -> {
            for (String origin : List.of("theme", "custom", "nope")) {
                ObjectNode in = NODES.objectNode().put("origin", origin);
                in.set("data", e.getValue());
                cases.add(parityCase("construct-" + e.getKey() + "-" + origin, "construct", in));
            }
        });
        cases.add(parityCase("construct-default-arg", "construct", NODES.objectNode()));
        return cases;
    }

    // construction

    /** The empty own theme with block styles registered by name: numeric, shared and on a block with states. */
    static final ParityCases.Session STYLES = EMPTY.withBlockStyles(styleRegistrations());

    /** The empty own theme with the twenty own block types of the hostile palettes. */
    static final ParityCases.Session PALETTES = EMPTY.withBlockTypes(paletteTypes());

    static final Path CONSTRUCTION_CASES = Path.of("src/test/resources/construction-cases.json");

    private static ObjectNode styleRegistrations() {
        ObjectNode styles = NODES.objectNode();
        styles.putArray("core/navigation-link").add("qv");
        styles.putArray("core/group").add("1").add("qa");
        styles.putArray("core/quote").add("qa");
        return styles;
    }

    private static com.fasterxml.jackson.databind.node.ArrayNode paletteTypes() {
        com.fasterxml.jackson.databind.node.ArrayNode types = NODES.arrayNode();
        HostileInputTest.paletteBlocks().forEach(b -> types.addObject().put("name", b.name()));
        return types;
    }

    private static ParityCases.ParityCase construct(
            String id, JsonNode data, String origin, ParityCases.Session session) {
        ObjectNode in = NODES.objectNode();
        in.set("data", data);
        if (origin != null) {
            in.put("origin", origin);
        }
        return new ParityCases.ParityCase(id, "construct", in, session);
    }

    static List<ParityCases.ParityCase> constructionCases() throws java.io.IOException {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        // every migration input, constructed
        migrationDocuments().forEach((name, data) -> {
            for (String origin : java.util.Arrays.asList("theme", "custom", "default", "blocks", "nope", null)) {
                String suffix = origin == null ? "noarg" : origin;
                cases.add(construct("construct-migration-" + name + "-" + suffix, data, origin, EMPTY));
            }
        });
        // the unit tests' documents
        SanitizerTest.INPUTS.forEach((id, text) -> {
            for (String origin : List.of("theme", "custom", "nope")) {
                cases.add(construct("construct-" + id + "-" + origin, SanitizerTest.json(text), origin, EMPTY));
            }
        });
        cases.add(construct(
                "construct-sanitize-registry", SanitizerTest.json(SanitizerTest.SANITIZE_INPUT), "theme", STYLES));
        for (String text : List.of(
                SpacingSizesTest.SCALE_WITH_SIZES,
                SpacingSizesTest.SCALE_OF_ANOTHER_ORIGIN,
                SpacingSizesTest.ODD_SCALE_WITH_SIZES)) {
            int n = cases.size();
            cases.add(construct("construct-spacing-" + n + "-theme", SanitizerTest.json(text), "theme", EMPTY));
            cases.add(construct("construct-spacing-" + n + "-custom", SanitizerTest.json(text), "custom", EMPTY));
        }
        int scale = 0;
        for (String text : SpacingSizesTest.SCALES.keySet()) {
            ObjectNode in = NODES.objectNode();
            in.set("scale", SanitizerTest.json(text));
            cases.add(new ParityCases.ParityCase("spacing-unit-" + scale++, "spacing", in, EMPTY));
        }
        int viewport = 0;
        for (String text : ViewportsTest.BREAKPOINTS.keySet()) {
            ObjectNode data = NODES.objectNode().put("version", 3);
            ObjectNode settings = data.putObject("settings");
            settings.set("viewport", SanitizerTest.json(text));
            settings.putObject("color").put("text", true);
            cases.add(construct("construct-viewport-unit-" + viewport, data, "theme", EMPTY));
            ObjectNode in = NODES.objectNode();
            in.set("viewport", SanitizerTest.json(text));
            cases.add(new ParityCases.ParityCase("viewport-unit-" + viewport++, "viewport_queries", in, EMPTY));
        }
        // the schema at every position: generated documents listing candidate keys
        schemaDocuments().forEach((id, data) -> cases.add(construct("construct-schema-" + id, data, "theme", EMPTY)));
        cases.add(construct(
                "construct-schema-variation-of-a-block-with-states",
                block("core/navigation-link", variations(Map.of("qv", generated(2)))),
                "theme",
                STYLES));
        cases.add(construct(
                "construct-schema-inner-block-with-states",
                block(
                        "core/button",
                        variations(Map.of(
                                "outline",
                                NODES.objectNode()
                                        .set("blocks", NODES.objectNode().set("core/navigation-link", generated(3)))))),
                "theme",
                STYLES));
        // the own themes' files, read as the resolver reads them
        for (String theme : TestThemes.OWN) {
            Path dir = TestThemes.DIR.resolve(theme);
            List<Path> files = new ArrayList<>();
            if (java.nio.file.Files.exists(dir.resolve("theme.json"))) {
                files.add(dir.resolve("theme.json"));
            }
            if (java.nio.file.Files.isDirectory(dir.resolve("styles"))) {
                try (var list = java.nio.file.Files.list(dir.resolve("styles"))) {
                    list.filter(f -> f.toString().endsWith(".json")).sorted().forEach(files::add);
                }
            }
            for (Path file : files) {
                cases.add(new ParityCases.ParityCase(
                        "file-" + theme + "-" + file.getFileName(),
                        "decode_file",
                        NODES.objectNode().put("text", java.nio.file.Files.readString(file)),
                        EMPTY));
            }
        }
        // hand-written construction, spacing, viewport and file cases
        for (JsonNode c :
                OracleJson.MAPPER.readTree(CONSTRUCTION_CASES.toFile()).path("cases")) {
            ObjectNode in = c.deepCopy();
            String id = in.remove("id").asText();
            String fn = in.remove("fn").asText();
            ParityCases.Session session = in.remove("session").asText().equals("styles") ? STYLES : EMPTY;
            cases.add(new ParityCases.ParityCase(id, fn, in, session));
        }
        // hostile input, constructed only (WordPress never finishes the stylesheet of the million steps)
        cases.add(construct(
                "construct-hostile-palettes",
                ThemeJsonFiles.decode(HostileInputTest.palettes()).data(),
                "theme",
                PALETTES));
        cases.add(construct(
                "construct-hostile-million-steps", SanitizerTest.json(HostileInputTest.MILLION_STEPS), "theme", EMPTY));
        cases.add(construct(
                "construct-hostile-511-containers",
                ThemeJsonFiles.decode(HostileInputTest.nestedCustom(511)).data(),
                "theme",
                EMPTY));
        cases.add(new ParityCases.ParityCase(
                "file-hostile-512-containers",
                "decode_file",
                NODES.objectNode().put("text", HostileInputTest.nestedCustom(512)),
                EMPTY));
        return cases;
    }

    /** Every unit the cases' spacing scales name, as text, with the units unit tests use. */
    static List<String> units(List<ParityCases.ParityCase> cases) {
        List<String> units = new ArrayList<>(List.of("rem", "px", "em", "vw", "vh", "%", "Rem Units"));
        units.addAll(
                unitsIn(cases.stream().<JsonNode>map(ParityCases.ParityCase::in).toList()));
        return units;
    }

    /** Every unit the spacing scales of {@code nodes} name, as text. */
    static List<String> unitsIn(List<JsonNode> nodes) {
        List<String> units = new ArrayList<>();
        for (JsonNode root : nodes) {
            java.util.Deque<JsonNode> work = new java.util.ArrayDeque<>();
            work.push(root);
            while (!work.isEmpty()) {
                JsonNode node = work.pop();
                node.properties().forEach(e -> {
                    if (e.getKey().equals("unit")
                            && e.getValue().isValueNode()
                            && !e.getValue().isNull()) {
                        units.add(PhpArrays.toPhpString(e.getValue()));
                    }
                });
                node.elements().forEachRemaining(v -> {
                    if (v.isContainerNode()) {
                        work.push(v);
                    }
                });
            }
        }
        return units;
    }

    // generated schema documents

    private static final String[] VARIATION_NAMES = {"outline", "fill", "qv", "nope"};

    /** Style groups with some of their keys and unknown ones, at one position. */
    private static ObjectNode leaf() {
        ObjectNode d = NODES.objectNode();
        Map<String, List<String>> groups = new java.util.LinkedHashMap<>();
        groups.put("color", List.of("text", "background", "gradient", "zz"));
        groups.put("spacing", List.of("margin", "padding", "blockGap", "zz"));
        groups.put("typography", List.of("fontSize", "textShadow", "textIndent", "zz"));
        groups.put("border", List.of("top", "radius", "zz"));
        groups.put("zz", List.of("a", "zz"));
        groups.forEach((group, keys) -> {
            ObjectNode g = d.putObject(group);
            keys.forEach(k -> g.put(k, "v"));
        });
        d.put("css", "c");
        d.put("shadow", "s");
        return d;
    }

    /** A style node of the given depth: every candidate key at every level. */
    static ObjectNode generated(int depth) {
        ObjectNode d = leaf();
        if (depth == 0) {
            return d;
        }
        ObjectNode elements = d.putObject("elements");
        for (String e : List.of("link", "h1", "button", "zz")) {
            elements.set(e, generated(depth - 1));
        }
        ObjectNode blocks = d.putObject("blocks");
        for (String b : List.of("core/button", "core/navigation-link", "core/group", "core/nope")) {
            blocks.set(b, generated(depth - 1));
        }
        ObjectNode variations = d.putObject("variations");
        for (String v : VARIATION_NAMES) {
            variations.set(v, generated(depth - 1));
        }
        for (String k :
                List.of(":hover", ":focus-within", ":link", "@mobile", "@tablet", "@desktop", "-current", "zz")) {
            d.set(k, generated(depth - 1));
        }
        return d;
    }

    private static ObjectNode block(String name, ObjectNode node) {
        ObjectNode data = NODES.objectNode().put("version", 3);
        data.putObject("styles").putObject("blocks").set(name, node);
        return data;
    }

    private static ObjectNode variations(Map<String, JsonNode> byName) {
        ObjectNode node = NODES.objectNode();
        ObjectNode variations = node.putObject("variations");
        byName.forEach(variations::set);
        return node;
    }

    /** Every style group key WordPress may know, and unknown ones, as one style node. */
    private static ObjectNode allStyleKeys() {
        ObjectNode d = NODES.objectNode();
        Map<String, List<String>> groups = new java.util.LinkedHashMap<>();
        groups.put(
                "background",
                List.of(
                        "backgroundImage",
                        "backgroundPosition",
                        "backgroundRepeat",
                        "backgroundSize",
                        "backgroundAttachment",
                        "gradient",
                        "backgroundClip",
                        "zz"));
        groups.put(
                "border",
                List.of("color", "radius", "style", "width", "top", "right", "bottom", "left", "radiusSizes", "zz"));
        groups.put("color", List.of("background", "gradient", "text", "link", "zz"));
        groups.put("dimensions", List.of("aspectRatio", "height", "minHeight", "minWidth", "width", "maxWidth", "zz"));
        groups.put("filter", List.of("duotone", "blur", "zz"));
        groups.put("outline", List.of("color", "offset", "style", "width", "zz"));
        groups.put("spacing", List.of("margin", "padding", "blockGap", "gap", "zz"));
        groups.put(
                "typography",
                List.of(
                        "fontFamily",
                        "fontSize",
                        "fontStyle",
                        "fontWeight",
                        "letterSpacing",
                        "lineHeight",
                        "textAlign",
                        "textColumns",
                        "textDecoration",
                        "textIndent",
                        "textShadow",
                        "textTransform",
                        "writingMode",
                        "fluid",
                        "zz"));
        groups.put("position", List.of("type", "zz"));
        groups.put("layout", List.of("type", "zz"));
        groups.forEach((group, keys) -> {
            ObjectNode g = d.putObject(group);
            keys.forEach(k -> g.put(k, "v"));
        });
        for (String k : List.of("shadow", "css", "zz")) {
            d.put(k, "v");
        }
        return d;
    }

    static Map<String, JsonNode> schemaDocuments() {
        Map<String, JsonNode> docs = new java.util.LinkedHashMap<>();
        ObjectNode root = NODES.objectNode().put("version", 3);
        root.set("styles", generated(3));
        docs.put("root", root);
        docs.put("button", block("core/button", generated(3)));
        docs.put("navigation-link", block("core/navigation-link", generated(3)));
        ObjectNode link = NODES.objectNode().put("version", 3);
        link.putObject("styles").putObject("elements").set("link", generated(3));
        docs.put("link", link);
        docs.put("variation", block("core/button", variations(Map.of("outline", generated(3)))));
        ObjectNode shared = NODES.objectNode().put("version", 3);
        shared.putObject("styles").putObject("variations").set("outline", generated(2));
        ((ObjectNode) shared.get("styles").get("variations")).set("zz", generated(1));
        docs.put("shared", shared);
        ObjectNode all = allStyleKeys();
        ObjectNode positions = NODES.objectNode().put("version", 3);
        ObjectNode styles = all.deepCopy();
        positions.set("styles", styles);
        ObjectNode elementLink = all.deepCopy();
        elementLink.set(":hover", all.deepCopy());
        elementLink.set("@mobile", all.deepCopy());
        styles.putObject("elements").set("link", elementLink);
        ((ObjectNode) styles.get("elements")).set("cite", all.deepCopy());
        ObjectNode button = all.deepCopy();
        button.set(":hover", all.deepCopy());
        button.set("@mobile", all.deepCopy());
        button.putObject("elements").set("link", all.deepCopy());
        button.putObject("variations").set("outline", all.deepCopy());
        ObjectNode navigation = all.deepCopy();
        navigation.set("-current", all.deepCopy());
        ObjectNode blocks = styles.putObject("blocks");
        blocks.set("core/button", button);
        blocks.set("core/navigation-link", navigation);
        docs.put("style-keys", positions);
        return docs;
    }

    // merge

    static final Path MERGE_CASES = Path.of("src/test/resources/merge-cases.json");

    /** The own themes whose files are merged over a default origin, alone or as a parent and its child. */
    private static final List<List<String>> THEME_CHAINS = List.of(
            List.of("qwtj-defaults"),
            List.of("qwtj-defaults-on"),
            List.of("qwtj-full"),
            List.of("qwtj-v1"),
            List.of("qwtj-v2"),
            List.of("qwtj-v2-scale"),
            List.of("qwtj-v3-scale"),
            List.of("qwtj-scale-odd"),
            List.of("qwtj-refs"),
            List.of("qwtj-parent", "qwtj-child"),
            List.of("qwtj-parent", "qwtj-child-v2"));

    /** A blocks origin of QuarkWord's own values. */
    static final String OWN_BLOCKS = "{\"version\":3,\"settings\":{\"blocks\":{\"core/button\":{\"color\":"
            + "{\"palette\":[{\"slug\":\"b-2\",\"color\":\"#0e0e0e\",\"name\":\"Button two\"}]}}}},"
            + "\"styles\":{\"blocks\":{\"core/group\":{\"spacing\":{\"padding\":\"1px\"}},"
            + "\"core/button\":{\"color\":{\"text\":\"#0f0f0f\"}}}}}";

    /** A user origin of QuarkWord's own values, with presets of the theme and custom origins. */
    static final String OWN_USER = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":{\"theme\":[{\"slug\":\"own\",\"color\":\"#0a0b0c\",\"name\":\"Own\"}],"
            + "\"custom\":[{\"slug\":\"mine\",\"color\":\"#0c0b0a\",\"name\":\"Mine\"}]}},"
            + "\"typography\":{\"fontSizes\":{\"custom\":[{\"slug\":\"small\",\"size\":\"3px\"}]}}},"
            + "\"styles\":{\"color\":{\"text\":\"#0d0d0d\"},\"background\":{\"backgroundImage\":"
            + "{\"url\":\"user.png\"}}}}";

    static List<ParityCases.ParityCase> mergeCases() throws java.io.IOException, InterruptedException {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        // hand-written chains, the unit tests' among them
        for (JsonNode c : OracleJson.MAPPER.readTree(MERGE_CASES.toFile()).path("cases")) {
            ObjectNode in = c.deepCopy();
            String id = in.remove("id").asText();
            String fn = in.remove("fn").asText();
            cases.add(new ParityCases.ParityCase(id, fn, in, EMPTY));
        }
        // the own themes' files over an own default origin and over WordPress's default origin, read at test time
        JsonNode own = SanitizerTest.json(ThemeJsonImmutabilityTest.OWN_DEFAULT);
        JsonNode core = ThemeJsonFiles.decode(
                        java.nio.file.Files.readString(ReleaseTree.ensure().resolve("wp-includes/theme.json")))
                .data();
        for (String base : List.of("own", "core")) {
            JsonNode defaults = base.equals("own") ? own : core;
            for (List<String> themes : THEME_CHAINS) {
                ObjectNode in = NODES.objectNode();
                ArrayNode docs = in.putArray("docs");
                docs.addObject().put("origin", "default").set("data", defaults);
                for (String theme : themes) {
                    docs.addObject().put("origin", "theme").set("data", themeFile(theme, "theme.json"));
                }
                cases.add(new ParityCases.ParityCase(
                        "merge-" + base + "-" + String.join("-", themes), "merge", in, EMPTY));
            }
            // the four origins, then each of the parent's style variations as user data
            ObjectNode in = NODES.objectNode();
            ArrayNode docs = in.putArray("docs");
            docs.addObject().put("origin", "default").set("data", defaults);
            docs.addObject().put("origin", "blocks").set("data", SanitizerTest.json(OWN_BLOCKS));
            docs.addObject().put("origin", "theme").set("data", themeFile("qwtj-full", "theme.json"));
            docs.addObject().put("origin", "custom").set("data", SanitizerTest.json(OWN_USER));
            cases.add(new ParityCases.ParityCase("merge-" + base + "-four-origins", "merge", in, EMPTY));
            for (String variation : List.of("pvar.json", "shared.json")) {
                ObjectNode chain = NODES.objectNode();
                ArrayNode steps = chain.putArray("docs");
                steps.addObject().put("origin", "default").set("data", defaults);
                steps.addObject().put("origin", "theme").set("data", themeFile("qwtj-parent", "theme.json"));
                steps.addObject().put("origin", "custom").set("data", themeFile("qwtj-parent", "styles/" + variation));
                cases.add(
                        new ParityCases.ParityCase("merge-" + base + "-variation-" + variation, "merge", chain, EMPTY));
            }
        }
        return cases;
    }

    /** An own theme's file as the resolver decodes it. */
    private static JsonNode themeFile(String theme, String file) throws java.io.IOException {
        return ThemeJsonFiles.decode(java.nio.file.Files.readString(
                        TestThemes.DIR.resolve(theme).resolve(file)))
                .data();
    }

    // origins

    static final Path ORIGIN_CASES = Path.of("src/test/resources/origin-cases.json");

    /** The default theme whose files the origin cases read from the release tree at test time. */
    static final String DEFAULT_THEME = "twentytwentyfive";

    /**
     * One theme context of the origin cases: the php session and the arguments every case of it carries for the
     * library's side ({@code stylesheet}, {@code template}, {@code userContent}, {@code alreadyRegistered},
     * {@code styleData}; {@code supportValues} once php named them).
     */
    record OriginContext(String id, ParityCases.Session session, ObjectNode args, boolean registry, boolean uris) {}

    /** Writes the generated themes and reads the theme contexts of {@code origin-cases.json}. */
    static List<OriginContext> originContexts() throws java.io.IOException, InterruptedException {
        JsonNode all = OracleJson.MAPPER.readTree(ORIGIN_CASES.toFile());
        Map<String, String> generated = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> theme : all.path("themes").properties()) {
            Map<String, String> files = new LinkedHashMap<>();
            theme.getValue()
                    .path("files")
                    .properties()
                    .forEach(f -> files.put(f.getKey(), f.getValue().asText()));
            String parent = theme.getValue().path("parent").isTextual()
                    ? GeneratedThemes.PREFIX + theme.getValue().path("parent").asText()
                    : null;
            generated.put(theme.getKey(), GeneratedThemes.write(theme.getKey(), parent, files));
        }
        List<OriginContext> out = new ArrayList<>();
        for (JsonNode c : all.path("contexts")) {
            boolean gen = c.has("generated");
            String stylesheet = gen
                    ? generated.get(c.path("generated").asText())
                    : c.path("theme").asText();
            JsonNode genParent =
                    gen ? all.path("themes").path(c.path("generated").asText()).path("parent") : null;
            String template = gen
                    ? (genParent.isTextual() ? GeneratedThemes.PREFIX + genParent.asText() : stylesheet)
                    : c.path("template").asText(stylesheet);
            String content = c.has("userContent")
                    ? all.path("userContents")
                            .path(c.path("userContent").asText())
                            .asText()
                    : null;
            out.add(originContext(
                    "origins-" + c.path("id").asText(),
                    stylesheet,
                    template,
                    c.has("supports")
                            ? (ObjectNode)
                                    all.path("supports").path(c.path("supports").asText())
                            : null,
                    content,
                    c.has("blockStyles") ? (ObjectNode) c.path("blockStyles") : null,
                    c.has("styleData") ? (ObjectNode) c.path("styleData") : null,
                    // a case registering style data changes the registry for the cases after it
                    !c.has("styleData"),
                    !gen));
        }
        // the default theme: its block styles registered by its own code are not the partials', so no registry case
        out.add(originContext(
                "origins-default-theme", DEFAULT_THEME, DEFAULT_THEME, null, null, null, null, false, false));
        return out;
    }

    static OriginContext originContext(
            String id,
            String stylesheet,
            String template,
            ObjectNode supports,
            String userContent,
            ObjectNode blockStyles,
            ObjectNode styleData,
            boolean registry,
            boolean uris) {
        ParityCases.Session session = new ParityCases.Session(
                stylesheet,
                template.equals(stylesheet) ? null : template,
                supports,
                userContent,
                null,
                null,
                blockStyles);
        ObjectNode args = NODES.objectNode();
        args.put("stylesheet", stylesheet);
        args.put("template", template);
        args.put("userContent", userContent);
        args.set("alreadyRegistered", blockStyles == null ? NODES.objectNode() : blockStyles.deepCopy());
        if (styleData != null) {
            args.set("styleData", styleData.deepCopy());
        }
        return new OriginContext(id, session, args, registry, uris);
    }

    static List<ParityCases.ParityCase> originCases() throws java.io.IOException, InterruptedException {
        JsonNode all = OracleJson.MAPPER.readTree(ORIGIN_CASES.toFile());
        List<OriginContext> contexts = originContexts();
        // what get_theme_support answers in each context: an input of the library's side, asked first
        List<ParityCases.ParityCase> first = new ArrayList<>();
        for (OriginContext c : contexts) {
            first.add(new ParityCases.ParityCase(c.id() + "-supports", "supports_settings", c.args(), c.session()));
        }
        Map<String, ParityCases.Answer> supports = ParityCases.run(first);
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (OriginContext c : contexts) {
            ObjectNode args = c.args().deepCopy();
            args.set("supportValues", supports.get(c.id() + "-supports").value().path("support"));
            if (args.has("styleData")) {
                args.set("registry", ParityCases.blocks(c.session()).path("registry"));
            }
            cases.add(new ParityCases.ParityCase(c.id() + "-supports", "supports_settings", args, c.session()));
            for (boolean withSupports : new boolean[] {false, true}) {
                ObjectNode in = args.deepCopy().put("supports", withSupports);
                cases.add(new ParityCases.ParityCase(
                        c.id() + "-theme" + (withSupports ? "-supports" : ""), "theme_origin", in, c.session()));
            }
            for (Origin origin : Origin.values()) {
                ObjectNode in = args.deepCopy().put("origin", origin.key());
                cases.add(new ParityCases.ParityCase(c.id() + "-merged-" + origin.key(), "merged", in, c.session()));
            }
            for (String scope : List.of("theme", "block")) {
                ObjectNode in = args.deepCopy().put("scope", scope);
                cases.add(new ParityCases.ParityCase(c.id() + "-variations-" + scope, "variations", in, c.session()));
            }
            if (c.registry()) {
                cases.add(new ParityCases.ParityCase(c.id() + "-registry", "registry", args, c.session()));
            }
            if (c.uris()) {
                cases.add(new ParityCases.ParityCase(c.id() + "-uris", "theme_uris", args, c.session()));
            }
        }
        // the blocks origin: core blocks, and own block types
        cases.add(new ParityCases.ParityCase("origins-blocks", "blocks_origin", NODES.objectNode(), EMPTY));
        cases.add(new ParityCases.ParityCase(
                "origins-blocks-own", "blocks_origin", NODES.objectNode(), EMPTY.withBlockTypes((ArrayNode)
                        all.path("blockTypes"))));
        cases.add(new ParityCases.ParityCase("origins-core", "core_origin", NODES.objectNode(), EMPTY));
        // the user origin from the post's content
        all.path("userContents")
                .properties()
                .forEach(e -> cases.add(userContentCase(
                        "origins-user-" + e.getKey(), e.getValue().asText())));
        // each of the default theme's full style variations as the user's content, as the Site Editor stores it
        Path variations = GeneratedThemes.dir(DEFAULT_THEME).resolve("styles");
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(variations)) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList()) {
                JsonNode data = ThemeJsonFiles.decode(java.nio.file.Files.readString(file))
                        .data();
                ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
                for (String key : List.of("settings", "styles")) {
                    if (data.has(key)) {
                        content.set(key, data.get(key));
                    }
                }
                String text = OracleJson.MAPPER.writeValueAsString(content);
                OriginContext c = originContext(
                        "origins-default-theme-" + file.getFileName(),
                        DEFAULT_THEME,
                        DEFAULT_THEME,
                        null,
                        text,
                        null,
                        null,
                        false,
                        false);
                ObjectNode in = c.args().deepCopy().put("origin", "custom");
                in.set(
                        "supportValues",
                        supports.get("origins-default-theme-supports").value().path("support"));
                cases.add(new ParityCases.ParityCase(c.id() + "-merged-custom", "merged", in, c.session()));
            }
        }
        return cases;
    }

    /** One case of the user origin: the content as the session's user post. */
    static ParityCases.ParityCase userContentCase(String id, String content) {
        ObjectNode in = NODES.objectNode().put("userContent", content);
        return new ParityCases.ParityCase(id, "user_content", in, EMPTY.withUserContent(content));
    }

    // nodes, selectors, declarations, fluid sizes, preset variables and classes

    /** A theme context on the default theme, with the user's content (or none). */
    static OriginContext styleContext(String id, String userContent) {
        return originContext(id, DEFAULT_THEME, DEFAULT_THEME, null, userContent, null, null, false, false);
    }

    static final Path STYLE_CASES = Path.of("src/test/resources/style-cases.json");

    /**
     * The style cases of {@code style-cases.json}: selector helpers, {@code to_ruleset}, custom variables, kebab case,
     * the fluid functions, style properties, nodes and the variables and presets stylesheets of constructed documents
     * (with own block types) and of whole theme chains.
     */
    static List<ParityCases.ParityCase> styleCases() throws java.io.IOException, InterruptedException {
        JsonNode all = OracleJson.MAPPER.readTree(STYLE_CASES.toFile());
        ParityCases.Session own = EMPTY.withBlockTypes((ArrayNode) all.path("blockTypes"));
        ParityCases.Session full = ParityCases.Session.of("qwtj-full");
        List<OriginContext> contexts = new ArrayList<>();
        // every own theme, and the default theme with and without a user layout whose wide size cannot be read
        for (String theme : TestThemes.OWN) {
            String template = TestThemes.CHILDREN.contains(theme) ? "qwtj-parent" : theme;
            contexts.add(originContext("style-" + theme, theme, template, null, null, null, null, false, false));
        }
        contexts.add(styleContext("style-default-theme", null));
        contexts.add(styleContext(
                "style-default-theme-wide-unusable",
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,"
                        + "\"settings\":{\"layout\":{\"wideSize\":\"calc(100% - 1px)\"}}}"));
        for (JsonNode c : all.path("contexts")) {
            String theme = c.path("theme").asText();
            contexts.add(originContext(
                    "style-" + c.path("id").asText(),
                    theme,
                    c.path("template").asText(theme),
                    null,
                    c.path("userContent").isTextual() ? c.path("userContent").asText() : null,
                    null,
                    null,
                    false,
                    false));
        }
        // what php's functions read from the site: inputs of the library's side, asked first
        List<ParityCases.ParityCase> first = new ArrayList<>();
        List<ParityCases.Session> sites = List.of(EMPTY, own, full);
        for (int i = 0; i < sites.size(); i++) {
            first.add(
                    new ParityCases.ParityCase("style-site-" + i, "global_settings", NODES.objectNode(), sites.get(i)));
        }
        for (OriginContext c : contexts) {
            first.add(new ParityCases.ParityCase(c.id() + "-supports", "supports_settings", c.args(), c.session()));
        }
        Map<String, ParityCases.Answer> known = ParityCases.run(first);
        Map<ParityCases.Session, JsonNode> site = new HashMap<>();
        for (int i = 0; i < sites.size(); i++) {
            site.put(sites.get(i), known.get("style-site-" + i).value());
        }

        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (JsonNode c : all.path("protected")) {
            ObjectNode in = NODES.objectNode().put("name", c.path("name").asText());
            in.set("args", c.path("args"));
            cases.add(parityCase("style-protected-" + c.path("id").asText(), "protected", in));
        }
        int n = 0;
        for (JsonNode text : all.path("kebab")) {
            cases.add(
                    parityCase("style-kebab-" + n++, "kebab", NODES.objectNode().set("text", text)));
        }
        for (JsonNode c : all.path("fluid")) {
            ParityCases.Session session = c.path("site").asText().equals("qwtj-full") ? full : EMPTY;
            ObjectNode in = NODES.objectNode();
            in.set("preset", c.path("preset"));
            if (c.has("settings")) {
                in.set("settings", c.get("settings"));
            }
            in.set("siteSettings", site.get(session));
            cases.add(new ParityCases.ParityCase("style-fluid-" + c.path("id").asText(), "fluid", in, session));
        }
        for (JsonNode c : all.path("fluidRaw")) {
            ObjectNode in = NODES.objectNode();
            in.set("raw", c.path("raw"));
            in.set("options", c.path("options"));
            cases.add(parityCase("style-fluid-" + c.path("id").asText(), "fluid", in));
        }
        for (JsonNode c : all.path("fluidArgs")) {
            cases.add(parityCase(
                    "style-fluid-" + c.path("id").asText(),
                    "fluid",
                    NODES.objectNode().set("args", c.path("args"))));
        }
        for (JsonNode c : all.path("properties")) {
            ObjectNode in = NODES.objectNode();
            in.set("args", c.path("args"));
            in.set("siteSettings", site.get(EMPTY));
            cases.add(parityCase("style-properties-" + c.path("id").asText(), "properties", in));
        }
        JsonNode docs = all.path("documents");
        for (JsonNode c : all.path("stylesheets")) {
            ObjectNode in = NODES.objectNode();
            in.set("data", docs.path(c.path("doc").asText()));
            if (c.has("origin")) {
                in.set("origin", c.get("origin"));
            }
            in.set("types", c.path("types"));
            if (c.has("origins")) {
                in.set("origins", c.get("origins"));
            }
            in.set("siteSettings", site.get(own));
            cases.add(new ParityCases.ParityCase("style-sheet-" + c.path("id").asText(), "stylesheet", in, own));
        }
        for (JsonNode c : all.path("nodes")) {
            ObjectNode in = NODES.objectNode();
            in.set("data", docs.path(c.path("doc").asText()));
            in.set("includeVariations", c.path("includeVariations"));
            in.set("excludeBlockNodes", c.path("excludeBlockNodes"));
            cases.add(new ParityCases.ParityCase("style-nodes-" + c.path("id").asText(), "nodes", in, own));
        }
        for (OriginContext c : contexts) {
            ObjectNode args = c.args().deepCopy();
            args.set("supportValues", known.get(c.id() + "-supports").value().path("support"));
            args.put("merged", true);
            for (boolean variations : new boolean[] {false, true}) {
                for (boolean exclude : new boolean[] {false, true}) {
                    ObjectNode in =
                            args.deepCopy().put("includeVariations", variations).put("excludeBlockNodes", exclude);
                    cases.add(new ParityCases.ParityCase(
                            c.id() + "-nodes-" + variations + "-" + exclude, "nodes", in, c.session()));
                }
            }
            for (String types : List.of("variables", "presets", "variables presets")) {
                ObjectNode in = args.deepCopy();
                ArrayNode list = in.putArray("types");
                for (String type : types.split(" ")) {
                    list.add(type);
                }
                cases.add(new ParityCases.ParityCase(
                        c.id() + "-sheet-" + types.replace(' ', '-'), "stylesheet", in, c.session()));
            }
        }
        return cases;
    }

    // user data safety: remove_insecure_properties, the global styles kses filter, is_safe_css_declaration

    static final Path USER_DATA_CASES = Path.of("src/test/resources/user-data-cases.json");

    /**
     * The user data cases of {@code user-data-cases.json} and the hostile user styles: {@code insecure} on every
     * document with and without {@code edit_css}, on the empty theme and on the default theme (whose fluid font sizes
     * the font size presets are checked with); {@code safe_decl} on the declaration table; {@code kses_filter} on
     * every content, the hostile user styles' too.
     */
    static List<ParityCases.ParityCase> userDataCases() throws java.io.IOException {
        JsonNode all = OracleJson.MAPPER.readTree(USER_DATA_CASES.toFile());
        ParityCases.Session defaultTheme = ParityCases.Session.of(DEFAULT_THEME);
        List<ObjectNode> documents = new ArrayList<>();
        int n = 0;
        for (JsonNode c : all.path("insecure")) {
            ObjectNode in = NODES.objectNode();
            in.put("id", c.has("id") ? c.get("id").asText() : Integer.toString(n++));
            in.set("data", c.path("data"));
            if (c.has("origin")) {
                in.set("origin", c.get("origin"));
            }
            documents.add(in);
        }
        for (boolean withVersion : new boolean[] {true, false}) {
            for (String origin : List.of("custom", "theme")) {
                ObjectNode in = NODES.objectNode().put("id", "hostile-" + withVersion + "-" + origin);
                in.set("data", InsecurePropertiesTest.hostileUser(withVersion));
                documents.add(in.put("origin", origin));
            }
        }
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (ObjectNode document : documents) {
            for (ParityCases.Session session : List.of(EMPTY, defaultTheme)) {
                for (boolean editCss : new boolean[] {false, true}) {
                    ObjectNode in = document.deepCopy();
                    String id = "user-data-insecure-" + in.remove("id").asText() + "-" + editCss
                            + (session == EMPTY ? "" : "-default-theme");
                    cases.add(new ParityCases.ParityCase(id, "insecure", in.put("editCss", editCss), session));
                }
            }
        }
        n = 0;
        for (JsonNode d : all.path("safeDeclarations")) {
            ObjectNode in = NODES.objectNode();
            in.set("property", d.get(0));
            in.set("value", d.get(1));
            cases.add(parityCase("user-data-safe-" + n++, "safe_decl", in));
        }
        List<String> contents = new ArrayList<>();
        all.path("filter").forEach(c -> contents.add(c.asText()));
        contents.add(InsecurePropertiesTest.hostileContent());
        n = 0;
        for (String content : contents) {
            for (boolean editCss : new boolean[] {false, true}) {
                ObjectNode in = NODES.objectNode().put("content", content).put("editCss", editCss);
                cases.add(parityCase("user-data-filter-" + n + "-" + editCss, "kses_filter", in));
            }
            n++;
        }
        return cases;
    }

    // font faces: wp-fonts-local

    /** The own theme with fonts: a child of {@code qwtj-parent} holding one of the font files its theme.json names. */
    static final String FONTS_THEME = "qwtj-child-fonts";

    /** The functions asked of every theme context. */
    private static final List<String> FONT_FUNCTIONS =
            List.of("font_faces", "fonts_from_theme_json", "variation_font_faces", "fonts_from_variations");

    /**
     * The font cases: every {@code fonts} entry of {@code font-cases.json} printed on the empty theme (and one on a
     * classic theme), every {@code settings} entry read for the own child theme with fonts, and the fonts printed and
     * read for whole theme contexts: own themes (with fonts, without, classic), the default theme, the child theme with
     * each user content of the file and with its own style variation as the user's styles, and the default theme with
     * each of its full style variations as the user's styles.
     */
    static List<ParityCases.ParityCase> fontCases() throws java.io.IOException {
        JsonNode all = FontFacesTest.CASES;
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        all.path("fonts").properties().forEach(e -> {
            ObjectNode in = NODES.objectNode();
            in.set("fonts", e.getValue());
            cases.add(parityCase("fonts-" + e.getKey(), "font_faces", in));
        });
        ObjectNode classic = NODES.objectNode();
        classic.set("fonts", all.path("fonts").path("declaration-order"));
        cases.add(new ParityCases.ParityCase(
                "fonts-classic-given", "font_faces", classic, ParityCases.Session.of("qwtj-classic")));
        ParityCases.Session child = ParityCases.Session.of(FONTS_THEME).withTemplate("qwtj-parent");
        all.path("settings").properties().forEach(e -> {
            ObjectNode in = fontArgs(FONTS_THEME, "qwtj-parent", null);
            in.set("settings", e.getValue());
            cases.add(new ParityCases.ParityCase("fonts-settings-" + e.getKey(), "fonts_from_settings", in, child));
        });
        Map<String, String[]> themes = new LinkedHashMap<>();
        themes.put(FONTS_THEME, new String[] {FONTS_THEME, "qwtj-parent"});
        themes.put("qwtj-child", new String[] {"qwtj-child", "qwtj-parent"});
        for (String theme : List.of("qwtj-parent", "qwtj-full", "qwtj-classic", "qwtj-empty", DEFAULT_THEME)) {
            themes.put(theme, new String[] {theme, theme});
        }
        for (Map.Entry<String, String[]> t : themes.entrySet()) {
            String[] names = t.getValue();
            ParityCases.Session session = names[0].equals(names[1])
                    ? ParityCases.Session.of(names[0])
                    : ParityCases.Session.of(names[0]).withTemplate(names[1]);
            for (String fn : FONT_FUNCTIONS) {
                cases.add(new ParityCases.ParityCase(
                        "fonts-theme-" + t.getKey() + "-" + fn, fn, fontArgs(names[0], names[1], null), session));
            }
        }
        Map<String, String> contents = new LinkedHashMap<>();
        all.path("userContents")
                .properties()
                .forEach(e -> contents.put(e.getKey(), e.getValue().asText()));
        contents.put(
                "own-variation",
                StylesheetParityTest.variationContent(TestThemes.DIR.resolve(FONTS_THEME + "/styles/qw-warm.json")));
        for (Map.Entry<String, String> c : contents.entrySet()) {
            for (String fn : List.of("font_faces", "fonts_from_theme_json")) {
                cases.add(new ParityCases.ParityCase(
                        "fonts-user-" + c.getKey() + "-" + fn,
                        fn,
                        fontArgs(FONTS_THEME, "qwtj-parent", c.getValue()),
                        child.withUserContent(c.getValue())));
            }
        }
        for (Map.Entry<String, String> v : defaultThemeVariations().entrySet()) {
            for (String fn : List.of("font_faces", "fonts_from_theme_json")) {
                cases.add(new ParityCases.ParityCase(
                        "fonts-default-theme-" + v.getKey() + "-" + fn,
                        fn,
                        fontArgs(DEFAULT_THEME, DEFAULT_THEME, v.getValue()),
                        ParityCases.Session.of(DEFAULT_THEME).withUserContent(v.getValue())));
            }
        }
        return cases;
    }

    /** The arguments the library's side reads a theme context from. */
    static ObjectNode fontArgs(String stylesheet, String template, String userContent) {
        return NODES.objectNode()
                .put("stylesheet", stylesheet)
                .put("template", template)
                .put("userContent", userContent);
    }

    /**
     * The default theme's full style variations (the JSON files directly in its {@code styles} folder, by name) as the
     * user's styles, read from the release tree.
     */
    static Map<String, String> defaultThemeVariations() throws java.io.IOException {
        Path styles;
        try {
            styles = GeneratedThemes.dir(DEFAULT_THEME).resolve("styles");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.io.IOException(e);
        }
        Map<String, String> out = new LinkedHashMap<>();
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.list(styles)) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList()) {
                String name = file.getFileName().toString();
                out.put(name.substring(0, name.length() - 5), StylesheetParityTest.variationContent(file));
            }
        }
        return out;
    }

    // generated input

    /** The id prefix of generated cases: {@code gen/<family>-<n>}. */
    static final String GENERATED = "gen/";
    /** At most this many differing generated cases are shrunk, each in at most {@link #SHRINK_ROUNDS} php runs. */
    static final int SHRUNK_CASES = 3;

    static final int SHRINK_ROUNDS = 12;
    /** Generated cases per php process for the families that run on one session. */
    private static final int BATCH = 100;
    /** What the driver answers for a value {@code json_encode} cannot write: {@code INF} inside it. */
    static final String UNENCODABLE = "Inf and NaN cannot be JSON encoded";
    /** The PHP errors WordPress stops with on the shapes the library reads as absent. */
    private static final List<String> PHP_STOPS =
            List.of("TypeError: ", "Error: ", "DivisionByZeroError: ", "ValueError: ", "ArgumentCountError: ");
    /**
     * The generated cases in batches (one run each: one php process per session of the batch), and every input the
     * library's side may read a spacing scale unit from (texts decoded as PHP decodes them).
     */
    record Generated(List<List<ParityCases.ParityCase>> batches, List<JsonNode> inputs) {}

    /**
     * The generated cases, each family seeded {@code lib-wp-theme-json-<family>}: construction (500), decoded theme
     * files (200), merges of two to four origins over WordPress's core origin (500), stylesheets with every type,
     * origin subsets and options (500), {@code remove_insecure_properties} (300), the kses filter (300), font faces
     * (300) and font families read from settings (200, and the 10,000-face family), block custom CSS (500), the
     * selector helpers (400), style variation file sets (100 generated themes, both scopes), whole chains (40
     * generated themes, most with a user document: the global stylesheet, each type and the settings), the user post
     * (20 sessions), and the block type whose selector at each position is each kind of JSON value (66 sessions of
     * their own).
     */
    static Generated generatedCases() throws IOException, InterruptedException {
        JsonNode sheets = OracleJson.MAPPER.readTree(StylesheetParityTest.SHEET_CASES.toFile());
        ParityCases.Session own = EMPTY.withBlockTypes((ArrayNode) sheets.path("blockTypes"))
                .withBlockStyles((ObjectNode) sheets.path("blockStyles"));
        List<String> core = ThemeJsonArbitraries.CORE_BLOCKS;
        List<String> ownBlocks = new ArrayList<>(core);
        sheets.path("blockTypes").forEach(t -> ownBlocks.add(t.path("name").asText()));
        ownBlocks.add("qwtj/unregistered");
        Gen<JsonNode> coreDocs = ThemeJsonArbitraries.themeDocuments(core);
        Gen<JsonNode> ownDocs = ThemeJsonArbitraries.themeDocuments(ownBlocks);
        Gen<JsonNode> coreChaos = ThemeJsonArbitraries.typeChaos(coreDocs);
        Gen<JsonNode> ownChaos = ThemeJsonArbitraries.typeChaos(ownDocs);
        Gen<JsonNode> users = ThemeJsonArbitraries.userDocuments(core);
        Gen<JsonNode> userChaos = ThemeJsonArbitraries.typeChaos(users);
        List<List<ParityCases.ParityCase>> batches = new ArrayList<>();

        List<ParityCases.Session> sessions = List.of(EMPTY, own, STYLES);
        batches(
                batches,
                BATCH,
                family(
                        "construct",
                        "construct",
                        500,
                        r -> {
                            int session = r.nextInt(sessions.size());
                            ObjectNode in = NODES.objectNode().put("session", session);
                            boolean chaos = ThemeJsonArbitraries.chance(r, 40);
                            Gen<JsonNode> docs =
                                    session == 1 ? (chaos ? ownChaos : ownDocs) : (chaos ? coreChaos : coreDocs);
                            in.set("data", docs.next(r));
                            in.put("origin", ThemeJsonArbitraries.pick(r, ThemeJsonArbitraries.ORIGIN_NAMES));
                            return in;
                        },
                        in -> sessions.get(in.remove("session").asInt())));

        Gen<String> texts = ThemeJsonArbitraries.chaosTexts(
                r -> ThemeJsonArbitraries.chance(r, 50) ? coreChaos.next(r) : coreDocs.next(r));
        batches(
                batches,
                BATCH,
                family(
                        "decode-file",
                        "decode_file",
                        200,
                        r -> NODES.objectNode().put("text", texts.next(r)),
                        in -> EMPTY));

        JsonNode coreData = ThemeJsonFiles.decode(Functions.coreText()).data();
        List<String> incoming = List.of("blocks", "theme", "custom");
        batches(
                batches,
                25,
                family(
                        "merge",
                        "merge",
                        500,
                        r -> {
                            ObjectNode in = NODES.objectNode();
                            ArrayNode docs = in.putArray("docs");
                            docs.addObject().put("origin", "default").set("data", coreData);
                            for (int i = 1 + r.nextInt(3); i > 0; i--) {
                                String origin = ThemeJsonArbitraries.pick(r, incoming);
                                Gen<JsonNode> data = ThemeJsonArbitraries.chance(r, 25)
                                        ? (origin.equals("custom") ? userChaos : coreChaos)
                                        : (origin.equals("custom") ? users : coreDocs);
                                docs.addObject().put("origin", origin).set("data", data.next(r));
                            }
                            return in;
                        },
                        in -> EMPTY));

        Gen<ObjectNode> sheetArgs = ThemeJsonArbitraries.stylesheetArgs();
        List<ParityCases.ParityCase> sheetCases = family(
                "stylesheet",
                "sheet",
                500,
                r -> {
                    ObjectNode in = sheetArgs.next(r);
                    in.set("data", (ThemeJsonArbitraries.chance(r, 30) ? ownChaos : ownDocs).next(r));
                    return in;
                },
                in -> own);
        for (int from = 0; from < sheetCases.size(); from += BATCH) {
            String site = GENERATED + "stylesheet-site-" + from / BATCH;
            List<ParityCases.ParityCase> batch = new ArrayList<>();
            batch.add(
                    new ParityCases.ParityCase(site, "global_settings", fontArgs(own.theme(), own.theme(), null), own));
            for (ParityCases.ParityCase c : sheetCases.subList(from, Math.min(sheetCases.size(), from + BATCH))) {
                c.in().put("siteFrom", site);
                batch.add(c);
            }
            batches.add(batch);
        }

        batches(
                batches,
                BATCH,
                family(
                        "insecure",
                        "insecure",
                        300,
                        r -> {
                            ObjectNode in = NODES.objectNode();
                            in.set("data", (ThemeJsonArbitraries.chance(r, 30) ? userChaos : users).next(r));
                            in.put(
                                    "origin",
                                    ThemeJsonArbitraries.pick(r, List.of("custom", "custom", "theme", "default")));
                            return in.put("editCss", ThemeJsonArbitraries.chance(r, 50));
                        },
                        in -> EMPTY));

        Gen<String> contents = ThemeJsonArbitraries.userContents(core);
        batches(
                batches,
                BATCH,
                family(
                        "kses-filter",
                        "kses_filter",
                        300,
                        r -> NODES.objectNode()
                                .put("content", contents.next(r))
                                .put("editCss", ThemeJsonArbitraries.chance(r, 50)),
                        in -> EMPTY));

        Gen<JsonNode> faces = ThemeJsonArbitraries.fontFaces();
        batches(
                batches,
                BATCH,
                family(
                        "font-faces",
                        "font_faces",
                        300,
                        r -> {
                            ObjectNode in = NODES.objectNode();
                            in.set("fonts", faces.next(r));
                            return in;
                        },
                        in -> EMPTY));

        ParityCases.Session child = ParityCases.Session.of(FONTS_THEME).withTemplate("qwtj-parent");
        Gen<JsonNode> families = ThemeJsonArbitraries.fontFamilies();
        batches(
                batches,
                BATCH,
                family(
                        "fonts-from-settings",
                        "fonts_from_settings",
                        200,
                        r -> {
                            ObjectNode in = fontArgs(FONTS_THEME, "qwtj-parent", null);
                            in.set("settings", families.next(r));
                            return in;
                        },
                        in -> child));
        // the 10,000-face family, read from settings and printed from the user's styles
        ObjectNode many = ThemeJsonArbitraries.manyFontFaces();
        ObjectNode manyContent = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        manyContent.set("settings", many);
        String manyText = OracleJson.MAPPER.writeValueAsString(manyContent);
        ObjectNode manyIn = fontArgs(FONTS_THEME, "qwtj-parent", null);
        manyIn.set("settings", many);
        batches.add(List.of(
                new ParityCases.ParityCase(GENERATED + "fonts-many-settings", "fonts_from_settings", manyIn, child),
                new ParityCases.ParityCase(
                        GENERATED + "fonts-many-printed",
                        "font_faces",
                        fontArgs(FONTS_THEME, "qwtj-parent", manyText),
                        child.withUserContent(manyText))));

        Gen<ObjectNode> css = ThemeJsonArbitraries.customCss();
        batches(batches, BATCH, family("customcss", "custom_css", 500, css::next, in -> EMPTY));
        batches(
                batches,
                BATCH,
                family("selectors", "protected", 400, ThemeJsonArbitraries.selectorCalls(), in -> EMPTY));

        List<ParityCases.ParityCase> variations = new ArrayList<>();
        List<Map<String, String>> fileSets = GeneratedCases.sample(
                ThemeJsonArbitraries.variationFileSets(core), "lib-wp-theme-json-variations", 100);
        List<JsonNode> inputs = new ArrayList<>();
        for (int i = 0; i < fileSets.size(); i++) {
            String theme = GeneratedThemes.write("variations-" + i, null, fileSets.get(i));
            fileSets.get(i).values().forEach(text -> inputs.add(decoded(text)));
            ObjectNode in = fontArgs(theme, theme, null);
            for (String scope : List.of("theme", "block")) {
                variations.add(new ParityCases.ParityCase(
                        GENERATED + "variations-" + i + "-" + scope,
                        "variations",
                        in.deepCopy().put("scope", scope),
                        ParityCases.Session.of(theme)));
            }
        }
        batches.add(variations);

        batches.add(chains(inputs));

        List<ParityCases.ParityCase> userContents = new ArrayList<>();
        List<String> stored = GeneratedCases.sample(contents, "lib-wp-theme-json-user-content", 20);
        for (int i = 0; i < stored.size(); i++) {
            userContents.add(new ParityCases.ParityCase(
                    GENERATED + "user-content-" + i,
                    "user_content",
                    NODES.objectNode().put("userContent", stored.get(i)),
                    EMPTY.withUserContent(stored.get(i))));
        }
        batches.add(userContents);

        List<ParityCases.ParityCase> selectors = new ArrayList<>();
        for (String position : ThemeJsonArbitraries.SELECTOR_POSITIONS) {
            for (Map.Entry<String, JsonNode> value : ThemeJsonArbitraries.SELECTOR_VALUES.entrySet()) {
                ParityCases.Session session = EMPTY.withBlockTypes(
                        NODES.arrayNode().add(ThemeJsonArbitraries.blockTypeWith(position, value.getValue())));
                String id = GENERATED + "selectors-" + position + "-" + value.getKey() + "-";
                ObjectNode data = NODES.objectNode();
                data.set("data", ThemeJsonArbitraries.selectorDocument());
                selectors.add(new ParityCases.ParityCase(id + "construct", "construct", data.deepCopy(), session));
                ObjectNode sheet = data.deepCopy();
                sheet.putArray("types").add("variables").add("styles").add("presets");
                selectors.add(new ParityCases.ParityCase(id + "sheet", "sheet", sheet, session));
                ObjectNode withVariations = sheet.deepCopy();
                withVariations.putObject("options").put("include_block_style_variations", true);
                selectors.add(new ParityCases.ParityCase(id + "variations", "sheet", withVariations, session));
            }
        }
        batches.add(selectors);

        for (List<ParityCases.ParityCase> batch : batches) {
            for (ParityCases.ParityCase c : batch) {
                inputs.add(c.in());
                for (String field : List.of("text", "content", "userContent")) {
                    if (c.in().path(field).isTextual()) {
                        inputs.add(decoded(c.in().get(field).textValue()));
                    }
                }
            }
        }
        return new Generated(batches, inputs);
    }

    /**
     * Forty generated themes (some a child of a generated parent, some with style variation files, most with a user
     * document): {@code supports_settings} (whose answer the library's side reads as the theme supports), the global
     * stylesheet, each of its types, and the global settings.
     */
    private static List<ParityCases.ParityCase> chains(List<JsonNode> inputs) throws IOException, InterruptedException {
        List<String> core = ThemeJsonArbitraries.CORE_BLOCKS;
        Gen<JsonNode> docs = ThemeJsonArbitraries.themeDocuments(core);
        Gen<JsonNode> chaos = ThemeJsonArbitraries.typeChaos(docs);
        Gen<String> texts = ThemeJsonArbitraries.chaosTexts(chaos);
        Gen<Map<String, String>> variationFiles = ThemeJsonArbitraries.variationFileSets(core);
        Gen<String> contents = ThemeJsonArbitraries.userContents(core);
        Gen<ObjectNode> specs = r -> {
            ObjectNode spec = NODES.objectNode();
            ObjectNode files = spec.putObject("files");
            int kind = r.nextInt(10);
            if (kind < 7) {
                files.put("theme.json", docs.next(r).toString());
            } else if (kind < 9) {
                files.put("theme.json", texts.next(r));
            }
            if (ThemeJsonArbitraries.chance(r, 30)) {
                variationFiles.next(r).forEach(files::put);
            }
            if (ThemeJsonArbitraries.chance(r, 20)) {
                spec.putObject("parentFiles").put("theme.json", docs.next(r).toString());
            }
            if (ThemeJsonArbitraries.chance(r, 70)) {
                spec.put("userContent", contents.next(r));
            }
            return spec;
        };
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        List<ObjectNode> all = GeneratedCases.sample(specs, "lib-wp-theme-json-chains", 40);
        for (int i = 0; i < all.size(); i++) {
            ObjectNode spec = all.get(i);
            String parent = null;
            if (spec.has("parentFiles")) {
                parent = GeneratedThemes.write("chain-" + i + "-parent", null, texts(spec.get("parentFiles")));
            }
            String theme = GeneratedThemes.write("chain-" + i, parent, texts(spec.get("files")));
            String content = spec.path("userContent").isTextual()
                    ? spec.get("userContent").textValue()
                    : null;
            spec.path("files").forEach(text -> inputs.add(decoded(text.textValue())));
            spec.path("parentFiles").forEach(text -> inputs.add(decoded(text.textValue())));
            ParityCases.Session session = new ParityCases.Session(theme, parent, null, content, null, null, null);
            ObjectNode in = fontArgs(theme, parent == null ? theme : parent, content);
            String id = GENERATED + "chain-" + i;
            ObjectNode sheet = in.deepCopy().put("supportsFrom", id + "-supports");
            cases.add(new ParityCases.ParityCase(id + "-supports", "supports_settings", sheet.deepCopy(), session));
            cases.add(new ParityCases.ParityCase(id + "-default", "global_stylesheet", sheet, session));
            for (String type : StylesheetParityTest.TYPES) {
                ObjectNode typed = sheet.deepCopy();
                typed.putArray("types").add(type);
                cases.add(new ParityCases.ParityCase(id + "-" + type, "global_stylesheet", typed, session));
            }
            cases.add(new ParityCases.ParityCase(id + "-settings", "global_settings", sheet.deepCopy(), session));
        }
        return cases;
    }

    private static Map<String, String> texts(JsonNode files) {
        Map<String, String> out = new LinkedHashMap<>();
        files.properties().forEach(e -> out.put(e.getKey(), e.getValue().textValue()));
        return out;
    }

    /** A text as PHP decodes it (an empty object when it cannot). */
    private static JsonNode decoded(String text) {
        return PhpArrays.decode(text).value().orElse(NODES.objectNode());
    }

    /** {@code count} generated cases of one family; {@code session} names each case's session (and may tidy it). */
    private static List<ParityCases.ParityCase> family(
            String family,
            String fn,
            int count,
            Gen<ObjectNode> inputs,
            java.util.function.Function<ObjectNode, ParityCases.Session> session) {
        List<ObjectNode> sampled = GeneratedCases.sample(inputs, "lib-wp-theme-json-" + family, count);
        List<ParityCases.ParityCase> out = new ArrayList<>();
        for (int i = 0; i < sampled.size(); i++) {
            ObjectNode in = sampled.get(i);
            ParityCases.Session s = session.apply(in);
            out.add(new ParityCases.ParityCase(GENERATED + family + "-" + i, fn, in, s));
        }
        return out;
    }

    private static void batches(
            List<List<ParityCases.ParityCase>> batches, int size, List<ParityCases.ParityCase> cases) {
        for (int from = 0; from < cases.size(); from += size) {
            batches.add(cases.subList(from, Math.min(cases.size(), from + size)));
        }
    }

    /**
     * Runs and compares every generated case, batch by batch. A case where WordPress stops with a PHP error (or whose
     * session's block types it could not read) is compared as aspect {@code d4}, which the skip list excuses: the
     * library reads such shapes as absent and must not throw. Up to {@link #SHRUNK_CASES} differing cases are shrunk.
     * Returns the number of generated cases.
     */
    static int compareGenerated(Generated generated, ParityRun run, PhpSanitizeTitle titles, List<String> throwsSeen)
            throws IOException, InterruptedException {
        long start = System.nanoTime();
        Map<String, ThemeJsonEnvironment> environments = new HashMap<>();
        Map<String, JsonNode> known = new HashMap<>();
        Map<String, ParityCases.ParityCase> byId = new HashMap<>();
        Map<String, Integer> stops = new java.util.TreeMap<>();
        int count = 0;
        for (List<ParityCases.ParityCase> batch : generated.batches()) {
            Map<String, ParityCases.Answer> answers = ParityCases.run(batch);
            for (ParityCases.ParityCase c : batch) {
                if (c.fn().equals("global_settings") || c.fn().equals("supports_settings")) {
                    known.put(c.id(), answers.get(c.id()).value());
                }
            }
            for (ParityCases.ParityCase c : batch) {
                count++;
                byId.put(c.id(), c);
                run.generated(c.id(), c.in().toString());
                JsonNode wordpress = answers.get(c.id()).value();
                String stop = ParityCases.blocksStopped(c.session()).orElseGet(() -> phpStop(wordpress));
                String ours = ours(c, environment(c.session(), titles, environments), known, throwsSeen);
                if (stop != null) {
                    stops.merge(c.fn() + ": " + stop, 1, Integer::sum);
                    run.compare(c.id(), "d4", Functions.comparable(wordpress), ours);
                } else {
                    run.compare(c.id(), c.fn(), Functions.comparable(wordpress), ours);
                }
            }
        }
        for (String id : run.failedGeneratedCases().stream().limit(SHRUNK_CASES).toList()) {
            ParityCases.ParityCase c = byId.get(id);
            String field = shrinkField(c.fn());
            if (field != null) {
                String text =
                        field.isEmpty() ? c.in().toString() : c.in().get(field).textValue();
                run.shrunk(
                        id,
                        DeltaShrinker.shrink(
                                text,
                                candidates -> stillDiffer(c, field, candidates, titles, environments, known),
                                SHRINK_ROUNDS));
            }
        }
        System.out.println("lib-wp-theme-json generated: " + count + " cases in "
                + generated.batches().size()
                + " runs, " + (System.nanoTime() - start) / 1_000_000_000L + " s; WordPress stopped with a PHP"
                + " error (read as absent) on "
                + stops.values().stream().mapToInt(Integer::intValue).sum());
        stops.forEach((stop, n) -> System.out.println("  " + n + " x " + stop));
        return count;
    }

    /** The PHP error WordPress stopped with on a shape, or null when it answered (or a driver error). */
    static String phpStop(JsonNode wordpress) {
        if (!wordpress.isObject() || !wordpress.path(ParityCases.THROWABLE).isTextual()) {
            return null;
        }
        String text = wordpress.get(ParityCases.THROWABLE).textValue();
        return PHP_STOPS.stream().anyMatch(text::startsWith) ? text : null;
    }

    /** The library's environment of a session, shared by every session php gave the same block types and registry. */
    private static ThemeJsonEnvironment environment(
            ParityCases.Session session, PhpSanitizeTitle titles, Map<String, ThemeJsonEnvironment> environments)
            throws IOException, InterruptedException {
        if (ParityCases.blocksStopped(session).isPresent()) {
            // WordPress could not list them: the library reads the session's own block types as given
            List<BlockTypeData> types = new ArrayList<>();
            session.blockTypes()
                    .forEach(t -> types.add(new BlockTypeData(
                            t.path("name").asText(), t.get("selectors"), t.get("supports"), List.of())));
            return ThemeJsonEnvironment.of(types, titles).withLimits(UserDataLimits.none());
        }
        String key = ParityCases.blocks(session).toString();
        ThemeJsonEnvironment environment = environments.get(key);
        if (environment == null) {
            environment = ParityCases.environment(session, titles).withLimits(UserDataLimits.none());
            environments.put(key, environment);
        }
        return environment;
    }

    /**
     * The library's answer as a comparable text: with the site settings and theme supports php reported for the case's
     * batch; a value holding {@code INF} as the driver answers what {@code json_encode} cannot write; an exception as
     * a difference (recorded in {@code throwsSeen}, which the run asserts empty whatever the skip list says).
     */
    private static String ours(
            ParityCases.ParityCase c,
            ThemeJsonEnvironment environment,
            Map<String, JsonNode> known,
            List<String> throwsSeen) {
        ObjectNode in = c.in().deepCopy();
        if (in.has("siteFrom")) {
            in.set("siteSettings", known.get(in.get("siteFrom").asText()));
        }
        if (in.has("supportsFrom")) {
            in.set("supportValues", known.get(in.get("supportsFrom").asText()).path("support"));
        }
        try {
            JsonNode value = Functions.ours(c.fn(), in, environment);
            return finite(value)
                    ? Functions.comparable(value)
                    : Functions.comparable(NODES.objectNode().put("__unencodable", UNENCODABLE));
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + " (" + c.fn() + "): " + e);
            return "threw " + e;
        }
    }

    private static boolean finite(JsonNode value) {
        java.util.Deque<JsonNode> work = new java.util.ArrayDeque<>();
        work.push(value);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isFloatingPointNumber() && !Double.isFinite(node.doubleValue())) {
                return false;
            }
            node.elements().forEachRemaining(work::push);
        }
        return true;
    }

    /** The input field a family's shrinker cuts ({@code ""}: the whole input), or null for one it does not shrink. */
    private static String shrinkField(String fn) {
        return switch (fn) {
            case "decode_file" -> "text";
            case "kses_filter" -> "content";
            case "construct",
                    "merge",
                    "sheet",
                    "insecure",
                    "font_faces",
                    "fonts_from_settings",
                    "custom_css",
                    "protected" -> "";
            default -> null;
        };
    }

    private static int shrinkRuns;

    /**
     * The input a shrinking candidate stands for: the case's input with {@code field} replaced, or (for the whole
     * input) the candidate when it is one JSON object and nothing after it; {@code null} otherwise.
     */
    static ObjectNode shrinkInput(ObjectNode original, String field, String candidate) {
        if (!field.isEmpty()) {
            return original.deepCopy().put(field, candidate);
        }
        try {
            JsonNode parsed = OracleJson.MAPPER
                    .reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(candidate);
            return parsed instanceof ObjectNode object ? object : null;
        } catch (IOException e) {
            return null;
        }
    }

    @Test
    void shrunkInputsAreWholeJsonObjects() {
        ObjectNode original = NODES.objectNode().put("text", "x");
        assertThat(shrinkInput(original, "", "{\"a\":1}")).hasToString("{\"a\":1}");
        assertThat(shrinkInput(original, "", "{\"a\":1}\"siteFrom\":\"gen/x")).isNull();
        assertThat(shrinkInput(original, "", "{\"a\":1}}")).isNull();
        assertThat(shrinkInput(original, "", "[1]")).isNull();
        assertThat(shrinkInput(original, "", "{\"a\":")).isNull();
        assertThat(shrinkInput(original, "text", "y")).hasToString("{\"text\":\"y\"}");
    }

    /** One php run for a shrinking round: which candidates still differ from WordPress the way a library bug does. */
    private static List<Boolean> stillDiffer(
            ParityCases.ParityCase c,
            String field,
            List<String> candidates,
            PhpSanitizeTitle titles,
            Map<String, ThemeJsonEnvironment> environments,
            Map<String, JsonNode> known) {
        List<Boolean> out = new ArrayList<>();
        List<ParityCases.ParityCase> tries = new ArrayList<>();
        List<Integer> index = new ArrayList<>();
        int round = ++shrinkRuns;
        for (int i = 0; i < candidates.size(); i++) {
            out.add(false);
            ObjectNode in = shrinkInput(c.in(), field, candidates.get(i));
            if (in != null) {
                tries.add(new ParityCases.ParityCase(c.id() + "/shrink-" + round + "-" + i, c.fn(), in, c.session()));
                index.add(i);
            }
        }
        try {
            Map<String, ParityCases.Answer> answers = ParityCases.run(tries);
            ThemeJsonEnvironment environment = environment(c.session(), titles, environments);
            for (int t = 0; t < tries.size(); t++) {
                JsonNode wordpress = answers.get(tries.get(t).id()).value();
                if (phpStop(wordpress) == null) {
                    String ours = ours(tries.get(t), environment, known, new ArrayList<>());
                    out.set(index.get(t), !ours.equals(Functions.comparable(wordpress)));
                }
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return out;
    }

    /** Every skip entry names a difference the README lists (D5 was retired unused), never an open gap or finding. */
    @Test
    void skipEntriesNameReadmeDifferences() throws IOException {
        List<String> labels = new ArrayList<>();
        for (String line : java.nio.file.Files.readAllLines(SKIPS)) {
            String entry = line.strip();
            if (!entry.isEmpty() && !entry.startsWith("#")) {
                String[] parts = entry.split("\\s+", 4);
                assertThat(parts).as(line).hasSize(4);
                assertThat(parts[2]).as(line).isIn("D1", "D2", "D3", "D4", "D6", "D7");
                labels.add(parts[2]);
            }
        }
        assertThat(labels).isNotEmpty();
    }
}
