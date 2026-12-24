package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.quarkword.theme.deployment.Bounded.bounded;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeDeclaration.BlockStyle;
import org.quarkword.theme.ThemeDeclaration.PatternCategory;
import org.quarkword.theme.ThemeDeclaration.Style;
import org.quarkword.theme.runtime.DeclarationException;
import org.quarkword.theme.runtime.DeclarationReader;

/** A theme's {@code quarkword-theme.json}: every field, and every file the build refuses with the place at fault. */
class ThemeDeclarationTest {

    static final Path DECLARATIONS = Path.of("src/test/resources/declarations").toAbsolutePath();

    /** The indexed files of the declaring theme {@code qwa-decl}. */
    static final Set<String> FILES =
            Set.of("assets/css/editor-style.css", "index.php", "qute/index.html", "style.css", "style.min.css");

    @TempDir
    Path temp;

    @Test
    void readsEveryField() throws DeclarationException {
        ThemeDeclaration declaration = DeclarationReader.read("""
                {
                  "version": 1,
                  "compatibleWith": "qwa-other",
                  "contentWidth": 640,
                  "supports": [["post-formats", ["aside", "video"]], ["align-wide"], ["custom-logo", {"height": 100}],
                    ["qwa-custom-feature", "a", 2, null]],
                  "removeSupports": ["core-block-patterns"],
                  "editorStyles": ["assets/css/editor-style.css"],
                  "styles": [
                    {"handle": "x-style", "src": "style.min.css", "deps": ["wp-block-library"], "ver": "1.5",
                      "media": "screen", "path": true},
                    {"handle": "x-plain", "src": "style.css"}
                  ],
                  "blockStyles": [
                    {"block": "core/list", "name": "checkmark-list", "label": "Checkmark",
                      "inlineStyle": "ul.is-style-checkmark-list{padding:0}"},
                    {"block": "core/quote", "name": "plain", "label": "Plain"}
                  ],
                  "patternCategories": [
                    {"name": "x_page", "label": "Pages", "description": "Whole pages"},
                    {"name": "x_post", "label": "Posts"}
                  ],
                  "bindingSources": ["twentytwentyfive/format"]
                }
                """, FILES, "qwa-decl");

        assertThat(declaration.version()).isEqualTo(1);
        assertThat(declaration.compatibleWith()).contains("qwa-other");
        assertThat(declaration.contentWidth()).isEqualTo(OptionalInt.of(640));
        assertThat(declaration.supports())
                .extracting(call -> call.feature() + " " + call.args())
                .containsExactly(
                        "post-formats [[\"aside\",\"video\"]]",
                        "align-wide []",
                        "custom-logo [{\"height\":100}]",
                        "qwa-custom-feature [\"a\", 2, null]");
        assertThat(declaration.removeSupports()).containsExactly("core-block-patterns");
        assertThat(declaration.editorStyles()).containsExactly("assets/css/editor-style.css");
        assertThat(declaration.styles())
                .containsExactly(
                        new Style(
                                "x-style",
                                "style.min.css",
                                List.of("wp-block-library"),
                                Optional.of("1.5"),
                                "screen",
                                true),
                        new Style("x-plain", "style.css", List.of(), Optional.empty(), "all", false));
        assertThat(declaration.blockStyles())
                .containsExactly(
                        new BlockStyle(
                                "core/list",
                                "checkmark-list",
                                "Checkmark",
                                Optional.of("ul.is-style-checkmark-list{padding:0}")),
                        new BlockStyle("core/quote", "plain", "Plain", Optional.empty()));
        assertThat(declaration.patternCategories())
                .containsExactly(
                        new PatternCategory("x_page", "Pages", Optional.of("Whole pages")),
                        new PatternCategory("x_post", "Posts", Optional.empty()));
        assertThat(declaration.bindingSources()).containsExactly("twentytwentyfive/format");

        assertThat(DeclarationReader.read("{\"version\": 1}", FILES)).isEqualTo(ThemeDeclaration.NONE);
        assertThat(DeclarationReader.read("{\"version\": 1, \"compatibleWith\": \"qwa-group/qwa-nested\"}", FILES)
                        .compatibleWith())
                .contains("qwa-group/qwa-nested");
    }

    @Test
    void argumentsAreCopiedInAndOut() throws DeclarationException {
        ThemeDeclaration declaration =
                DeclarationReader.read("{\"version\": 1, \"supports\": [[\"html5\", [\"gallery\"]]]}", FILES);

        ((com.fasterxml.jackson.databind.node.ArrayNode)
                        declaration.supports().get(0).args().get(0))
                .add("caption");

        assertThat(declaration.supports().get(0).args().get(0)).hasToString("[\"gallery\"]");
    }

