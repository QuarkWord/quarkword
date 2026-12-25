package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Construction: the schema filter, shared block style variations, {@code appearanceTools}, presets keyed by origin and
 * undecodable files. The expected values are WordPress's answers for the same input; the blocks are QuarkWord's own
 * block types carrying the names the input uses.
 */
class SanitizerTest {

    /** A document touching every part of the schema filter. */
    static final String SANITIZE_INPUT = """
            {"version": 3, "bogus": 1, "title": "T", "slug": "s", "description": "d", "blockTypes": ["core/group"],
             "patterns": ["a"],
             "settings": {
               "lightbox": {"enabled": "no", "allowEditing": true}, "blockVisibility": {"allowEditing": 1},
               "color": {"palette": [], "gradients": {"theme": [{"slug": "g"}]}, "bogus": 1,
                 "custom": "string-not-bool"},
               "custom": {"any": {"thing": [1, 2]}}, "spacing": {"units": ["px", {"x": 1}], "blockGap": "str"},
               "typography": {"fontFamilies": [{"slug": "f", "fontFamily": "F", "bogus": 1,
                 "fontFace": [{"src": "x", "bogus": 2}]}]},
               "blocks": {"core/group": {"viewport": {"mobile": "1px"}, "blockVisibility": {"allowEditing": false},
                 "color": {"text": false}}, "core/nope": {"color": {"text": true}}},
               "viewport": {"mobile": " 30em ", "tablet": "bogus"}},
             "styles": {
               "color": {"text": "var:preset|color|a-b", "background": {"ref": "x"}, "gradient": "var:custom|x|y"},
               "bogus": 1, "spacing": {"margin": {"top": "var:preset|spacing|40"}},
               "elements": {"link": {":hover": {"color": {"text": "x"}}, ":nope": 1,
                 "@mobile": {"color": {"text": "m"}}},
                 "h7": {"color": {"text": "x"}}, "h1": {":hover": {"color": {"text": "x"}}}},
               "blocks": {
                 "core/button": {":hover": {"color": {"text": "h"}}, ":focus-within": {"color": {"text": "no"}},
                   "variations": {"outline": {"color": {"text": "o"}}, "nope": {"color": {"text": "n"}}}},
                 "core/navigation-link": {"-current": {"color": {"text": "c"}, ":hover": {"color": {"text": "ch"}}}},
                 "core/nope": {"color": {"text": "x"}},
                 "core/group": {"css": "a", "elements": {"link": {"color": {"text": "l"}}}}},
               "variations": {"outline": {"color": {"background": "shared"}},
                 "unknown-var": {"color": {"text": "u"}}}}}
            """;

    /** WordPress's raw data for {@link #SANITIZE_INPUT} with the theme origin. */
    static final String SANITIZED_THEME = """
            {"version": 3, "title": "T", "slug": "s", "description": "d", "blockTypes": ["core/group"],
             "patterns": ["a"],
             "settings": {
               "lightbox": {"allowEditing": true},
               "color": {"palette": {"theme": []}, "gradients": {"theme": [{"slug": "g"}]},
                 "custom": "string-not-bool"},
               "custom": {"any": {"thing": [1, 2]}}, "spacing": {"units": ["px", {"x": 1}], "blockGap": "str"},
               "typography": {"fontFamilies": {"theme": [{"slug": "f", "fontFamily": "F",
                 "fontFace": [{"src": "x"}]}]}},
               "blocks": {"core/group": {"color": {"text": false}}},
               "viewport": {"mobile": "30em"}},
             "styles": {
               "color": {"text": "var(--wp--preset--color--a-b)", "background": {"ref": "x"},
                 "gradient": "var(--wp--custom--x--y)"},
               "spacing": {"margin": {"top": "var(--wp--preset--spacing--40)"}},
               "elements": {"link": {":hover": {"color": {"text": "x"}}, "@mobile": {"color": {"text": "m"}}}},
               "blocks": {
                 "core/button": {":hover": {"color": {"text": "h"}},
                   "variations": {"outline": {"color": {"background": "shared", "text": "o"}}}},
                 "core/navigation-link": {"-current": {"color": {"text": "c"}, ":hover": {"color": {"text": "ch"}}}},
                 "core/group": {"css": "a", "elements": {"link": {"color": {"text": "l"}}}},
                 "core/tag-cloud": {"variations": {"outline": {"color": {"background": "shared"}}}}}}}
            """;

