package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.lib.wpthemejson.VariationFile;
import org.quarkword.posts.SanitizeTitle;

/** A theme's origins, variations and warnings, built from QuarkWord's own test themes. */
class ThemeBundleTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static ThemeBundle bundle(ThemeSourceSet sources) {
        return ThemeBundle.build(
                sources,
                CoreData.blockTypeData(),
                Optional.of(CoreData.themeJson()),
                SanitizeTitle::of,
                UserDataLimits.defaults());
    }

    static ThemeSourceSet own(String stylesheet) {
        return DirectoryThemeSourceFiles.own(stylesheet)
                .sources(stylesheet, ThemeSupportSet.builder().base().build(), Map.of());
    }

    private static JsonNode at(JsonNode tree, String pointer) {
        return tree.at(pointer);
    }

    @Test
    void ha5BlockThemeWithoutCustomUnitsGetsUnitsFalse() throws IOException {
        Path root = Path.of("target/theme-bundle-test/ha5");
        copyTree(DirectoryThemeSourceFiles.OWN_THEMES.resolve("qwgs-block"), root.resolve("qwgs-block"));
        Path file = root.resolve("qwgs-block/theme.json");
        ObjectNode themeJson = (ObjectNode) JSON.readTree(file.toFile());
        ((ObjectNode) themeJson.at("/settings/spacing")).remove("units");
        Files.writeString(file, JSON.writeValueAsString(themeJson) + "\n", StandardCharsets.UTF_8);
        ThemeSourceSet withoutUnits = new DirectoryThemeSourceFiles("qwgs-block", List.of(root))
                .sources("qwgs-block", ThemeSupportSet.builder().base().build(), Map.of());

        assertThat(at(bundle(withoutUnits).mergedUpToTheme().settings(), "/spacing/units")
                        .toString())
                .isEqualTo("false");
        assertThat(at(bundle(own("qwgs-block")).mergedUpToTheme().settings(), "/spacing/units")
                        .toString())
                .isEqualTo("[\"px\",\"rem\",\"%\"]");
    }

    @Test
    void ha6ClassicOnlyKeys() throws IOException {
        ThemeSupportSet supports = ThemeSupportSet.builder()
                .base()
                .add(
                        "editor-color-palette",
                        List.of(JSON.readTree("[{\"name\":\"QW Ink\",\"slug\":\"qw-ink\",\"color\":\"#111111\"}]")))
                .add("link-color", List.of())
                .add("border", List.of())
                .build();
        JsonNode classic = bundle(
                        DirectoryThemeSourceFiles.own("qwgs-classic").sources("qwgs-classic", supports, Map.of()))
                .theme()
                .rawData()
                .path("settings");
        assertThat(at(classic, "/color/defaultPalette").toString()).isEqualTo("false");
        assertThat(at(classic, "/color/defaultGradients").toString()).isEqualTo("true");
        assertThat(at(classic, "/typography/defaultFontSizes").toString()).isEqualTo("true");
        assertThat(at(classic, "/spacing/defaultSpacingSizes").toString()).isEqualTo("true");
        assertThat(at(classic, "/shadow/defaultPresets").toString()).isEqualTo("false");
        assertThat(at(classic, "/color/link").toString()).isEqualTo("true");
        assertThat(at(classic, "/border").toString())
                .isEqualTo("{\"color\":true,\"radius\":true,\"style\":true,\"width\":true}");

        JsonNode withJson = bundle(DirectoryThemeSourceFiles.own("qwgs-classic-json")
                        .sources("qwgs-classic-json", supports, Map.of()))
                .theme()
                .rawData()
                .path("settings");
        assertThat(at(withJson, "/color/defaultPalette").isMissingNode()).isTrue();
        assertThat(at(withJson, "/shadow").isMissingNode()).isTrue();
        assertThat(at(withJson, "/color/link").isMissingNode()).isTrue();
        assertThat(at(withJson, "/border").isMissingNode()).isTrue();
    }

    @Test
    void ha4ChildOverParentAndParentFile() {
        JsonNode nojson = bundle(own("qwgs-child-nojson")).theme().rawData();
        assertThat(at(nojson, "/settings/color/palette/theme").toString())
                .isEqualTo("[{\"slug\":\"qw-base\",\"color\":\"#ffffff\",\"name\":\"QW Base\"},"
                        + "{\"slug\":\"qw-text\",\"color\":\"#202020\",\"name\":\"QW Text\"}]");

        JsonNode child = bundle(own("qwgs-child")).theme().rawData();
        assertThat(at(child, "/settings/color/palette/theme").toString())
                .isEqualTo("[{\"slug\":\"qw-kid\",\"color\":\"#0e7490\",\"name\":\"QW Kid\"}]");
        assertThat(at(child, "/styles/typography/fontSize").asText()).isEqualTo("17px");
        assertThat(at(child, "/styles/color/background").asText()).isEqualTo("#f0fdfa");
    }

    @Test
    void hb2ChildFileReplacesParentFile() {
        ThemeBundle child = bundle(own("qwgs-child"));
        assertThat(child.styleVariations().stream().map(StyleVariation::title))
                .containsExactly("QWGS Child Card", "QWGS Kid", "QWGS Shared");
        assertThat(child.partials().registry(Map.of()))
                .isEqualTo(Map.of("core/group", List.of("qwgs-child-card"), "core/column", List.of("qwgs-child-card")));
        // the parent's partial is replaced, so the parent's own variation of that name is not registered
        assertThat(at(child.theme().rawData(), "/styles/blocks/core~1group/variations/qwgs-parent-card")
                        .isMissingNode())
                .isTrue();
        assertThat(at(
                                bundle(own("qwgs-child-nojson")).theme().rawData(),
                                "/styles/blocks/core~1group/variations/qwgs-parent-card/border/radius")
                        .asText())
                .isEqualTo("4px");
    }

    @Test
    void hb8PartialsRegisterBeforeTheThemeIsBuilt() {
        ThemeBundle block = bundle(own("qwgs-block"));
        assertThat(block.partials().registry(Map.of())).isEqualTo(Map.of("core/group", List.of("qwgs-card")));
        JsonNode card = at(block.theme().rawData(), "/styles/blocks/core~1group/variations/qwgs-card");
        assertThat(card.toString())
                .isEqualTo("{\"border\":{\"radius\":\"9px\",\"width\":\"1px\",\"style\":\"solid\",\"color\":"
                        + "\"#d4d0c4\"},\"color\":{\"text\":\"#2a2a2a\"},"
                        + "\"spacing\":{\"padding\":{\"top\":\"1rem\"}}}");

        ThemeSourceSet sources = own("qwgs-block");
        List<VariationFile> withoutCard = new ArrayList<>(sources.styles());
        withoutCard.removeIf(file -> file.path().equals("blocks/card.json"));
        ThemeBundle unregistered = bundle(new ThemeSourceSet(
                sources.stylesheet(),
                sources.template(),
                sources.blockTheme(),
                sources.hasThemeJson(),
                sources.compatibleWith(),
                sources.supports(),
                sources.themeJson(),
                sources.themeJsonFromParent(),
                sources.parentThemeJson(),
                withoutCard,
                sources.parentStyles(),
                sources.declaredBlockStyles()));
        assertThat(at(unregistered.theme().rawData(), "/styles/blocks/core~1group/variations")
                        .isMissingNode())
                .isTrue();
        assertThat(at(unregistered.theme().rawData(), "/styles/blocks/core~1group/color/background")
                        .asText())
                .isEqualTo("#f2efe6");
    }

    @Test
    void hb1VersionlessPartialIsNotRegistered() {
        ThemeBundle block = bundle(own("qwgs-block"));
        assertThat(block.partials().byBlock()).doesNotContainKey("core/columns");
        StyleVariation noversion = block.styleVariations().stream()
                .filter(v -> v.path().equals("sections/noversion.json"))
                .findFirst()
                .orElseThrow();
        assertThat(noversion.blockScope()).isTrue();
        assertThat(noversion.data().toString()).isEqualTo("{\"version\":3,\"title\":\"noversion\"}");
    }

    @Test
    void ha73UndecodableVariationWarnsWithItsPath() {
        assertThat(bundle(own("qwgs-block")).warnings())
                .contains("Error when decoding a JSON file at path themes/qwgs-block/styles/bad.json: Syntax error");
    }

    @Test
    void ha10UndecodableThemeJsonCounts() {
        ThemeSourceSet sources = own("qwgs-badjson");
        ThemeBundle bad = bundle(sources);
        assertThat(bad.themeHasThemeJson()).isTrue();
        assertThat(bad.warnings())
                .contains("Error when decoding a JSON file at path themes/qwgs-badjson/theme.json: Syntax error");
        ThemeBundle empty = bundle(new ThemeSourceSet(
                sources.stylesheet(),
                sources.template(),
                sources.blockTheme(),
                true,
                sources.compatibleWith(),
                sources.supports(),
                Optional.of("{\"version\":3}"),
                false,
                Optional.empty(),
                sources.styles(),
                sources.parentStyles(),
                sources.declaredBlockStyles()));
        assertThat(bad.theme().rawData().toString())
                .isEqualTo(empty.theme().rawData().toString());
    }

    @Test
    void noVersionThemeJsonWarns() {
        ThemeBundle noversion = bundle(own("qwgs-noversion"));
        assertThat(noversion.warnings())
                .containsExactly(
                        "The file themes/qwgs-noversion/theme.json has no \"version\" and is read as holding no data");
        assertThat(noversion.theme().rawData().toString()).doesNotContain("qw-lost");
        assertThat(bundle(own("qwgs-block")).warnings())
                .contains("The file themes/qwgs-block/styles/sections/noversion.json has no \"version\" and is read"
                        + " as holding no data");
    }

    @Test
    void aThemeJsonWarningNamesTheFileItCameFrom() {
        String noVersion = "{\"settings\":{}}";
        // a child's own file over a parent without one
        assertThat(bundle(child(Optional.of(noVersion), false)).warnings())
                .containsExactly("The file themes/qwgs-src-kid/theme.json has no \"version\" and is read as holding no"
                        + " data");
        // a child without a file of its own reads its parent's
        assertThat(bundle(child(Optional.of(noVersion), true)).warnings())
                .containsExactly(
                        "The file themes/qwgs-src/theme.json has no \"version\" and is read as holding no" + " data");
    }

    /** The child theme {@code qwgs-src-kid} of {@code qwgs-src} with one theme.json text and no other file. */
    private static ThemeSourceSet child(Optional<String> themeJson, boolean fromParent) {
        return new ThemeSourceSet(
                "qwgs-src-kid",
                "qwgs-src",
                false,
                true,
                Optional.empty(),
                ThemeSupportSet.builder().base().build(),
                themeJson,
                fromParent,
                Optional.empty(),
                List.of(),
                List.of(),
                Map.of());
    }

    @Test
    void withoutCoreTextTheDefaultOriginIsEmpty() {
        ThemeBundle bundle = ThemeBundle.build(
                own("qwgs-block"),
                CoreData.blockTypeData(),
                Optional.empty(),
                SanitizeTitle::of,
                UserDataLimits.defaults());
        assertThat(bundle.core().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(bundle(own("qwgs-block")).core().rawData().path("settings").isObject())
                .isTrue();
    }

    @Test
    void variationFilesAreListedWithThePartialsRegistered() {
        StyleVariation dark = bundle(own("qwgs-block")).styleVariations().stream()
                .filter(v -> v.title().equals("QWGS Dark"))
                .findFirst()
                .orElseThrow();
        assertThat(at(dark.data(), "/styles/blocks/core~1group/variations/qwgs-card")
                        .toString())
                .isEqualTo("{\"color\":{\"background\":\"#262629\"}}");
    }

    @Test
    void aBundleKeepsNoSiteDataAndWarnsOnlyForItsFiles() {
        ThemeBundle block = bundle(own("qwgs-block"));
        assertThat(block.stylesheet()).isEqualTo("qwgs-block");
        assertThat(block.warnings())
                .containsExactly(
                        "Error when decoding a JSON file at path themes/qwgs-block/styles/bad.json: Syntax error",
                        "The file themes/qwgs-block/styles/sections/noversion.json has no \"version\" and is read as"
                                + " holding no data");
        assertThat(bundle(own("qwgs-child")).warnings()).isEmpty();
    }

    private static void copyTree(Path from, Path to) throws IOException {
        if (Files.exists(to)) {
            try (Stream<Path> walk = Files.walk(to)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path path : walk.toList()) {
                Path target = to.resolve(from.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target);
                }
            }
        }
    }
}
