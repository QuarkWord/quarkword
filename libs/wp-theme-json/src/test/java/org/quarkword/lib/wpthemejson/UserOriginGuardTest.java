package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** QuarkWord's guard against CSS injection through the user's styles (a deliberate difference from WordPress). */
class UserOriginGuardTest {

    private static final ThemeJsonEnvironment ENVIRONMENT = InsecurePropertiesTest.ENVIRONMENT;
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static ThemeJson user(String content) {
        return UserContent.read(ENVIRONMENT, content).data();
    }

    @Test
    void aValueEndingInOneSemicolonIsKeptAsStored() {
        ThemeJson guarded = UserOriginGuard.apply(user("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,"
                + "\"styles\":{\"elements\":{\"h1\":{\"typography\":{\"letterSpacing\":\"-0.96px;\"}},"
                + "\"h2\":{\"typography\":{\"letterSpacing\":\"-0.96px ;\"}},"
                + "\"h3\":{\"typography\":{\"letterSpacing\":\"a;b\"}},"
                + "\"h4\":{\"typography\":{\"letterSpacing\":\"x;;\"}}}},"
                + "\"settings\":{\"custom\":{\"k;\":\"1px\",\"ok\":\"2px;\"}}}"));
        assertThat(Functions.comparable(guarded.rawData()))
                .isEqualTo("{\"version\":3,\"styles\":{\"elements\":{\"h1\":{\"typography\":{\"letterSpacing\":"
                        + "\"-0.96px;\"}},\"h2\":{\"typography\":{\"letterSpacing\":\"-0.96px ;\"}},\"h3\":"
                        + "{\"typography\":[]},\"h4\":{\"typography\":[]}}},\"settings\":{\"custom\":{\"ok\":"
                        + "\"2px;\"}}}");
    }

