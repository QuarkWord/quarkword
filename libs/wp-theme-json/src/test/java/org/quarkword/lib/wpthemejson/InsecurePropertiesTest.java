package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * WordPress's {@code remove_insecure_properties} on QuarkWord's own input: every expected value is WordPress's answer
 * for the same input (the parity tier compares the same inputs live).
 */
class InsecurePropertiesTest {

    /** Own block types under WordPress's names: a block with a style variation and pseudo classes, and two others. */
    static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(
                    List.of(
                            new BlockTypeData("core/group", null, null, List.of()),
                            new BlockTypeData("core/button", null, null, List.of("outline")),
                            new BlockTypeData("core/navigation-link", null, null, List.of()),
                            new BlockTypeData("core/paragraph", null, null, List.of())),
                    PhpSanitizeTitle.ascii())
            .withLimits(UserDataLimits.none());

    /**
     * A user's styles holding safe and unsafe values in every place the check reads: presets (a bad slug, HTML in a
     * name, a CSS injection, a script URL), custom values, layout sizes, settings WordPress drops, style values, the
     * block gap, a background image, custom CSS, elements and pseudo classes, blocks, a block style variation and a
     * block that is not registered.
     */
    static final String HOSTILE_USER = "{\"settings\":{\"color\":{\"palette\":{\"custom\":["
            + "{\"slug\":\"ok\",\"color\":\"#0a0\",\"name\":\"OK\"},"
            + "{\"slug\":\"evil\",\"color\":\"red;}body{display:none\",\"name\":\"Evil\"},"
            + "{\"slug\":\"tag\",\"color\":\"#111\",\"name\":\"<b>x</b>\"},"
            + "{\"slug\":\"Bad Slug\",\"color\":\"#222\",\"name\":\"Bad slug\"},"
            + "{\"slug\":\"url\",\"color\":\"url(javascript:alert(1))\",\"name\":\"Url\"}]}},"
            + "\"custom\":{\"evil\":\"1px}</style><script>alert(2)</script>\",\"fine\":\"2px\"},"
            + "\"layout\":{\"contentSize\":\"700px\",\"wideSize\":\"expression(alert(1))\"},"
            + "\"useRootPaddingAwareAlignments\":true,\"appearanceTools\":true,"
            + "\"typography\":{\"fontSizes\":[{\"slug\":\"u1\",\"size\":\"17px\",\"name\":\"U1\"},"
            + "{\"slug\":\"u2\",\"size\":\"1px;}x{\",\"name\":\"U2\"}]},"
            + "\"lightbox\":{\"enabled\":false,\"allowEditing\":\"no\"}},"
            + "\"styles\":{\"color\":{\"text\":\"red;}body{color:blue\",\"background\":\"#fafafa\"},"
            + "\"typography\":{\"fontSize\":\"19px\"},"
            + "\"spacing\":{\"blockGap\":\"1rem;}x{y:z\",\"padding\":{\"top\":\"5px\"}},"
            + "\"background\":{\"backgroundImage\":{\"url\":\"javascript:alert(1)\"}},"
            + "\"css\":\"</style><script>alert(3)</script>body{}\","
            + "\"elements\":{\"link\":{\"color\":{\"text\":\"</style>\"},\":hover\":{\"color\":{\"text\":\"teal\"}}},"
            + "\"button\":{\"color\":{\"text\":\"#fff\"}}},"
            + "\"blocks\":{\"core/group\":{\"css\":\"}</style>&{color:red}\",\"color\":{\"text\":\"green\"}},"
            + "\"core/button\":{\"variations\":{\"outline\":{\"color\":{\"text\":\"navy\"},\"css\":\"x\"}}},"
            + "\"core/not-a-block\":{\"color\":{\"text\":\"red\"}}}}}";

