package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * Compares the library with WordPress 7.1.3 booted from the pinned release (one php process per session, see
 * {@link ParityCases}) on QuarkWord's own input. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ThemeJsonParityTest {

    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /** Raised to the green run's count once the generated cases exist. */
    static final int MIN_COMPARISONS = 1;

    static final ParityCases.Session EMPTY = ParityCases.Session.of("qwtj-empty");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    void matchesWordPress() throws Exception {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        cases.addAll(decodeCases());
        cases.addAll(numberCases());
        cases.addAll(migrationCases());

        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJsonEnvironment environment = ParityCases.environment(EMPTY, PhpSanitizeTitle.ascii());
        ParityRun run = new ParityRun("lib-wp-theme-json", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        for (ParityCases.ParityCase c : cases) {
            JsonNode wordpress = answers.get(c.id()).value();
            String ours;
            try {
                ours = Functions.comparable(Functions.ours(c.fn(), c.in(), environment));
            } catch (RuntimeException e) {
                throwsSeen.add(c.id() + ": " + e);
                ours = "threw " + e;
            }
            run.compare(c.id(), c.fn(), Functions.comparable(wordpress), ours);
        }
        System.out.println("lib-wp-theme-json parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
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
}
