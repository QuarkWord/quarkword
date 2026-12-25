package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The origins a resolver merges: the blocks' default styles, the core data, the theme chain, the merge chain and the
 * theme file URIs. Unit expectations are WordPress's answers for the same own input; the parity methods compare with a
 * booted WordPress (no literal of WordPress's or the default theme's data).
 */
class OriginsTest {

    static final ObjectNode NONE = PhpArrays.NODES.objectNode();

    @Test
    void ha3BlocksOriginFromOwnBlockTypes() {
        ThemeJsonEnvironment env = ThemeJsonEnvironment.of(
                List.of(
                        block(
                                "qwtj/x",
                                "{\"__experimentalStyle\":{\"//\":\"note\",\"color\":{\"text\":\"#123456\",\"//\":"
                                        + "\"inner\"},\"typography\":{\"fontSize\":\"1.25em\"}},\"spacing\":{\"blockGap"
                                        + "\":"
                                        + "{\"__experimentalDefault\":\"2em\"}}}"),
                        block(
                                "qwtj/y",
                                "{\"spacing\":{\"blockGap\":{\"__experimentalDefault\":\"1em\"}},"
                                        + "\"__experimentalStyle\":{\"spacing\":{\"blockGap\":\"3px\"}}}"),
                        block("qwtj/z", "{\"__experimentalStyle\":{\"color\":{\"//\":\"only\"}}}"),
                        block("qwtj/w", "{\"spacing\":{\"blockGap\":true}}"),
                        // a null default is no default (isset); false is one
                        block("qwtj/n", "{\"spacing\":{\"blockGap\":{\"__experimentalDefault\":null}}}")),
                PhpSanitizeTitle.ascii());
        ThemeJson blocks = ThemeJsonOrigins.blocks(env);
        assertThat(blocks.origin()).isEqualTo(Origin.BLOCKS);
        // as PHP arrays: an empty object is an empty list
        assertThat(PhpArrays.canonical(blocks.rawData()))
                .hasToString("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/x\":{\"color\":{\"text\":\"#123456\"},"
                        + "\"typography\":{\"fontSize\":\"1.25em\"},\"spacing\":{\"blockGap\":null}},\"qwtj/y\":"
                        + "{\"spacing\":{\"blockGap\":\"3px\"}},\"qwtj/z\":{\"color\":[]}}}}");
    }

    @Test
    void ha12FileUrisResolved() {
        ThemeJsonEnvironment env = groupQuote().withRegisteredStyles(Map.of("core/group", List.of("qwv")));
        ThemeJson merged = env.create(
                SanitizerTest.json("{\"version\":3,\"styles\":{\"background\":{\"backgroundImage\":{\"url\":"
                        + "\"file:./a/file:./b c.png\",\"id\":3}},\"elements\":{\"link\":{\"background\":"
                        + "{\"backgroundImage\":{\"url\":\"file:./el.png\"}}}},\"blocks\":{\"core/group\":"
                        + "{\"background\":{\"backgroundImage\":{\"url\":\"file:./g.png\"}},\"variations\":"
                        + "{\"qwv\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./v.png\"}}}}},"
                        + "\"core/quote\":{\"background\":{\"backgroundImage\":{\"url\":\"FILE:./x.png\"}}},"
                        + "\"core/image\":{\"background\":{\"backgroundImage\":{\"url\":"
                        + "\"file:./sp ace/<x>.png?q=1#h\"}}},\"core/heading\":{\"background\":{\"backgroundImage\":"
                        + "{\"url\":5}}}}}}"),
                Origin.THEME);
        java.util.List<String> asked = new java.util.ArrayList<>();
        ThemeJson resolved = ThemeFileUris.resolve(merged, rest -> {
            asked.add(rest);
            return "http://example.org/wp-content/themes/qwtj-full/" + rest;
        });
        JsonNode styles = resolved.rawData().path("styles");
        assertThat(styles.path("background").path("backgroundImage").path("url").asText())
                .isEqualTo("http://example.org/wp-content/themes/qwtj-full/a/b%20c.png");
        assertThat(styles.at("/blocks/core~1group/background/backgroundImage/url")
                        .asText())
                .isEqualTo("http://example.org/wp-content/themes/qwtj-full/g.png");
        assertThat(styles.at("/blocks/core~1image/background/backgroundImage/url")
                        .asText())
                .isEqualTo("http://example.org/wp-content/themes/qwtj-full/sp%20ace/x.png?q=1#h");
        // elements, variations, other letter cases and numbers are left as they are
        assertThat(styles.at("/elements/link/background/backgroundImage/url").asText())
                .isEqualTo("file:./el.png");
        assertThat(styles.at("/blocks/core~1group/variations/qwv/background/backgroundImage/url")
                        .asText())
                .isEqualTo("file:./v.png");
        assertThat(styles.at("/blocks/core~1quote/background/backgroundImage/url")
                        .asText())
                .isEqualTo("FILE:./x.png");
        assertThat(styles.at("/blocks/core~1heading/background/backgroundImage/url")
                        .isInt())
                .isTrue();
        assertThat(asked).containsExactly("a/b c.png", "g.png", "sp ace/<x>.png?q=1#h");
        assertThat(merged.rawData().at("/styles/background/backgroundImage/url").asText())
                .isEqualTo("file:./a/file:./b c.png");
        assertThat(resolved.origin()).isEqualTo(Origin.THEME);
    }