    @Test
    void dropsOnlyUserOriginInjection() {
        // WordPress's filter stores the colour, the text colour, the block gap and the link colour that inject CSS
        String stored = GlobalStylesFilter.filter(ENVIRONMENT, InsecurePropertiesTest.hostileContent(), false)
                .orElseThrow();
        ThemeJson filtered = user(stored);
        assertThat(Functions.comparable(filtered.rawData()))
                .contains("red;}body{display:none", "red;}body{color:blue", "1rem;}x{y:z", "</style>");
        JsonNode guarded = UserOriginGuard.apply(filtered).rawData();
        assertThat(Functions.comparable(guarded))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"ok\","
                        + "\"color\":\"#0a0\",\"name\":\"OK\"}]}},\"layout\":{\"contentSize\":\"700px\"},"
                        + "\"lightbox\":{\"enabled\":false}},\"styles\":{\"color\":{\"background\":\"#fafafa\"},"
                        + "\"typography\":{\"fontSize\":\"19px\"},\"spacing\":{\"padding\":{\"top\":\"5px\"}},"
                        + "\"elements\":{\"link\":{\"color\":[],\":hover\":{\"color\":{\"text\":\"teal\"}}},"
                        + "\"button\":{\"color\":{\"text\":\"#fff\"}}},\"blocks\":{\"core/group\":{\"color\":"
                        + "{\"text\":\"green\"}},\"core/button\":{\"variations\":{\"outline\":{\"color\":"
                        + "{\"text\":\"navy\"}}}}}}}");
        // the same values in a theme or default document are trusted, as WordPress trusts theme files
        for (Origin origin : List.of(Origin.THEME, Origin.DEFAULT, Origin.BLOCKS)) {
            ThemeJson document = ENVIRONMENT.create(filtered.rawData(), origin);
            assertThat(UserOriginGuard.apply(document)).as(origin.key()).isSameAs(document);
        }
        // the user document itself is not changed
        assertThat(Functions.comparable(filtered.rawData())).contains("red;}body{display:none");
    }

    @Test
    void dropsInjectionStoredWithoutTheFilter() {
        // an administrator's save, an import or a direct row keeps everything; the guard still drops each value
        // holding a delimiter, and nothing else (a script URL without one is left to WordPress's print-time checks)
        JsonNode guarded = UserOriginGuard.apply(user(InsecurePropertiesTest.hostileContent()))
                .rawData();
        String text = Functions.comparable(guarded);
        assertThat(text)
                .doesNotContain(";", "{\"evil\"", "</")
                .contains(
                        "\"outline\":{\"color\":{\"text\":\"navy\"},\"css\":\"x\"}",
                        "\"fine\":\"2px\"",
                        "\"wideSize\":\"expression(alert(1))\"",
                        "{\"slug\":\"u1\",\"size\":\"17px\",\"name\":\"U1\"}",
                        "{\"slug\":\"url\",\"color\":\"url(javascript:alert(1))\",\"name\":\"Url\"}");
        assertThat(guarded.path("settings").path("custom").has("evil")).isFalse();
        assertThat(guarded.path("styles").has("css")).isFalse();
        assertThat(guarded.path("styles").path("blocks").path("core/group").has("css"))
                .isFalse();
    }

    @Test
    void eachDelimiterDropsTheValue() {
        Map<String, Boolean> values =
                Map.of("a;b", true, "a{b", true, "a}b", true, "a</b", true, "a<b", false, "a/b", false, "a>b", false);
        values.forEach((value, dropped) -> {
            ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
            content.putObject("settings").putObject("custom").put(value.replace("a", "k"), "1px");
            content.putObject("styles").putObject("color").put("text", value);
            ThemeJson guarded = UserOriginGuard.apply(user(content.toString()));
            assertThat(guarded.rawData().path("styles").path("color").has("text"))
                    .as(value)
                    .isEqualTo(!dropped);
            assertThat(guarded.rawData().path("settings").path("custom").size())
                    .as("custom key " + value)
                    .isEqualTo(dropped ? 0 : 1);
        });
    }

    @Test
    void cssKeptUnlessItClosesTheStyleElement() {
        ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        content.putObject("settings").putObject("custom").put("css", "a{b:c}").put("fine", "1px");
        ObjectNode styles = content.putObject("styles");
        styles.put("css", "body{color:red;background:blue}");
        styles.putObject("color").put("text", "red{").put("background", "#fff");
        ObjectNode link = styles.putObject("elements").putObject("link");
        link.put("css", "&:hover{color:red}</style><script>x</script>");
        link.putObject("color").put("text", "teal");
        styles.putObject("blocks").putObject("core/group").put("css", "& b{color:red;}");
        JsonNode guarded = UserOriginGuard.apply(user(content.toString())).rawData();
        // custom CSS is CSS: its braces and semicolons stay, a closing tag drops it
        assertThat(guarded.path("styles").path("css").asText()).isEqualTo("body{color:red;background:blue}");
        assertThat(guarded.path("styles")
                        .path("blocks")
                        .path("core/group")
                        .path("css")
                        .asText())
                .isEqualTo("& b{color:red;}");
        assertThat(guarded.path("styles").path("elements").path("link").has("css"))
                .isFalse();
        assertThat(guarded.path("styles")
                        .path("elements")
                        .path("link")
                        .path("color")
                        .path("text")
                        .asText())
                .isEqualTo("teal");
        // any other value with a brace is dropped, a custom setting named css included
        assertThat(guarded.path("styles").path("color").has("text")).isFalse();
        assertThat(guarded.path("styles").path("color").path("background").asText())
                .isEqualTo("#fff");
        assertThat(guarded.path("settings").path("custom").has("css")).isFalse();
        assertThat(guarded.path("settings").path("custom").path("fine").asText())
                .isEqualTo("1px");
    }

    /**
     * The hostile theme's injecting values print as WordPress prints them: the guard is never applied to a theme, and
     * the theme origin passes it unchanged.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha69ThemeValuesVerbatim() throws Exception {
        TestThemes.writeHostile();
        ParityCases.Session session = ParityCases.Session.of(TestThemes.HOSTILE);
        ObjectNode in = NODES.objectNode();
        in.put("stylesheet", TestThemes.HOSTILE);
        in.put("template", TestThemes.HOSTILE);
        in.putNull("userContent");
        ObjectNode typed = in.deepCopy();
        typed.putArray("types").add("variables");
        Map<String, ParityCases.Answer> answers = ParityCases.run(List.of(
                new ParityCases.ParityCase("supports", "supports_settings", in, session),
                new ParityCases.ParityCase("variables", "global_stylesheet", typed, session)));
        ThemeJsonEnvironment environment =
                ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        typed.set("supportValues", answers.get("supports").value().path("support"));
        JsonNode ours = Functions.ours("global_stylesheet", typed, environment);
        assertThat(Functions.comparable(ours))
                .isEqualTo(Functions.comparable(answers.get("variables").value()));
        assertThat(ours.path("css").asText()).contains("--wp--preset--color--evil: red;}body{display:none;");
        ThemeJson theme = Functions.themeOrigin(typed, environment, true);
        assertThat(UserOriginGuard.apply(theme)).isSameAs(theme);
    }

    /** Font families whose names and sources hold a quote or a closing parenthesis, as the user's styles hold them. */
    private static final String FONT_CONTENT = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":"
            + "{\"typography\":{\"fontFamilies\":[{\"slug\":\"qw-a\",\"name\":\"Qw's A\",\"fontFamily\":\"QwA\","
            + "\"fontFace\":[{\"src\":\"https://f.example/a'b.woff2\"},{\"src\":[\"https://f.example/ok.woff2\","
            + "\"https://f.example/x).woff2\",\"file:./c'.ttf\"]}]},{\"slug\":\"qw-b\",\"name\":\"Qw B\","
            + "\"fontFamily\":\"Qw)B\",\"fontFace\":[{\"src\":\"https://f.example/b.woff2\"}]}]}}}";

    private static final java.util.function.UnaryOperator<String> URIS = rest -> "http://example.org/t/" + rest;

    @Test
    void userFontTextsBreakingOutOfTheirPlaceAreDropped() {
        ThemeJson guarded = UserOriginGuard.apply(user(FONT_CONTENT));
        String raw = Functions.comparable(guarded.rawData().path("settings"));
        // the display name is never printed in a face: it stays
        assertThat(raw)
                .doesNotContain("a'b", "x)", "c'", "Qw)B")
                .contains("{\"slug\":\"qw-a\",\"name\":\"Qw's A\",\"fontFamily\":\"QwA\",\"fontFace\":[[],{\"src\":"
                        + "[\"https://f.example/ok.woff2\"]}]}")
                .contains("{\"slug\":\"qw-b\",\"name\":\"Qw B\",\"fontFace\"");
        FontFaces.Result faces = FontFaces.write(FontFamilies.fromSettings(guarded.settings(), URIS));
        assertThat(FontFaces.element(faces))
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:QwA;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://f.example/ok.woff2') format('woff2');}\n</style>\n");
        assertThat(faces.warnings()).containsExactly(FontFaces.SRC_WARNING);
        // a double quote opens a CSS string, a backslash escapes the closing quote: dropped the same way
        assertThat(guardedSrc("https://f.example/q\".woff2")).isEmpty();
        assertThat(guardedSrc("https://f.example/q\\.woff2")).isEmpty();
        assertThat(guardedSrc("https://f.example/q.woff2")).containsExactly("https://f.example/q.woff2");
    }

    /**
     * Families as WordPress's font library and style variations write them: the family names quoted, a face with
     * quoted feature settings and a quoted family, a name with an apostrophe.
     */
    private static final String QUOTED_FONTS = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":"
            + "{\"typography\":{\"fontFamilies\":[{\"slug\":\"qw-code\",\"name\":\"Qw Code\",\"fontFamily\":"
            + "\"\\\"Qw Code\\\", monospace\",\"fontFace\":[{\"fontFamily\":\"Qw Code\",\"fontStyle\":\"normal\","
            + "\"fontWeight\":\"300 900\",\"src\":[\"file:./assets/fonts/qw-code.woff2\"]}]},"
            + "{\"slug\":\"qw-sans-pro\",\"name\":\"Qw Sans Pro\",\"fontFamily\":\"\\\"Qw Sans Pro\\\", system-ui\","
            + "\"fontFace\":[{\"fontFamily\":\"\\\"Qw Sans Pro\\\"\",\"fontFeatureSettings\":"
            + "\"\\\"liga\\\" 1, 'kern'\",\"fontVariationSettings\":{\"wght\":400},"
            + "\"unicodeRange\":\"U+0000-00FF\",\"src\":\"https://f.example/qw-sans-pro.woff2\"}]},"
            + "{\"slug\":\"qw-o\",\"name\":\"O'Qw\",\"fontFamily\":\"'Qw O', serif\","
            + "\"fontFace\":[{\"src\":\"https://f.example/qw-o.woff2\"}]}]}}}";

    @Test
    void quotedFamilyNamesAreKept() {
        ThemeJson user = user(QUOTED_FONTS);
        ThemeJson guarded = UserOriginGuard.apply(user);
        assertThat(Functions.comparable(guarded.rawData())).isEqualTo(Functions.comparable(user.rawData()));
        assertThat(FontFaces.element(FontFaces.write(FontFamilies.fromSettings(guarded.settings(), URIS))))
                .isEqualTo(FontFaces.element(FontFaces.write(FontFamilies.fromSettings(user.settings(), URIS))))
                .contains("font-family:\"Qw Code\";", "font-family:\"Qw Sans Pro\";", "font-family:\"Qw O\";");
        assertThat(guarded.stylesheet(
                        java.util.Set.of(StylesheetType.VARIABLES),
                        java.util.Set.of(Origin.CUSTOM),
                        StylesheetOptions.defaults()))
                .contains("--wp--preset--font-family--qw-code: \"Qw Code\", monospace;")
                .contains("--wp--preset--font-family--qw-sans-pro: \"Qw Sans Pro\", system-ui;");
    }

    @Test
    void familyNamesBreakingOutOfTheFaceAreDropped() {
        for (String family : List.of("Evil')", "Qw\\", "\"A\"B\", x", "Qw'A", "\"Qw)\", serif", "\"Qw Code, serif")) {
            assertThat(guardedFamily(NODES.objectNode().put("fontFamily", family)))
                    .as("family %s", family)
                    .doesNotContainKey("fontFamily");
        }
    }

    @Test
    void faceDescriptorsBreakingOutOfTheRuleAreDropped() {
        ObjectNode face = NODES.objectNode()
                .put("fontFamily", "Qw\"X")
                .put("fontStyle", "normal")
                .put("fontWeight", "400")
                .put("fontStretch", "'x")
                .put("fontFeatureSettings", "\"liga")
                .put("fontVariant", "\"a\" '")
                .put("unicodeRange", "U+0\\")
                .put("ascentOverride", "90%")
                .put("src", "https://f.example/q.woff2");
        face.putObject("fontVariationSettings").put("wght\"", 400);
        JsonNode guarded = guardedFamily(NODES.objectNode()
                        .put("fontFamily", "Q")
                        .set("fontFace", NODES.arrayNode().add(face)))
                .get("fontFace")
                .get(0);
        assertThat(Functions.comparable(guarded))
                .isEqualTo("{\"fontStyle\":\"normal\",\"fontWeight\":\"400\",\"ascentOverride\":\"90%\","
                        + "\"src\":\"https://f.example/q.woff2\"}");
    }

    /** The guarded user font family built from the given members, with slug {@code q}. */
    private static Map<String, JsonNode> guardedFamily(ObjectNode members) {
        ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        ObjectNode family = content.putObject("settings")
                .putObject("typography")
                .putArray("fontFamilies")
                .addObject()
                .put("slug", "q");
        family.setAll(members);
        Map<String, JsonNode> out = new java.util.LinkedHashMap<>();
        UserOriginGuard.apply(user(content.toString()))
                .settings()
                .path("typography")
                .path("fontFamilies")
                .path("custom")
                .path(0)
                .properties()
                .forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    /** The sources left of one user font face with the given source. */
    private static List<String> guardedSrc(String src) {
        ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        content.putObject("settings")
                .putObject("typography")
                .putArray("fontFamilies")
                .addObject()
                .put("slug", "q")
                .put("fontFamily", "Q")
                .putArray("fontFace")
                .addObject()
                .putArray("src")
                .add(src);
        List<String> out = new java.util.ArrayList<>();
        UserOriginGuard.apply(user(content.toString()))
                .settings()
                .path("typography")
                .path("fontFamilies")
                .path("custom")
                .path(0)
                .path("fontFace")
                .path(0)
                .path("src")
                .forEach(s -> out.add(s.asText()));
        return out;
    }

    @Test
    void themeFontTextsKeepTheirBytes() {
        ThemeJson theme = ENVIRONMENT.create(
                SheetFixtures.json(FONT_CONTENT.replace(",\"isGlobalStylesUserThemeJSON\":true", "")), Origin.THEME);
        assertThat(UserOriginGuard.apply(theme)).isSameAs(theme);
        String element = FontFaces.element(FontFamilies.fromSettings(theme.settings(), URIS));
        assertThat(element)
                .contains("src:url('https://f.example/a'b.woff2') format('woff2');")
                .contains("src:url('https://f.example/x).woff2') format('woff2'), "
                        + "url('http://example.org/t/c'.ttf') format('truetype');")
                .contains("@font-face{font-family:Qw)B;");
    }
}