    /** Every input of these tests, by name: each is also a parity case. */
    static final java.util.Map<String, String> INPUTS = new java.util.LinkedHashMap<>();

    private static String input(String text) {
        INPUTS.put("sanitize-" + (INPUTS.size() + 1), text);
        return text;
    }

    static final String SANITIZE = input(SANITIZE_INPUT);

    static final String TOP_LEVEL =
            input("{\"version\": 3, \"bogus\": 1, \"title\": \"T\", \"templateParts\": [{\"name\": \"h\"}],"
                    + " \"customTemplates\": \"v\", \"0\": \"x\", \"patterns\": \"p\"}");

    static final String ANY_LEAVES =
            input("{\"version\": 3, \"settings\": {\"spacing\": {\"units\": [\"px\", {\"x\": 1}]},"
                    + " \"custom\": {\"a\": [1, {\"b\": null}]}}, \"styles\": {\"shadow\": {\"x\": [1]}}}");

    static final String BOOLEAN_LEAVES =
            input("{\"version\": 3, \"settings\": {\"lightbox\": {\"enabled\": \"no\", \"allowEditing\": true},"
                    + " \"blockVisibility\": {\"allowEditing\": 1}}}");

    static final String BOOLEAN_LEAVES_IN_BLOCKS =
            input("{\"version\": 3, \"settings\": {\"lightbox\": {\"enabled\": false},"
                    + " \"blocks\": {\"core/image\": {\"lightbox\": {\"enabled\": [true]}}}}}");

    static final String UNREGISTERED_BLOCKS =
            input("{\"version\": 3, \"settings\": {\"blocks\": {\"core/nope\": {\"color\": {\"text\": true}}}},"
                    + " \"styles\": {\"blocks\": {\"core/nope\": {\"color\": {\"text\": \"x\"}},"
                    + " \"core/group\": {\"color\": {\"text\": \"g\"}}}}}");

    static final String ELEMENT_KEYS =
            input("{\"version\": 3, \"styles\": {\"elements\": {\"link\": {\":hover\": {\"color\": {\"text\":"
                    + " \"x\"}}, \":nope\": {\"color\": {}}, \"@mobile\": {\"color\": {\"text\": \"m\"},"
                    + " \":hover\": {\"color\": {\"text\": \"n\"}}}, \"@desktop\": {\"color\": {\"text\": \"d\"}}},"
                    + " \"h7\": {\"color\": {\"text\": \"x\"}}, \"h1\": {\":hover\": {\"color\": {\"text\": \"x\"}},"
                    + " \"@tablet\": {\"color\": {\"text\": \"t\"}}}}}}");

    static final String BLOCK_KEYS =
            input("{\"version\": 3, \"styles\": {\"blocks\": {\"core/button\": {\":hover\": {\"color\":"
                    + " {\"text\": \"h\"}}, \":focus-within\": {\"color\": {\"text\": \"no\"}}, \"-current\":"
                    + " {\"color\": {\"text\": \"c\"}}, \"@mobile\": {\":hover\": {\"color\": {\"text\": \"m\"}},"
                    + " \"-current\": {\"color\": {}}}}, \"core/navigation-link\": {\"-current\": {\"color\":"
                    + " {\"text\": \"c\"}, \":hover\": {\"color\": {\"text\": \"ch\"}}, \"@mobile\": {\"color\":"
                    + " {\"text\": \"x\"}}}}, \"core/group\": {\":hover\": {\"color\": {\"text\": \"g\"}}}}}}");

    static final String VARIABLES =
            input("{\"version\": 3, \"title\": \"var:x\", \"settings\": {\"custom\": {\"a\": \"var:preset|color|x\","
                    + " \"b\": [\"var:x|y\", {\"c\": \"var:\"}], \"var:k\": \"VAR:x\", \"d\": \" var:x\","
                    + " \"e\": \"var:a||b|\"}}, \"styles\": {\"color\": {\"text\": \"var:preset|color|a-b\","
                    + " \"gradient\": \"var:custom|x|y\"}}}");

    static final String NON_ARRAY_TREES = input("{\"version\": 3, \"settings\": \"x\", \"styles\": []}");