    @Test
    void refusesWhatItCannotRead() throws IOException {
        Map<String, String> refusals = new LinkedHashMap<>();
        refusals.put("not-an-object", "must be a JSON object");
        refusals.put("trailing-object", "not valid JSON: more text after the JSON object");
        refusals.put("nul-in-text", "/blockStyles/0/label: contains a NUL character");
        refusals.put("nul-in-key", "/supports/0/1/wid\\u0000th: the key contains a NUL character");
        refusals.put("unknown-key", "/colour: unknown key");
        refusals.put("unknown-nested-key", "/styles/0/inline: unknown key");
        refusals.put("version-missing", "/version: is missing");
        refusals.put("version-2", "/version: must be 1");
        refusals.put("version-text", "/version: must be 1");
        refusals.put("supports-not-a-list", "/supports: must be a list");
        String entry = ": must be a list starting with the feature name, as [\"align-wide\"]";
        refusals.put("support-not-a-list", "/supports/0" + entry);
        refusals.put("support-empty", "/supports/0" + entry);
        refusals.put("support-without-name", "/supports/0" + entry);
        String thumbnails = "/supports/0/1: post-thumbnails takes a list of post types (WordPress fails on any other)";
        refusals.put("post-thumbnails-text", thumbnails);
        refusals.put("post-thumbnails-true", thumbnails);
        String logo = "/supports/0/1: custom-logo takes an object of settings (WordPress fails on any other)";
        refusals.put("custom-logo-false", logo);
        refusals.put("custom-logo-null", logo);
        String settings = " takes an object of settings (WordPress fails on a text, a number or true)";
        refusals.put("custom-header-text", "/supports/0/1: custom-header" + settings);
        refusals.put("custom-header-number", "/supports/0/1: custom-header" + settings);
        refusals.put("custom-background-true", "/supports/0/1: custom-background" + settings);
        String width = "/contentWidth: must be a whole number of pixels from 1 to 100000";
        refusals.put("content-width-zero", width);
        refusals.put("content-width-too-wide", width);
        refusals.put("content-width-fraction", width);
        refusals.put("content-width-text", width);
        refusals.put("compatible-with-itself", "/compatibleWith: names the theme itself");
        String name = " is not a theme directory name (one or two non-empty parts separated by /, without : < > * ?"
                + " \" or |)";
        refusals.put("compatible-with-colon", "/compatibleWith: \"qwa:decl\"" + name);
        refusals.put("compatible-with-three-parts", "/compatibleWith: \"a/b/c\"" + name);
        refusals.put("compatible-with-empty", "/compatibleWith: \"\"" + name);
        refusals.put("style-parent-path", "/styles/0/src: \"../qwa-other/style.css\" is not a file of the theme");
        refusals.put("style-absolute-path", "/styles/0/src: \"/etc/passwd\" is not a file of the theme");
        refusals.put("style-url", "/styles/0/src: \"https://example.org/x.css\" is not a file of the theme");
        refusals.put("style-backslash", "/styles/0/src: \"assets\\a.css\" is not a file of the theme");
        refusals.put("style-percent-encoded", "/styles/0/src: \"style%2emin.css\" is not a file of the theme");
        refusals.put("style-missing-file", "/styles/0/src: \"missing.css\" is not a file of the theme");
        refusals.put("style-under-qute", "/styles/0/src: \"qute/index.html\" is under qute/, which is never served");
        refusals.put("style-php", "/styles/0/src: \"INDEX.PHP\" is a PHP file, which is never served");
        refusals.put("style-handle-twice", "/styles/1/handle: the handle \"x-style\" is used by /styles/0 too");
        refusals.put("style-without-handle", "/styles/0/handle: is missing");
        refusals.put("style-path-text", "/styles/0/path: must be true or false");
        refusals.put("style-ver-number", "/styles/0/ver: must be a string");
        refusals.put(
                "editor-style-missing-file", "/editorStyles/0: \"assets/css/missing.css\" is not a file of the theme");
        refusals.put("editor-style-php", "/editorStyles/0: \"index.php\" is a PHP file, which is never served");
        refusals.put("remove-supports-number", "/removeSupports/0: must be a string");
        refusals.put("block-style-without-label", "/blockStyles/0/label: is missing");
        refusals.put("pattern-category-empty-name", "/patternCategories/0/name: must not be empty");
        String binding = " is not a namespace and a name of lower-case letters, digits and hyphens separated by / (as"
                + " theme/format)";
        refusals.put("binding-source-capitals", "/bindingSources/0: \"Theme/Format\"" + binding);
        refusals.put("binding-source-one-part", "/bindingSources/0: \"format\"" + binding);
        refusals.put("binding-source-three-parts", "/bindingSources/0: \"a/b/c\"" + binding);
        refusals.put(
                "binding-source-unknown",
                "/bindingSources/1: \"acme/x\" is not a block bindings source QuarkWord provides (only"
                        + " twentytwentyfive/format)");
        Map<String, String> jsonErrors = new LinkedHashMap<>();
        jsonErrors.put("not-json", ": not valid JSON: Unexpected end-of-input");
        jsonErrors.put("trailing-text", "not valid JSON: Unrecognized token 'x'");
        jsonErrors.put("duplicate-key", "/version: not valid JSON: Duplicate field 'version'");

        Set<String> covered = new TreeSet<>(refusals.keySet());
        covered.addAll(jsonErrors.keySet());
        assertThat(covered).isEqualTo(files());

        refusals.forEach((file, message) -> assertThat(refusal(file)).as(file).hasMessage(message));
        jsonErrors.forEach((file, message) -> assertThat(refusal(file)).as(file).hasMessageContaining(message));
    }

