package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Style variation files: the listing (scopes, order, child over parent, titles), block style partials registered as
 * block styles and copied into the theme origin. The expected values are WordPress's answers for the same own files
 * (an own theme, and a child with its parent, in WordPress's theme folder); the parity methods compare with a booted
 * WordPress on own and default themes.
 */
class StyleVariationsTest {

    static final ThemeJsonEnvironment ENV = OriginsTest.groupQuote();
    static final String CHILD = "/themes/qwtj-u-c";
    static final String PARENT = "/themes/qwtj-u-p";

    static List<VariationFile> files(String... pathAndText) {
        List<VariationFile> out = new ArrayList<>();
        for (int i = 0; i < pathAndText.length; i += 2) {
            out.add(new VariationFile(pathAndText[i], pathAndText[i + 1]));
        }
        return out;
    }

    static List<StyleVariation> list(List<VariationFile> child) {
        return StyleVariations.list(ENV, child, List.of(), CHILD, "");
    }

    static List<String> data(List<StyleVariation> variations, boolean blockScope) {
        List<String> out = new ArrayList<>();
        for (StyleVariation v : variations) {
            if (v.blockScope() == blockScope) {
                out.add(v.data().toString());
            }
        }
        return out;
    }

    @Test
    void hb1ScopeByBlockTypes() {
        List<StyleVariation> variations = list(files(
                "a.json",
                "{\"version\":3,\"title\":\"A\",\"styles\":{\"color\":{\"text\":\"a\"}}}",
                "blocks/b.json",
                "{\"version\":3,\"title\":\"B\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":{\"text\":\"b\"}}"
                        + "}",
                "n.json",
                "{\"version\":3,\"title\":\"N\",\"blockTypes\":null,\"styles\":{\"color\":{\"text\":\"n\"}}}",
                "e.json",
                "{\"version\":3,\"title\":\"E\",\"blockTypes\":[],\"styles\":{\"color\":{\"text\":\"e\"}}}"));
        assertThat(data(variations, false))
                .containsExactly(
                        "{\"version\":3,\"title\":\"A\",\"styles\":{\"color\":{\"text\":\"a\"}}}",
                        "{\"version\":3,\"title\":\"N\",\"blockTypes\":null,\"styles\":{\"color\":{\"text\":\"n\"}}}");
        assertThat(data(variations, true))
                .containsExactly(
                        "{\"version\":3,\"title\":\"B\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                                + "{\"text\":\"b\"}}}",
                        "{\"version\":3,\"title\":\"E\",\"blockTypes\":[],\"styles\":{\"color\":{\"text\":\"e\"}}}");
        // a file without version is emptied by construction but keeps the scope its file gives
        List<StyleVariation> versionless =
                list(files("x.json", "{\"title\":\"X\",\"blockTypes\":[\"core/group\"],\"styles\":{}}"));
        assertThat(versionless.get(0).blockScope()).isTrue();
        assertThat(versionless.get(0).data()).hasToString("{\"version\":3,\"title\":\"x\"}");
    }

    @Test
    void hb2ChildBasenameReplacesParentFile() {
        List<StyleVariation> variations = StyleVariations.list(
                ENV,
                files(
                        "blocks/card.json",
                        "{\"version\":3,\"title\":\"Child Card\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                                + "{\"text\":\"navy\"}}}",
                        "a.json",
                        "{\"version\":3,\"title\":\"CA\",\"styles\":{\"color\":{\"text\":\"ca\"}}}"),
                files(
                        "sub/card.json",
                        "{\"version\":3,\"title\":\"QW Card\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                                + "{\"text\":\"green\"}}}",
                        "panel.json",
                        "{\"version\":3,\"title\":\"Panel\",\"styles\":{\"color\":{\"text\":\"panel\"}}}",
                        "z.json",
                        "{\"version\":3,\"styles\":{\"color\":{\"text\":\"z\"}}}",
                        "sub/deep/quiet.json",
                        "{\"version\":3,\"title\":\"Quiet Note\",\"blockTypes\":[\"core/paragraph\"],\"styles\":"
                                + "{\"color\":{\"text\":\"gray\"}}}"),
                CHILD,
                PARENT);
        assertThat(data(variations, false))
                .containsExactly(
                        "{\"version\":3,\"title\":\"CA\",\"styles\":{\"color\":{\"text\":\"ca\"}}}",
                        "{\"version\":3,\"title\":\"Panel\",\"styles\":{\"color\":{\"text\":\"panel\"}}}",
                        "{\"version\":3,\"styles\":{\"color\":{\"text\":\"z\"}},\"title\":\"z\"}");
        assertThat(data(variations, true))
                .containsExactly(
                        "{\"version\":3,\"title\":\"Child Card\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                                + "{\"text\":\"navy\"}}}",
                        "{\"version\":3,\"title\":\"Quiet Note\",\"blockTypes\":[\"core/paragraph\"],\"styles\":"
                                + "{\"color\":{\"text\":\"gray\"}}}");
        assertThat(variations.get(0).path()).isEqualTo("a.json");
    }

    @Test
    void hb2SortedByFullPath() {
        List<StyleVariation> variations = list(files(
                "z\ud83d\ude00.json", "{\"version\":3,\"title\":\"astral\"}",
                "z\uffff.json", "{\"version\":3,\"title\":\"last BMP\"}",
                "b.JSON", "{\"version\":3,\"title\":\"upper ending\"}",
                "a/b.json", "{\"version\":3,\"title\":\"a folder\"}",
                "a.json", "{\"version\":3,\"title\":\"a file\"}",
                "Z/a.json", "{\"version\":3,\"title\":\"Upper Z folder\"}"));
        assertThat(variations.stream().map(StyleVariation::title))
                .containsExactly("Upper Z folder", "a file", "a folder", "upper ending", "last BMP", "astral");
    }

    @Test
    void hb3MissingTitleIsBasename() {
        List<StyleVariation> variations = list(files(
                "missing.json", "{\"version\":3,\"styles\":{\"color\":{\"text\":\"m\"}}}",
                "empty.json", "{\"version\":3,\"title\":\"\"}",
                "zero.json", "{\"version\":3,\"title\":\"0\"}",
                "null.json", "{\"version\":3,\"title\":null}",
                "false.json", "{\"version\":3,\"title\":false}",
                "list.json", "{\"version\":3,\"title\":[]}",
                "seven.json", "{\"version\":3,\"title\":7}",
                "NoTitle.JSON", "{\"version\":3}",
                ".json", "{\"version\":3}",
                "bad.json", "{\"title\":",
                "items.json", "[1,2]"));
        assertThat(data(variations, false))
                .containsExactly(
                        "{\"version\":3,\"title\":\".json\"}",
                        "{\"version\":3,\"title\":\"NoTitle.JSON\"}",
                        "{\"version\":3,\"title\":\"bad\"}",
                        "{\"version\":3,\"title\":\"empty\"}",
                        "{\"version\":3,\"title\":\"false\"}",
                        "{\"version\":3,\"title\":\"items\"}",
                        "{\"version\":3,\"title\":\"list\"}",
                        "{\"version\":3,\"styles\":{\"color\":{\"text\":\"m\"}},\"title\":\"missing\"}",
                        "{\"version\":3,\"title\":\"null\"}",
                        "{\"version\":3,\"title\":7}",
                        "{\"version\":3,\"title\":\"zero\"}");
    }

    /** The own partials of the naming case. */
    static List<VariationFile> namedPartials() {
        return files(
                "card.json",
                "{\"version\":3,\"title\":\"QW Card\",\"blockTypes\":[\"core/group\",\"core/quote\"],\"styles\":"
                        + "{\"color\":{\"text\":\"c\"}}}",
                "quiet.json",
                "{\"version\":3,\"title\":\"Quiet Note\",\"blockTypes\":[\"core/paragraph\"],\"styles\":{\"color\":"
                        + "{\"text\":\"q\"}}}",
                "names1.json",
                "{\"version\":3,\"title\":\"camelCaseTitle\",\"blockTypes\":[\"core/heading\"],\"styles\":{\"color\":"
                        + "{\"text\":\"cc\"}}}",
                "names2.json",
                "{\"version\":3,\"title\":\"Alpha & Beta\",\"blockTypes\":[\"core/heading\"],\"styles\":{\"color\":"
                        + "{\"text\":\"ab\"}}}",
                "names3.json",
                "{\"version\":3,\"title\":\"Style 9\",\"blockTypes\":[\"core/heading\"],\"styles\":{\"color\":"
                        + "{\"text\":\"s9\"}}}",
                "empty.json",
                "{\"version\":3,\"title\":\"Empty Styles\",\"blockTypes\":[\"core/paragraph\"],\"styles\":{}}",
                "space.json",
                "{\"version\":3,\"title\":\"Spaced\",\"slug\":\"has space\",\"blockTypes\":[\"core/paragraph\"],"
                        + "\"styles\":{\"color\":{\"text\":\"sp\"}}}",
                "already.json",
                "{\"version\":3,\"title\":\"Already\",\"blockTypes\":[\"core/quote\"],\"styles\":{\"color\":"
                        + "{\"text\":\"al\"}}}",
                "number.json",
                "{\"version\":3,\"title\":\"Number\",\"slug\":5,\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                        + "{\"text\":\"n\"}}}");
    }

    @Test
    void hb8PartialNames() {
        Map<String, List<String>> already = Map.of("core/quote", List.of("already"));
        Partials.Registrations registrations = Partials.registrations(list(namedPartials()), already);
        Map<String, List<String>> byBlock = new LinkedHashMap<>();
        registrations
                .byBlock()
                .forEach((block, styles) -> byBlock.put(
                        block,
                        styles.stream().map(s -> s.name() + "=" + s.label()).toList()));
        assertThat(byBlock)
                .containsExactly(
                        Map.entry("core/group", List.of("qw-card=QW Card")),
                        Map.entry("core/quote", List.of("qw-card=QW Card")),
                        Map.entry(
                                "core/heading",
                                List.of(
                                        "camel-case-title=camelCaseTitle",
                                        "alpha-beta=Alpha & Beta",
                                        "style-9=Style 9")),
                        Map.entry("core/paragraph", List.of("quiet-note=Quiet Note")));
        assertThat(registrations.warnings())
                .containsExactly("Block style name must be a string.", "Block style name must not contain any spaces.");
        // the registry as WordPress holds it: earlier registrations first
        assertThat(registrations.registry(already))
                .containsExactly(
                        Map.entry("core/quote", List.of("already", "qw-card")),
                        Map.entry("core/group", List.of("qw-card")),
                        Map.entry("core/heading", List.of("camel-case-title", "alpha-beta", "style-9")),
                        Map.entry("core/paragraph", List.of("quiet-note")));
        // ...and the partials copied into the theme origin under the registered names
        assertThat(theme(Optional.of("{\"version\":3}"), list(namedPartials()), already, Map.of()))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/quote\":{\"variations\":{\"already\":"
                        + "{\"color\":{\"text\":\"al\"}},\"qw-card\":{\"color\":{\"text\":\"c\"}}}},\"core/group\":"
                        + "{\"variations\":{\"qw-card\":{\"color\":{\"text\":\"c\"}}}},\"core/heading\":{\"variations\""
                        + ":"
                        + "{\"camel-case-title\":{\"color\":{\"text\":\"cc\"}},\"alpha-beta\":{\"color\":{\"text\":"
                        + "\"ab\"}},\"style-9\":{\"color\":{\"text\":\"s9\"}}}},\"core/paragraph\":{\"variations\":"
                        + "{\"quiet-note\":{\"color\":{\"text\":\"q\"}}}}}}}");
    }

    /** The theme origin without supports, the environment holding the partials' registrations. */
    static String theme(
            Optional<String> themeJson,
            List<StyleVariation> variations,
            Map<String, List<String>> already,
            Map<String, Map<String, JsonNode>> styleData) {
        Map<String, List<String>> registry = new LinkedHashMap<>();
        Partials.registrations(variations, already)
                .registry(already)
                .forEach((block, names) -> registry.put(block, new ArrayList<>(names)));
        styleData.forEach((block, styles) -> styles.keySet()
                .forEach(name ->
                        registry.computeIfAbsent(block, k -> new ArrayList<>()).add(name)));
        return ThemeJsonOrigins.theme(
                        ENV.withRegisteredStyles(registry),
                        new ThemeSources(themeJson, Optional.empty(), Optional.empty(), variations, styleData))
                .rawData()
                .toString();
    }

    @Test
    void hb10PartialsInjectedUnderThemeVariations() {
        String theme = "{\"version\":3,\"styles\":{\"variations\":{\"qw-card\":{\"border\":{\"radius\":\"9px\"},"
                + "\"color\":{\"background\":\"top\"}}},\"blocks\":{\"core/group\":{\"variations\":{\"qw-card\":"
                + "{\"color\":{\"background\":\"block\"},\"spacing\":{\"padding\":\"2px\"}}}}}}}";
        List<StyleVariation> card = list(files(
                "card.json",
                "{\"version\":3,\"title\":\"QW Card\",\"blockTypes\":[\"core/group\",\"core/quote\",\"core/heading\"],"
                        + "\"styles\":{\"border\":{\"width\":\"1px\",\"radius\":\"2px\"},\"color\":{\"text\":"
                        + "\"partial\"}}}"));
        // the group's own override is carried to the block types after it
        String carried = "{\"border\":{\"radius\":\"9px\",\"width\":\"1px\"},\"color\":{\"background\":\"top\","
                + "\"text\":\"partial\"},\"spacing\":{\"padding\":\"2px\"}}";
        assertThat(theme(Optional.of(theme), card, Map.of(), Map.of()))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"qw-card\":"
                        + "{\"border\":{\"radius\":\"9px\",\"width\":\"1px\"},\"color\":{\"background\":\"block\","
                        + "\"text\":\"partial\"},\"spacing\":{\"padding\":\"2px\"}}}},\"core/quote\":{\"variations\":"
                        + "{\"qw-card\":" + carried + "}},\"core/heading\":{\"variations\":{\"qw-card\":" + carried
                        + "}}}}}");
    }

    @Test
    void hb10StyleDataMergesUnderThePartial() {
        List<StyleVariation> card = list(files(
                "card.json",
                "{\"version\":3,\"title\":\"QW Card\",\"blockTypes\":[\"core/group\"],\"styles\":{\"border\":{\"width\""
                        + ":"
                        + "\"1px\"},\"color\":{\"text\":\"partial\",\"background\":\"partial\"}}}"));
        Map<String, Map<String, JsonNode>> styleData = new LinkedHashMap<>();
        styleData.put("core/quote", Map.of("qw-fancy", SanitizerTest.json("{\"color\":{\"text\":\"fancy\"}}")));
        styleData.put(
                "core/group",
                Map.of(
                        "qw-card",
                        SanitizerTest.json(
                                "{\"color\":{\"background\":\"data\"},\"spacing\":{\"padding\":" + "\"1px\"}}")));
        assertThat(theme(Optional.of("{\"version\":3}"), card, Map.of(), styleData))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"qw-card\":"
                        + "{\"color\":{\"background\":\"partial\",\"text\":\"partial\"},\"spacing\":{\"padding\":\"1px"
                        + "\"},"
                        + "\"border\":{\"width\":\"1px\"}}}},\"core/quote\":{\"variations\":{\"qw-fancy\":{\"color\":"
                        + "{\"text\":\"fancy\"}}}}}}}");
    }

    @Test
    void hb10StyleDataTakesTheThemesOverridesAndSkipsEmptyData() {
        String theme = "{\"version\":3,\"styles\":{\"variations\":{\"sd-top\":{\"color\":{\"text\":\"#f00\"}}},"
                + "\"blocks\":{\"core/group\":{\"variations\":{\"sd-top\":{\"border\":{\"width\":\"2px\"}}}}}}}";
        Map<String, Map<String, JsonNode>> styleData = new LinkedHashMap<>();
        Map<String, JsonNode> group = new LinkedHashMap<>();
        group.put("sd-top", SanitizerTest.json("{\"color\":{\"text\":\"#111\",\"background\":\"#222\"}}"));
        group.put("sd-empty", SanitizerTest.json("[]"));
        styleData.put("core/group", group);
        styleData.put("core/quote", Map.of("sd-top", SanitizerTest.json("{\"color\":{\"text\":\"#333\"}}")));
        // the theme's shared variation, then its block variation, override the style data; empty data is skipped
        assertThat(theme(Optional.of(theme), List.of(), Map.of(), styleData))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"sd-top\":"
                        + "{\"color\":{\"text\":\"#f00\",\"background\":\"#222\"},\"border\":{\"width\":\"2px\"}}}},"
                        + "\"core/quote\":{\"variations\":{\"sd-top\":{\"color\":{\"text\":\"#f00\"}}}}}}}");
    }

    @Test
    void hb10ParentDocumentHasNoPartials() {
        String parent = "{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"pcard\":{\"border\":"
                + "{\"width\":\"3px\"}}}}}}}";
        List<StyleVariation> pcard = StyleVariations.list(
                ENV,
                List.of(),
                files(
                        "pcard.json",
                        "{\"version\":3,\"title\":\"pcard\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                                + "{\"text\":\"p\"}}}"),
                CHILD,
                PARENT);
        ThemeJsonEnvironment env = ENV.withRegisteredStyles(Map.of("core/group", List.of("pcard")));
        // a child with its own theme.json: the parent's document is merged under it without partials
        assertThat(ThemeJsonOrigins.theme(
                                env,
                                new ThemeSources(
                                        Optional.of("{\"version\":3,\"settings\":{\"color\":{\"custom\":false}}}"),
                                        Optional.of(parent),
                                        Optional.empty(),
                                        pcard,
                                        Map.of()))
                        .rawData())
                .hasToString("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"pcard\":"
                        + "{\"border\":{\"width\":\"3px\"},\"color\":{\"text\":\"p\"}}}}}},\"settings\":{\"color\":"
                        + "{\"custom\":false}}}");
        // a child without one reads its parent's file, and the partials go into it
        assertThat(ThemeJsonOrigins.theme(
                                env,
                                new ThemeSources(
                                        Optional.of(parent), Optional.empty(), Optional.empty(), pcard, Map.of()))
                        .rawData())
                .hasToString("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"pcard\":"
                        + "{\"color\":{\"text\":\"p\"},\"border\":{\"width\":\"3px\"}}}}}}}");
    }

    @Test
    void hb10MissingThemeJsonKeepsPartialsUndecodableLosesThem() {
        List<StyleVariation> card = list(files(
                "card.json",
                "{\"version\":3,\"title\":\"QW Card\",\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":{\"text\":"
                        + "\"p\"}}}"));
        assertThat(theme(Optional.empty(), card, Map.of(), Map.of()))
                .isEqualTo("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"qw-card\":"
                        + "{\"color\":{\"text\":\"p\"}}}}}}}");
        assertThat(theme(Optional.of("{\"version\": 3, "), card, Map.of(), Map.of()))
                .isEqualTo("{\"version\":3}");
    }

    // parity

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hb10PartialsOfTheDefaultThemeMatchWordPress() throws Exception {
        String theme = ThemeJsonParityTest.DEFAULT_THEME;
        Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                ThemeJsonParityTest.originContext(theme, theme, theme, null, null, null, null, false, false),
                OriginsParity.calls(
                        "theme", OriginsParity.call("theme_origin", "supports", false),
                        "block", OriginsParity.call("variations", "scope", "block"),
                        "scope-theme", OriginsParity.call("variations", "scope", "theme"))));
        assertThat(ours.get(theme + "-block")).hasSize(9);
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hb3SanitisedSectionsDropped() throws Exception {
        String theme = ThemeJsonParityTest.DEFAULT_THEME;
        Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                ThemeJsonParityTest.originContext(theme, theme, theme, null, null, null, null, false, false),
                OriginsParity.calls("scope-theme", OriginsParity.call("variations", "scope", "theme"))));
        // construction changes what some files hold (unknown parts dropped, shared variations moved to the blocks)
        Path styles = GeneratedThemes.dir(theme).resolve("styles");
        int changed = 0;
        for (VariationFile file : GeneratedThemes.variationFiles(styles.getParent())) {
            JsonNode decoded = ThemeJsonFiles.decode(file.text()).data();
            if (decoded.has("styles") && !decoded.has("blockTypes")) {
                for (JsonNode v : ours.get(theme + "-scope-theme")) {
                    if (v.path("title").equals(decoded.path("title"))
                            && !PhpArrays.canonical(v.path("styles"))
                                    .equals(PhpArrays.canonical(decoded.path("styles")))) {
                        changed++;
                    }
                }
            }
        }
        assertThat(changed).isPositive();
        assertThat(Files.isDirectory(styles)).isTrue();
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hb8RegistrationsMatchWordPress() throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("theme.json", "{\"version\":3}\n");
        for (VariationFile f : namedPartials()) {
            files.put("styles/" + f.path(), f.text());
        }
        String theme = GeneratedThemes.write("names", null, files);
        com.fasterxml.jackson.databind.node.ObjectNode already = PhpArrays.NODES.objectNode();
        already.putArray("core/quote").add("already");
        OriginsParity.assertMatch(OriginsParity.cases(
                ThemeJsonParityTest.originContext(theme, theme, theme, null, null, already, null, true, false),
                OriginsParity.calls(
                        "registry", OriginsParity.call("registry"),
                        "theme", OriginsParity.call("theme_origin", "supports", false))));
    }
}