    static final String NON_ARRAY_GROUPS =
            input("{\"version\": 3, \"settings\": {\"color\": \"x\", \"border\": {\"bogus\": 1}}}");

    static final String LIST_GROUPS = input("{\"version\": 3, \"settings\": {\"color\": [1, 2], \"spacing\": {},"
            + " \"blocks\": [{\"color\": {\"text\": true}}]}}");

    static final String SHARED_VARIATIONS =
            input("{\"version\": 3, \"styles\": {\"variations\": {\"outline\": {\"color\": {\"background\":"
                    + " \"shared\", \"text\": \"T\"}, \"border\": {\"width\": \"1px\"}}, \"nope\": {\"color\":"
                    + " {\"text\": \"x\"}}}, \"blocks\": {\"core/button\": {\"variations\": {\"outline\":"
                    + " {\"color\": {\"text\": \"B\"}, \"spacing\": {\"padding\": \"1px\"}}}}}}}");

    static final String APPEARANCE_TOOLS =
            input("{\"version\": 3, \"settings\": {\"appearanceTools\": true, \"border\": {\"color\": false},"
                    + " \"blocks\": {\"core/group\": {\"appearanceTools\": true}}}}");

    static final String APPEARANCE_TOOLS_NOT_TRUE =
            input("{\"version\": 3, \"settings\": {\"appearanceTools\": 1, \"blocks\": {\"core/group\":"
                    + " {\"appearanceTools\": \"true\"}}}}");

    static final String APPEARANCE_TOOLS_PRESENT =
            input("{\"version\": 3, \"settings\": {\"appearanceTools\": true, \"border\": {\"color\": \"unset\","
                    + " \"radius\": null}}}");

    static final String FLAT_PRESETS =
            input("{\"version\": 3, \"settings\": {\"color\": {\"palette\": [], \"gradients\": \"abc\","
                    + " \"duotone\": 0}, \"typography\": {\"fontSizes\": [{\"slug\": \"a\"}]},"
                    + " \"blocks\": {\"core/group\": {\"spacing\": {\"spacingSizes\": {}}}}}}");

    static final String DEFAULT_ORIGIN_PRESETS =
            input("{\"version\": 3, \"settings\": {\"color\": {\"palette\": [{\"slug\": \"a\"}]}}}");

    static final String KEYED_PRESETS =
            input("{\"version\": 3, \"settings\": {\"color\": {\"palette\": {\"theme\": [{\"slug\": \"k\"}],"
                    + " \"zz\": 1}, \"gradients\": [null, {\"slug\": \"b\"}], \"duotone\": 5},"
                    + " \"shadow\": {\"presets\": {\"1\": {\"slug\": \"c\"}}}, \"border\": {\"radiusSizes\": null}}}");

    static final String UNKNOWN_NAMES =
            input("{\"version\": 3, \"zz\": 1, \"settings\": {\"zz\": 1, \"color\": {\"zz\": true, \"text\":"
                    + " true}}, \"styles\": {\"zz\": 1, \"elements\": {\"zz\": {\"color\": {\"text\": \"x\"}}},"
                    + " \"blocks\": {\"qw/unregistered\": {\"color\": {\"text\": \"x\"}}}, \"color\": {\"zz\":"
                    + " \"x\", \"text\": \"t\"}}}");

    static final String VARIATION_VIEWPORT_EARLIER_BLOCK = input("{\"version\": 3, \"styles\": {\"blocks\":"
            + " {\"core/button\": {\"variations\": {\"outline\": {\"color\": {\"text\": \"b\"}}}},"
            + " \"core/tag-cloud\": {\"variations\": {\"outline\": {\"@mobile\": {\"blocks\": {\"core/button\":"
            + " {\"variations\": {\"outline\": {\"color\": {\"text\": \"n\"}}}}}}}}}}}}");

    static final String VARIATION_VIEWPORT_LATER_BLOCK = input("{\"version\": 3, \"styles\": {\"blocks\":"
            + " {\"core/tag-cloud\": {\"variations\": {\"outline\": {\"color\": {\"text\": \"t\"}}}},"
            + " \"core/button\": {\"variations\": {\"outline\": {\"@mobile\": {\"blocks\": {\"core/tag-cloud\":"
            + " {\"variations\": {\"outline\": {\"color\": {\"text\": \"n\"}}}}}}}}}}}}");