    @Test
    void hostileDeclarationsAreBoundedAndRefused() {
        String large = "{\"version\": 1, \"compatibleWith\": \"" + "a".repeat(4 * 1024 * 1024) + "\"}";
        assertThat(bounded("4 MiB", large.length(), () -> catchThrowable(() -> DeclarationReader.read(large, FILES))))
                .hasMessage("is larger than 4194304 characters");

        String hundredThousand = supports(100_000);
        assertThat(bounded(
                        "100,000 supports",
                        hundredThousand.length(),
                        () -> catchThrowable(() -> DeclarationReader.read(hundredThousand, FILES))))
                .hasMessage("has more than 20000 values");

        String tenThousand = supports(10_000);
        assertThat(bounded(
                        "10,000 supports",
                        tenThousand.length(),
                        () -> catchThrowable(() -> DeclarationReader.read(tenThousand, FILES))))
                .hasMessage("has more than 20000 values");

        String deep = "{\"version\": 1, \"supports\": [[\"x\", " + "[".repeat(100_000) + "]".repeat(100_000) + "]]}";
        assertThat(bounded("deep", deep.length(), () -> catchThrowable(() -> DeclarationReader.read(deep, FILES))))
                .isInstanceOf(DeclarationException.class)
                .hasMessage("/supports/0/1" + "/0".repeat(61) + ": nested deeper than 64 levels");

        String longKey = "{\"version\": 1, \"supports\": [[\"custom-logo\", {\"" + "k".repeat(60_000) + "\": 1}]]}";
        assertThat(bounded(
                        "long key",
                        longKey.length(),
                        () -> catchThrowable(() -> DeclarationReader.read(longKey, FILES))))
                .isInstanceOf(DeclarationException.class)
                .hasMessage("/supports/0/1: has a key longer than 50000 characters");
        String longNumber = "{\"version\": 1, \"contentWidth\": " + "1".repeat(1_500) + "}";
        assertThat(bounded(
                        "long number",
                        longNumber.length(),
                        () -> catchThrowable(() -> DeclarationReader.read(longNumber, FILES))))
                .isInstanceOf(DeclarationException.class)
                .hasMessage("/contentWidth: has a number longer than 1000 characters");

        assertThat(catchThrowable(() -> DeclarationReader.read(null, FILES))).hasMessage("is empty, not a JSON object");
        assertThat(catchThrowable(() -> DeclarationReader.read(" \n", FILES)))
                .hasMessage("is empty, not a JSON object");
        assertThat(catchThrowable(() -> DeclarationReader.read(
                        "{\"version\": 1, \"styles\": [{\"handle\": \"x\"," + " \"src\": \"style.css\"}]}", null)))
                .hasMessage("/styles/0/src: \"style.css\" is not a file of the theme");
        assertThat(catchThrowable(() -> DeclarationReader.read(
                        "{\"version\": 1, \"bindingSources\": [\"x/\\u001b[31m" + "y".repeat(200) + "\"]}", FILES)))
                .hasMessage("/bindingSources/0: \"x/\\u001b[31m" + "y".repeat(73) + "\u2026\" is not a namespace and a"
                        + " name of lower-case letters, digits and hyphens separated by / (as theme/format)");
    }