    @Test
    void ha2MissingCoreIsEmpty() {
        ThemeJsonEnvironment env = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());
        assertThat(ThemeJsonOrigins.core(env, Optional.empty()).rawData()).hasToString("{\"version\":3}");
        assertThat(ThemeJsonOrigins.core(env, Optional.of("{\"version\":")).rawData())
                .hasToString("{\"version\":3}");
        assertThat(ThemeJsonOrigins.core(env, Optional.of("[1,2]")).rawData()).hasToString("{\"version\":3}");
        assertThat(ThemeJsonOrigins.core(env, Optional.empty()).origin()).isEqualTo(Origin.DEFAULT);
    }

    @Test
    void shapesWordPressStopsOnAreReadAsAbsent() {
        // a block style that is not an array, a spacing style that is not one next to a gap default
        ThemeJsonEnvironment env = ThemeJsonEnvironment.of(
                List.of(
                        block("qwtj/text", "{\"__experimentalStyle\":\"str\"}"),
                        block("qwtj/number", "{\"__experimentalStyle\":5}"),
                        block(
                                "qwtj/gap",
                                "{\"__experimentalStyle\":\"x\",\"spacing\":{\"blockGap\":{\"__experimentalDefault\":"
                                        + "\"1em\"}}}"),
                        block(
                                "qwtj/spacing",
                                "{\"__experimentalStyle\":{\"color\":{\"text\":\"red\"},\"spacing\":\"str\"},"
                                        + "\"spacing\":{\"blockGap\":{\"__experimentalDefault\":\"1em\"}}}")),
                PhpSanitizeTitle.ascii());
        assertThat(ThemeJsonOrigins.blocks(env).rawData())
                .hasToString("{\"version\":3,\"styles\":{\"blocks\":{\"qwtj/gap\":{\"spacing\":{\"blockGap\":null}},"
                        + "\"qwtj/spacing\":{\"color\":{\"text\":\"red\"}}}}}");
        // partials: a list or object as slug, as title without slug, as block type; overrides that are no arrays
        ThemeJsonEnvironment themeEnv = groupQuote().withRegisteredStyles(Map.of("core/group", List.of("acc")));
        String theme = "{\"version\":3,\"styles\":{\"variations\":{\"acc\":\"x\"},\"blocks\":{\"core/group\":"
                + "{\"variations\":{\"acc\":\"y\"}}}}}";
        List<StyleVariation> partials = List.of(
                partial("{\"version\":3,\"slug\":[\"a\"],\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                        + "{\"text\":\"1\"}}}"),
                partial("{\"version\":3,\"title\":[\"x\"],\"blockTypes\":[\"core/group\"],\"styles\":{\"color\":"
                        + "{\"text\":\"2\"}}}"),
                partial("{\"version\":3,\"title\":\"Acc\",\"blockTypes\":[[\"core/quote\"],\"core/group\"],"
                        + "\"styles\":{\"color\":{\"text\":\"3\"}}}"));
        ThemeJson built = ThemeJsonOrigins.theme(
                themeEnv, new ThemeSources(Optional.of(theme), Optional.empty(), Optional.empty(), partials, Map.of()));
        assertThat(built.rawData())
                .hasToString("{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"variations\":{\"acc\":"
                        + "{\"color\":{\"text\":\"3\"}}}}}}}");
        assertThat(Partials.registrations(partials, Map.of()).byBlock()).containsOnlyKeys("core/group");
    }

    // parity

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha3BlocksOrigin() throws Exception {
        JsonNode types = SanitizerTest.json(Files.readString(ThemeJsonParityTest.ORIGIN_CASES))
                .path("blockTypes");
        OriginsParity.assertMatch(List.of(
                new ParityCases.ParityCase("blocks", "blocks_origin", NONE, ThemeJsonParityTest.EMPTY),
                new ParityCases.ParityCase(
                        "blocks-own",
                        "blocks_origin",
                        NONE,
                        ThemeJsonParityTest.EMPTY.withBlockTypes(
                                (com.fasterxml.jackson.databind.node.ArrayNode) types))));
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha2CoreOrigin() throws Exception {
        Map<String, JsonNode> ours = OriginsParity.assertMatch(
                List.of(new ParityCases.ParityCase("core", "core_origin", NONE, ThemeJsonParityTest.EMPTY)));
        assertThat(ours.get("core")
                        .path("settings")
                        .path("spacing")
                        .path("spacingSizes")
                        .path("default"))
                .hasSize(7);
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha4ChildOverParent() throws Exception {
        for (String child : List.of("qwtj-child", "qwtj-child-nojson", "qwtj-child-v2")) {
            OriginsParity.assertMatch(OriginsParity.cases(
                    ThemeJsonParityTest.originContext(child, child, "qwtj-parent", null, null, null, null, true, true),
                    OriginsParity.calls(
                            "theme", OriginsParity.call("theme_origin", "supports", false),
                            "theme-supports", OriginsParity.call("theme_origin", "supports", true),
                            "merged-theme", OriginsParity.call("merged", "origin", "theme"))));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha1MergeStopsAfterOrigin() throws Exception {
        String user = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"#0d0d0d\""
                + "}}}";
        for (String theme : List.of("qwtj-full", ThemeJsonParityTest.DEFAULT_THEME)) {
            Map<String, ObjectNode> byId = new java.util.LinkedHashMap<>();
            for (Origin origin : Origin.values()) {
                byId.put("merged-" + origin.key(), OriginsParity.call("merged", "origin", origin.key()));
            }
            Map<String, JsonNode> ours = OriginsParity.assertMatch(OriginsParity.cases(
                    ThemeJsonParityTest.originContext(theme, theme, theme, null, user, null, null, true, true), byId));
            assertThat(ours.get(theme + "-merged-custom")
                            .path("styles")
                            .path("color")
                            .path("text")
                            .asText())
                    .isEqualTo("#0d0d0d");
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha8VariationIsUserData() throws Exception {
        Path styles = GeneratedThemes.dir(ThemeJsonParityTest.DEFAULT_THEME).resolve("styles");
        List<Path> files;
        try (var list = Files.list(styles)) {
            files = list.filter(f -> f.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
        assertThat(files).hasSize(8);
        for (Path file : files) {
            JsonNode data = ThemeJsonFiles.decode(Files.readString(file)).data();
            ObjectNode content =
                    PhpArrays.NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
            for (String key : List.of("settings", "styles")) {
                if (data.has(key)) {
                    content.set(key, data.get(key));
                }
            }
            String theme = ThemeJsonParityTest.DEFAULT_THEME;
            OriginsParity.assertMatch(OriginsParity.cases(
                    ThemeJsonParityTest.originContext(
                            "variation", theme, theme, null, content.toString(), null, null, false, false),
                    OriginsParity.calls("merged-custom", OriginsParity.call("merged", "origin", "custom"))));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha12FileUrisResolvedAsWordPressResolvesThem() throws Exception {
        String urls = SanitizerTest.json(Files.readString(ThemeJsonParityTest.ORIGIN_CASES))
                .path("userContents")
                .path("urls")
                .asText();
        ObjectNode styles = PhpArrays.NODES.objectNode();
        styles.putArray("core/group").add("qwv");
        OriginsParity.assertMatch(OriginsParity.cases(
                ThemeJsonParityTest.originContext(
                        "qwtj-full", "qwtj-full", "qwtj-full", null, urls, styles, null, true, true),
                OriginsParity.calls("uris", OriginsParity.call("theme_uris"))));
        OriginsParity.assertMatch(OriginsParity.cases(
                ThemeJsonParityTest.originContext("full", "qwtj-full", "qwtj-full", null, null, null, null, true, true),
                OriginsParity.calls("uris", OriginsParity.call("theme_uris"))));
    }

    // helpers

    static BlockTypeData block(String name, String supports) {
        return new BlockTypeData(name, null, SanitizerTest.json(supports), List.of());
    }

    /** An environment of a few core block names (no selectors or supports needed for theme data). */
    static ThemeJsonEnvironment groupQuote() {
        List<BlockTypeData> blocks = new java.util.ArrayList<>();
        for (String name :
                List.of("core/group", "core/quote", "core/heading", "core/paragraph", "core/button", "core/image")) {
            blocks.add(new BlockTypeData(name, null, null, List.of()));
        }
        return ThemeJsonEnvironment.of(blocks, PhpSanitizeTitle.ascii());
    }

    static StyleVariation partial(String text) {
        JsonNode data = SanitizerTest.json(text);
        JsonNode title = data.path("title");
        return new StyleVariation("p.json", title.isTextual() ? title.textValue() : "", data, data.has("blockTypes"));
    }
}