    /** The hostile user styles as a tree: with {@code version} 3 first, or without a version. */
    static ObjectNode hostileUser(boolean withVersion) {
        ObjectNode out = PhpArrays.NODES.objectNode();
        if (withVersion) {
            out.put("version", 3);
        }
        out.setAll((ObjectNode) SheetFixtures.json(HOSTILE_USER));
        return out;
    }

    /** The hostile user styles as the Site Editor stores them: version and flag first, PHP's encoding. */
    static String hostileContent() {
        ObjectNode content = PhpArrays.NODES.objectNode();
        content.put("version", 3);
        content.put("isGlobalStylesUserThemeJSON", true);
        content.setAll((ObjectNode) SheetFixtures.json(HOSTILE_USER));
        return PhpJson.encode(content, GlobalStylesFilter.FLAGS).orElseThrow();
    }

    private static String removed(String data, boolean canEditCss) {
        return Functions.comparable(
                InsecureProperties.remove(ENVIRONMENT, SheetFixtures.json(data), Origin.CUSTOM, canEditCss));
    }

    @Test
    void ha66KeyOrderRebuilt() {
        // each kept value is written back in the order of WordPress's property table (background before text); an
        // aspect ratio adds a min-height declaration first, which writes the node's own min-height first
        assertThat(removed(
                        "{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\",\"background\":\"blue\"},"
                                + "\"typography\":{\"lineHeight\":\"1.5\",\"fontSize\":\"12px\"},"
                                + "\"dimensions\":{\"aspectRatio\":\"4/3\",\"minHeight\":\"10px\"}}}",
                        false))
                .isEqualTo("{\"version\":3,\"styles\":{\"dimensions\":{\"minHeight\":\"10px\",\"aspectRatio\":\"4/3\"},"
                        + "\"color\":{\"background\":\"blue\",\"text\":\"red\"},"
                        + "\"typography\":{\"fontSize\":\"12px\",\"lineHeight\":\"1.5\"}}}");
    }