    @Test
    void boundsAreInclusive() throws DeclarationException {
        assertThat(DeclarationReader.read(supports(1_000), FILES).supports()).hasSize(1_000);
        assertThatThrownBy(() -> DeclarationReader.read(supports(1_001), FILES))
                .hasMessage("/supports: has more than 1000 entries");
        assertThat(DeclarationReader.read(values(20_000), FILES).supports()).hasSize(1);
        assertThatThrownBy(() -> DeclarationReader.read(values(20_001), FILES))
                .hasMessage("has more than 20000 values");
        String nested = "{\"version\": 1, \"supports\": [[\"x\", " + "[".repeat(61) + "]".repeat(61) + "]]}";
        assertThat(DeclarationReader.read(nested, FILES).supports()).hasSize(1);
        String deeper = "{\"version\": 1, \"supports\": [[\"x\", " + "[".repeat(62) + "]".repeat(62) + "]]}";
        assertThatThrownBy(() -> DeclarationReader.read(deeper, FILES))
                .hasMessage("/supports/0/1" + "/0".repeat(61) + ": nested deeper than 64 levels");
    }

    @Test
    void buildNamesTheFileAndPointer() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Path theme = Files.createDirectories(root.resolve("qwa-decl/templates"));
        Files.writeString(theme.resolve("index.html"), "<p>x</p>\n");
        Files.writeString(theme.getParent().resolve("style.css"), "/*\nTheme Name: QWA Decl\n*/\n");
        Files.writeString(
                theme.getParent().resolve(DeclarationReader.FILE),
                "{\"version\": 1, \"supports\": [[\"post-thumbnails\", \"post\"]]}");
        Path kid = Files.createDirectories(root.resolve("qwa-declkid"));
        Files.writeString(kid.resolve("style.css"), "/*\nTheme Name: QWA Decl Kid\nTemplate: qwa-decl\n*/\n");
        Files.writeString(
                kid.resolve(DeclarationReader.FILE), "{\"version\": 1, \"editorStyles\": [\"style.min.css\"]}");

        ThemeIndexer.Result result =
                ThemeIndexer.index(List.of(new ThemeRoot(root.toString(), root, false)), Optional.of("qwa-decl"));
        ThemeQuteProcessor.DeclarationCheck check = ThemeQuteProcessor.declarations(result.themes());

        assertThat(check.problems())
                .containsExactly(
                        root + "/qwa-decl/quarkword-theme.json: /supports/0/1: post-thumbnails takes a list of post"
                                + " types (WordPress fails on any other)",
                        root + "/qwa-declkid/quarkword-theme.json: /editorStyles/0: \"style.min.css\" is not a file"
                                + " of the theme");
        assertThat(check.warnings()).isEmpty();
    }

    private static DeclarationException refusal(String file) {
        Throwable thrown;
        try {
            String json = Files.readString(DECLARATIONS.resolve(file + ".json"), StandardCharsets.UTF_8);
            thrown = catchThrowable(() -> DeclarationReader.read(json, FILES, "qwa-decl"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        assertThat(thrown).as(file).isInstanceOf(DeclarationException.class);
        return (DeclarationException) thrown;
    }

    private static Set<String> files() throws IOException {
        try (Stream<Path> list = Files.list(DECLARATIONS)) {
            Set<String> names = new TreeSet<>();
            list.forEach(path -> names.add(path.getFileName().toString().replace(".json", "")));
            return names;
        }
    }

    /**
     * A declaration of exactly n JSON values: the object, its version, the supports list, one call with its name and
     * its argument list, and n - 6 numbers in that list.
     */
    static String values(int n) {
        StringBuilder json = new StringBuilder("{\"version\": 1, \"supports\": [[\"qwa-many\", [");
        for (int i = 0; i < n - 6; i++) {
            json.append(i == 0 ? "0" : ",0");
        }
        return json.append("]]]}").toString();
    }

    /** A declaration of n {@code align-wide} calls. */
    static String supports(int n) {
        StringBuilder json = new StringBuilder("{\"version\": 1, \"supports\": [");
        for (int i = 0; i < n; i++) {
            json.append(i == 0 ? "" : ",").append("[\"align-wide\"]");
        }
        return json.append("]}").toString();
    }
}