    static final String VARIATION_VIEWPORT_WITHOUT_OWN_NAMES = input("{\"version\": 3, \"styles\": {\"blocks\":"
            + " {\"core/tag-cloud\": {\"variations\": {\"outline\": {\"@mobile\": {\"blocks\": {\"core/button\":"
            + " {\"variations\": {\"outline\": {\"color\": {\"text\": \"n\"}}}}}}}}}}}}");

    /** QuarkWord's own block types with the names the input uses, as a parity session registers core ones. */
    static ThemeJsonEnvironment environment() {
        return ThemeJsonEnvironment.of(
                List.of(
                        new BlockTypeData("core/group", null, null, List.of()),
                        new BlockTypeData("core/button", null, null, List.of("fill", "outline")),
                        new BlockTypeData("core/navigation-link", null, null, List.of()),
                        new BlockTypeData("core/image", null, null, List.of()),
                        new BlockTypeData("core/tag-cloud", null, null, List.of("outline"))),
                PhpSanitizeTitle.ascii());
    }

    static JsonNode json(String text) {
        try {
            return OracleJson.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonNode construct(String data, Origin origin) {
        return environment().create(json(data), origin).rawData();
    }

    private static String raw(String data) {
        return Functions.comparable(construct(data, Origin.THEME));
    }

    private static String expected(String data) {
        return Functions.comparable(json(data));
    }

    @Test
    void sanitisedDocumentMatchesWordPress() {
        assertThat(raw(SANITIZE_INPUT)).isEqualTo(expected(SANITIZED_THEME));
        JsonNode custom = construct(SANITIZE_INPUT, Origin.CUSTOM);
        assertThat(Functions.comparable(custom.path("settings").path("color")))
                .isEqualTo(expected("{\"palette\": {\"custom\": []}, \"gradients\": {\"theme\": [{\"slug\": \"g\"}]},"
                        + " \"custom\": \"string-not-bool\"}"));
        assertThat(custom.path("settings")
                        .path("typography")
                        .path("fontFamilies")
                        .has("custom"))
                .isTrue();
    }

    @Test
    void ha18TopLevelKeys() {
        assertThat(raw(TOP_LEVEL))
                .isEqualTo(expected("{\"version\": 3, \"title\": \"T\", \"templateParts\": [{\"name\": \"h\"}],"
                        + " \"customTemplates\": \"v\", \"patterns\": \"p\"}"));
    }

    @Test
    void ha18SchemaNullLeafKeepsAnything() {
        assertThat(raw(ANY_LEAVES))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"spacing\": {\"units\": [\"px\", {\"x\": 1}]},"
                        + " \"custom\": {\"a\": [1, {\"b\": null}]}}, \"styles\": {\"shadow\": {\"x\": [1]}}}"));
    }