    @Test
    void ha66FlatPresetsDropped() {
        assertThat(removed(
                        "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"red\","
                                + "\"name\":\"A\"}],\"gradients\":{\"custom\":[{\"slug\":\"g\","
                                + "\"gradient\":\"linear-gradient(red,blue)\",\"name\":\"G\"}]}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"gradients\":{\"custom\":[{\"slug\":\"g\","
                        + "\"gradient\":\"linear-gradient(red,blue)\",\"name\":\"G\"}]}}}}");
        // the theme origin is the default, and its presets are not keyed by origin either
        assertThat(Functions.comparable(InsecureProperties.remove(
                        ENVIRONMENT,
                        SheetFixtures.json("{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\","
                                + "\"color\":\"red\",\"name\":\"A\"}]}}}"),
                        Origin.THEME,
                        false)))
                .isEqualTo("{\"version\":3}");
    }

    @Test
    void ha66OnlyBooleanSettingsKept() {
        assertThat(removed(
                        "{\"version\":3,\"settings\":{\"appearanceTools\":true,\"useRootPaddingAwareAlignments\":true,"
                                + "\"custom\":{\"a\":\"1px\"},\"color\":{\"custom\":false},"
                                + "\"layout\":{\"wideSize\":\"expression(alert(1))\",\"contentSize\":\"700px\"},"
                                + "\"lightbox\":{\"allowEditing\":\"no\",\"enabled\":false},"
                                + "\"blockVisibility\":{\"allowEditing\":true},\"typography\":{\"fluid\":true}}}",
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"layout\":{\"contentSize\":\"700px\"},"
                        + "\"lightbox\":{\"enabled\":false},\"blockVisibility\":{\"allowEditing\":true}}}");
    }

    @Test
    void ha66IndirectValuesKeptWhenSafeText() {
        assertThat(removed(
                        "{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":{\"top\":\"1px\","
                                + "\"left\":\"url(javascript:alert(1))\"}},\"background\":{\"gradient\":"
                                + "\"linear-gradient(red,red)\",\"backgroundImage\":"
                                + "{\"url\":\"javascript:alert(1)\"}}},"
                                + "\"styles\":{\"spacing\":{\"blockGap\":\"1rem;}x{y:z\"},\"background\":"
                                + "{\"backgroundImage\":{\"url\":\"http://x/y.png\",\"id\":5},"
                                + "\"gradient\":\"expression(1)\"}}}",
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"spacing\":{\"blockGap\":{\"top\":\"1px\"}},"
                        + "\"background\":{\"gradient\":\"linear-gradient(red,red)\"}},"
                        + "\"styles\":{\"spacing\":{\"blockGap\":\"1rem;}x{y:z\"},"
                        + "\"background\":{\"backgroundImage\":{\"url\":\"http://x/y.png\"}}}}");
    }

    @Test
    void ha66PresetNameSlugAndValueChecked() {
        // a name HTML escaping changes, a slug the class sanitiser changes, a number for either, an unsafe value or an
        // item that is no array drops the item; a missing value is safe, an entity in a name survives escaping, and a
        // slug that is a list of clean texts passes as PHP compares it
        assertThat(removed(
                        "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":["
                                + "{\"slug\":\"a\",\"color\":\"red\"},"
                                + "{\"slug\":\"b\",\"color\":\"red\",\"name\":\"A&B\"},"
                                + "{\"slug\":\"c\",\"color\":\"red\",\"name\":\"A&amp;B\"},"
                                + "{\"slug\":\"d\",\"color\":\"red\",\"name\":\"it's\"},"
                                + "{\"slug\":\"e\",\"color\":\"red\",\"name\":5},"
                                + "{\"slug\":5,\"color\":\"red\",\"name\":\"Five\"},"
                                + "{\"slug\":\"Bad Slug\",\"color\":\"red\",\"name\":\"Bad\"},"
                                + "{\"slug\":\"g\",\"name\":\"No value\"},"
                                + "{\"slug\":[\"h\",\"i\"],\"color\":\"red\",\"name\":\"Slug list\"},"
                                + "{\"slug\":[\"h\",\"i j\"],\"color\":\"red\",\"name\":\"Bad slug list\"},5,null,"
                                + "{\"slug\":\"ok\",\"color\":\"red;}body{x:y\",\"name\":\"OK\"},"
                                + "{\"slug\":\"url\",\"color\":\"url(javascript:alert(1))\",\"name\":\"Url\"}]}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":["
                        + "{\"slug\":\"c\",\"color\":\"red\",\"name\":\"A&amp;B\"},"
                        + "{\"slug\":\"g\",\"name\":\"No value\"},"
                        + "{\"slug\":[\"h\",\"i\"],\"color\":\"red\",\"name\":\"Slug list\"},"
                        + "{\"slug\":\"ok\",\"color\":\"red;}body{x:y\",\"name\":\"OK\"}]}}}}");
    }

    @Test
    void ha66StringPresetItemReadAsAbsent() {
        // WordPress stops with a type error on a preset item that is a string; the item is read as absent
        assertThat(removed(
                        "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[\"str\","
                                + "{\"slug\":\"a\",\"color\":\"red\",\"name\":\"A\"}]}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":["
                        + "{\"slug\":\"a\",\"color\":\"red\",\"name\":\"A\"}]}}}}");
    }

    @Test
    void ha66PseudoClassesKeptEvenWhenEmpty() {
        assertThat(removed(
                        "{\"version\":3,\"styles\":{\"elements\":{\"link\":{\":hover\":{\"color\":{\"text\":"
                                + "\"url(javascript:alert(1))\"}}},\"button\":{\"color\":{\"text\":\"expression(1)\"},"
                                + "\":hover\":{\"color\":{\"background\":\"red\"}}}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"styles\":{\"elements\":{\"link\":{\":hover\":[]},"
                        + "\"button\":{\":hover\":{\"color\":{\"background\":\"red\"}}}}}}");
    }

    @Test
    void ha66VariationsCheckedPartByPart() {
        // a variation's own values, its inner blocks (with their viewports, whose elements are dropped), its elements
        // (kept empty when nothing is safe) and its viewports (with their elements), in that order
        assertThat(removed(
                        "{\"version\":3,\"styles\":{\"blocks\":{\"core/button\":{\"variations\":{\"outline\":{"
                                + "\"@tablet\":{\"color\":{\"text\":\"expression(1)\"},\"elements\":{\"button\":"
                                + "{\"color\":{\"text\":\"b\"}}}},\"elements\":{\"button\":{\"color\":{\"text\":"
                                + "\"expression(1)\"}},\"link\":{\":hover\":{\"color\":{\"text\":\"teal\"}}}},"
                                + "\"blocks\":{\"core/group\":{\"color\":{\"text\":\"blue\",\"background\":"
                                + "\"expression(1)\"},\"@mobile\":{\"elements\":{\"link\":{\"color\":"
                                + "{\"text\":\"x\"}}},"
                                + "\"color\":{\"text\":\"m\"}}}},\"color\":{\"text\":\"own\"}}}}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/button\":{\"variations\":{\"outline\":{"
                        + "\"color\":{\"text\":\"own\"},\"blocks\":{\"core/group\":{\"color\":{\"text\":\"blue\"},"
                        + "\"@mobile\":{\"color\":{\"text\":\"m\"}}}},\"elements\":{\"link\":{\":hover\":{\"color\":"
                        + "{\"text\":\"teal\"}}},\"button\":[]},\"@tablet\":{\"elements\":{\"button\":{\"color\":"
                        + "{\"text\":\"b\"}}}}}}}}}}");
    }

    @Test
    void ha66BlockViewportsCheckedWithTheirElementsAndPseudoClasses() {
        assertThat(removed(
                        "{\"version\":3,\"styles\":{\"blocks\":{\"core/button\":{\"@mobile\":{\":focus\":{\"color\":"
                                + "{\"text\":\"expression(1)\"}},\":hover\":{\"color\":{\"text\":\"expression(1)\"}},"
                                + "\"elements\":{\"button\":{\"color\":{\"text\":\"expression(1)\"}},\"link\":"
                                + "{\"color\":{\"text\":\"expression(1)\"}}}}}}}}",
                        false))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/button\":{\"@mobile\":{\"elements\":"
                        + "{\"link\":[],\"button\":[]},\":hover\":[],\":focus\":[]}}}}}");
    }

    @Test
    void ha66TopLevelKeysKeptAsTheyAre() {
        assertThat(removed(
                        "{\"title\":\"<b>t</b>\",\"version\":3,\"templateParts\":[{\"name\":\"x\"}],\"bogus\":1,"
                                + "\"styles\":{}}",
                        false))
                .isEqualTo("{\"title\":\"<b>t</b>\",\"version\":3,\"templateParts\":[{\"name\":\"x\"}]}");
    }

    @Test
    void ha67FirstSafePartPassesWhole() {
        assertThat(InsecureProperties.isSafeDeclaration("color", "red;}body{x:y"))
                .isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("color", "</style>")).isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("gap", "1rem;}x{y:z")).isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("background", "url(http://x/y.png)"))
                .isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("filter", "url(#x)")).isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("color", "")).isTrue();
        assertThat(InsecureProperties.isSafeDeclaration("background", "url(javascript:alert(1))"))
                .isFalse();
        assertThat(InsecureProperties.isSafeDeclaration("max-width", "expression(alert(1))"))
                .isFalse();
        assertThat(InsecureProperties.isSafeDeclaration("font-family", "\"A}B\", serif"))
                .isFalse();
        assertThat(InsecureProperties.isSafeDeclaration("outline-width", "1px")).isFalse();
        assertThat(InsecureProperties.isSafeDeclaration("bogus", "x")).isFalse();
    }

    @Test
    void hc46CssNodeKeptWholeWithEditCss() {
        String data = "{\"version\":3,\"styles\":{\"css\":\"x{y:z}\",\"color\":{\"background\":"
                + "\"url(javascript:alert(1))\",\"text\":\"red\"},\"blocks\":{\"core/group\":"
                + "{\"css\":\"& b{color:red}\","
                + "\"color\":{\"text\":\"expression(1)\"}},\"core/button\":{\"variations\":{\"outline\":{\"css\":\"q\","
                + "\"color\":{\"text\":\"navy\"},\"@mobile\":{\"css\":\"m\",\"color\":{\"text\":\"teal\"}}}}}}}}";
        // a node with css is kept whole, unsafe values included; a variation's css is dropped, its viewport's kept
        assertThat(removed(data, true))
                .isEqualTo("{\"version\":3,\"styles\":{\"css\":\"x{y:z}\",\"color\":{\"background\":"
                        + "\"url(javascript:alert(1))\",\"text\":\"red\"},\"blocks\":{\"core/group\":{\"css\":"
                        + "\"& b{color:red}\",\"color\":{\"text\":\"expression(1)\"}},\"core/button\":{\"variations\":"
                        + "{\"outline\":{\"color\":{\"text\":\"navy\"},\"@mobile\":{\"color\":{\"text\":\"teal\"},"
                        + "\"css\":\"m\"}}}}}}}");
        assertThat(removed(data, false))
                .isEqualTo("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"},\"blocks\":{\"core/button\":"
                        + "{\"variations\":{\"outline\":{\"color\":{\"text\":\"navy\"},\"@mobile\":{\"color\":"
                        + "{\"text\":\"teal\"}}}}}}}}");
        // an element's pseudo classes lose their css, its viewports keep it
        assertThat(removed(
                        "{\"version\":3,\"styles\":{\"elements\":{\"link\":{\"@mobile\":{\"css\":\"m\",\"color\":"
                                + "{\"text\":\"mm\"}},\":hover\":{\"css\":\"h\",\"color\":{\"text\":\"hh\"}}}}}}",
                        true))
                .isEqualTo("{\"version\":3,\"styles\":{\"elements\":{\"link\":{\":hover\":{\"color\":"
                        + "{\"text\":\"hh\"}},\"@mobile\":{\"color\":{\"text\":\"mm\"},\"css\":\"m\"}}}}}");
    }

    @Test
    void hc46VersionlessFlaggedContentReadAsVersionOne() {
        assertThat(GlobalStylesFilter.filter(
                        ENVIRONMENT,
                        "{\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"#123456\"}}}",
                        false))
                .contains("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}");
        assertThat(Functions.comparable(
                        InsecureProperties.remove(ENVIRONMENT, hostileUser(false), Origin.CUSTOM, true)))
                .isEqualTo("{\"version\":3}");
    }

    @Test
    void inputIsNotChanged() {
        JsonNode data = hostileUser(true);
        String before = Functions.comparable(data);
        InsecureProperties.remove(ENVIRONMENT, data, Origin.CUSTOM, true);
        InsecureProperties.remove(ENVIRONMENT, data, Origin.CUSTOM, false);
        assertThat(Functions.comparable(data)).isEqualTo(before);
    }

    @Test
    void hostileContentIsTheSheetCase() throws Exception {
        // the hostile user styles above are the ones the whole-stylesheet parity reads as a stored post
        JsonNode sessions = org.quarkword.testing.wporacle.OracleJson.MAPPER
                .readTree(StylesheetParityTest.SHEET_CASES.toFile())
                .path("sessions");
        String recorded = null;
        for (JsonNode c : sessions) {
            if (c.path("id").asText().equals("u-hostile-raw")) {
                recorded = c.path("userContent").asText();
            }
        }
        assertThat(hostileContent()).isEqualTo(recorded);
    }
}