    @Test
    void ha18BooleanLeavesKeepBooleansOnly() {
        assertThat(raw(BOOLEAN_LEAVES))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"lightbox\": {\"allowEditing\": true}}}"));
        assertThat(raw(BOOLEAN_LEAVES_IN_BLOCKS))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"lightbox\": {\"enabled\": false}}}"));
    }

    @Test
    void ha18UnregisteredBlocksVanish() {
        assertThat(raw(UNREGISTERED_BLOCKS))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"blocks\": {\"core/group\":"
                        + " {\"color\": {\"text\": \"g\"}}}}}"));
    }

    @Test
    void ha18ElementPseudoAndViewportKeys() {
        assertThat(raw(ELEMENT_KEYS))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"elements\": {\"link\": {\":hover\": {\"color\":"
                        + " {\"text\": \"x\"}}, \"@mobile\": {\"color\": {\"text\": \"m\"}}},"
                        + " \"h1\": {\"@tablet\": {\"color\": {\"text\": \"t\"}}}}}}"));
    }

    @Test
    void ha18BlockPseudoAndStates() {
        assertThat(raw(BLOCK_KEYS))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"blocks\": {\"core/button\": {\":hover\":"
                        + " {\"color\": {\"text\": \"h\"}}, \"@mobile\": {\":hover\": {\"color\": {\"text\": \"m\"}}}},"
                        + " \"core/navigation-link\": {\"-current\": {\"color\": {\"text\": \"c\"}, \":hover\":"
                        + " {\"color\": {\"text\": \"ch\"}}}}}}}"));
    }

    @Test
    void ha18VarStringsRewritten() {
        assertThat(raw(VARIABLES))
                .isEqualTo(expected("{\"version\": 3, \"title\": \"var:x\", \"settings\": {\"custom\": {\"a\":"
                        + " \"var(--wp--preset--color--x)\", \"b\": [\"var(--wp--x--y)\", {\"c\": \"var(--wp--)\"}],"
                        + " \"var:k\": \"VAR:x\", \"d\": \" var:x\", \"e\": \"var(--wp--a----b--)\"}},"
                        + " \"styles\": {\"color\": {\"text\": \"var(--wp--preset--color--a-b)\","
                        + " \"gradient\": \"var(--wp--custom--x--y)\"}}}"));
    }

    @Test
    void ha18NonArraySettingsDropped() {
        assertThat(raw(NON_ARRAY_TREES)).isEqualTo(expected("{\"version\": 3}"));
        assertThat(raw(NON_ARRAY_GROUPS)).isEqualTo(expected("{\"version\": 3}"));
        // a list or an empty array under a schema group is kept as it is
        assertThat(raw(LIST_GROUPS))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"color\": [1, 2], \"spacing\": [],"
                        + " \"blocks\": [{\"color\": {\"text\": true}}]}}"));
    }

    @Test
    void ha19SharedVariationsCopiedToRegisteredStyles() {
        assertThat(raw(SHARED_VARIATIONS))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"blocks\": {\"core/button\": {\"variations\":"
                        + " {\"outline\": {\"color\": {\"background\": \"shared\", \"text\": \"B\"}, \"border\":"
                        + " {\"width\": \"1px\"}, \"spacing\": {\"padding\": \"1px\"}}}}, \"core/tag-cloud\":"
                        + " {\"variations\": {\"outline\": {\"color\": {\"background\": \"shared\", \"text\": \"T\"},"
                        + " \"border\": {\"width\": \"1px\"}}}}}}}"));
    }

    @Test
    void ha19RegistryStylesReceiveSharedVariations() {
        ThemeJsonEnvironment registry =
                environment().withRegisteredStyles(java.util.Map.of("core/group", List.of("qa")));
        JsonNode raw = registry.create(
                        json("{\"version\": 3, \"styles\": {\"variations\": {\"qa\": {\"color\":"
                                + " {\"text\": \"a\"}}}}}"),
                        Origin.THEME)
                .rawData();
        assertThat(Functions.comparable(raw))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"blocks\": {\"core/group\": {\"variations\":"
                        + " {\"qa\": {\"color\": {\"text\": \"a\"}}}}}}}"));
    }

    @Test
    void ha20AppearanceToolsKeepsExplicitFalse() {
        String allOn = "\"background\": {\"backgroundImage\": true, \"backgroundSize\": true, \"gradient\": true},"
                + " \"border\": {\"color\": true, \"radius\": true, \"style\": true, \"width\": true},"
                + " \"color\": {\"link\": true, \"heading\": true, \"button\": true, \"caption\": true},"
                + " \"dimensions\": {\"aspectRatio\": true, \"height\": true, \"minHeight\": true, \"minWidth\": true,"
                + " \"width\": true}, \"position\": {\"sticky\": true}, \"spacing\": {\"blockGap\": true,"
                + " \"margin\": true, \"padding\": true}, \"typography\": {\"lineHeight\": true,"
                + " \"textColumns\": true}";
        String rest = allOn.substring(allOn.indexOf("\"color\": {\"link\""));
        assertThat(raw(APPEARANCE_TOOLS))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"border\": {\"color\": false, \"radius\": true,"
                        + " \"style\": true, \"width\": true}, \"blocks\": {\"core/group\": {" + allOn + "}},"
                        + " \"background\": {\"backgroundImage\": true, \"backgroundSize\": true, \"gradient\": true}, "
                        + rest + "}}"));
        // only the boolean true turns them on; a present null or "unset" stays
        assertThat(raw(APPEARANCE_TOOLS_NOT_TRUE))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"appearanceTools\": 1, \"blocks\":"
                        + " {\"core/group\": {\"appearanceTools\": \"true\"}}}}"));
        JsonNode kept = construct(APPEARANCE_TOOLS_PRESENT, Origin.THEME);
        assertThat(Functions.comparable(kept.path("settings").path("border")))
                .isEqualTo(expected("{\"color\": \"unset\", \"radius\": null, \"style\": true, \"width\": true}"));
    }

    @Test
    void ha21FlatPresetsKeyedByOrigin() {
        assertThat(raw(FLAT_PRESETS))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"color\": {\"palette\": {\"theme\": []},"
                        + " \"gradients\": {\"theme\": \"abc\"}, \"duotone\": {\"theme\": 0}}, \"typography\":"
                        + " {\"fontSizes\": {\"theme\": [{\"slug\": \"a\"}]}}, \"blocks\": {\"core/group\":"
                        + " {\"spacing\": {\"spacingSizes\": {\"theme\": []}}}}}}"));
        assertThat(Functions.comparable(construct(DEFAULT_ORIGIN_PRESETS, Origin.DEFAULT)))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"color\": {\"palette\":"
                        + " {\"default\": [{\"slug\": \"a\"}]}}}}"));
    }

    @Test
    void ha21KeyedPresetsKept() {
        assertThat(raw(KEYED_PRESETS))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"color\": {\"palette\": {\"theme\": [{\"slug\":"
                        + " \"k\"}], \"zz\": 1}, \"gradients\": [null, {\"slug\":"
                        + " \"b\"}], \"duotone\": 5},"
                        + " \"shadow\": {\"presets\": {\"1\": {\"slug\": \"c\"}}},"
                        + " \"border\": {\"radiusSizes\": null}}}"));
    }

    @Test
    void ha72UnknownNamesVanish() {
        assertThat(raw(UNKNOWN_NAMES))
                .isEqualTo(expected("{\"version\": 3, \"settings\": {\"color\": {\"text\": true}}, \"styles\":"
                        + " {\"color\": {\"text\": \"t\"}}}"));
    }

    @Test
    void ha73UndecodableFilesAreEmptyDocuments() {
        assertThat(ThemeJsonFiles.decode("{\"version\":3, \"settings\": {").warnings())
                .containsExactly("Syntax error");
        assertThat(ThemeJsonFiles.decode("[".repeat(512) + "]".repeat(512)).warnings())
                .containsExactly("Maximum stack depth exceeded");
        assertThat(ThemeJsonFiles.decode("{\"a\":\"\\ud800\"}").warnings())
                .containsExactly("Single unpaired UTF-16 surrogate in unicode escape");
        for (String text : List.of("{\"version\":3, \"settings\": {", "[1,2,3]", "null", "\"x\"", "5")) {
            assertThat(Functions.comparable(ThemeJsonFiles.decode(text).data()))
                    .as(text)
                    .isEqualTo("{\"version\":3}");
        }
        assertThat(ThemeJsonFiles.decode("[1,2,3]").warnings()).isEmpty();
        assertThat(Functions.comparable(
                        ThemeJsonFiles.decode("{\"version\":1,\"x\":2}").data()))
                .isEqualTo("{\"version\":1,\"x\":2}");
    }

    @Test
    void constructionNeverChangesItsInput() {
        JsonNode input = json(SANITIZE_INPUT);
        String before = input.toString();
        environment().create(input, Origin.THEME);
        assertThat(input.toString()).isEqualTo(before);
        ThemeJson document = environment().create(input, Origin.THEME);
        ((com.fasterxml.jackson.databind.node.ObjectNode) document.rawData()).put("version", 9);
        assertThat(document.rawData().path("version").intValue()).isEqualTo(3);
    }

    @Test
    void ha18VariationViewportBlocksFollowRegistrationOrder() {
        // a block registered earlier keeps the variations the document gives it, inside a later block's variation
        assertThat(raw(VARIATION_VIEWPORT_EARLIER_BLOCK)).isEqualTo(expected(VARIATION_VIEWPORT_EARLIER_BLOCK));
        // a block registered later has no variations there yet
        assertThat(raw(VARIATION_VIEWPORT_LATER_BLOCK))
                .isEqualTo(expected("{\"version\": 3, \"styles\": {\"blocks\": {\"core/tag-cloud\": {\"variations\":"
                        + " {\"outline\": {\"color\": {\"text\": \"t\"}}}}}}}"));
        // only the names the document gives the earlier block count
        assertThat(raw(VARIATION_VIEWPORT_WITHOUT_OWN_NAMES)).isEqualTo(expected("{\"version\": 3}"));
    }
}
