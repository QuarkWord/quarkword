package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Font faces: the families read from theme.json data and the {@code wp-fonts-local} text. The inputs are QuarkWord's
 * own ({@code font-cases.json}, the {@code qwtj-child-fonts} theme); each expected value is WordPress's answer for the
 * same input (the parity tests compare every case of the file with a booted WordPress).
 */
class FontFacesTest {

    static final Path FONT_CASES = Path.of("src/test/resources/font-cases.json");
    static final JsonNode CASES = read();

    /** {@code get_theme_file_uri} of the child theme {@code qwtj-child-fonts} over {@code qwtj-parent}. */
    static final UnaryOperator<String> CHILD_FONTS_URIS = Functions.uris(
            PhpArrays.NODES.objectNode().put("stylesheet", "qwtj-child-fonts").put("template", "qwtj-parent"));

    private static JsonNode read() {
        try {
            return OracleJson.MAPPER.readTree(FONT_CASES.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The families of a {@code fonts} case. */
    static List<JsonNode> fonts(String id) {
        JsonNode fonts = CASES.path("fonts").path(id);
        assertThat(fonts.isMissingNode()).as(id).isFalse();
        return PhpArrays.values(fonts);
    }

    /** The element and the notices for a {@code fonts} case. */
    private static void assertFaces(String id, String element, String... warnings) {
        FontFaces.Result faces = FontFaces.write(fonts(id));
        assertThat(FontFaces.element(faces)).as(id).isEqualTo(element);
        assertThat(FontFaces.element(fonts(id))).as(id).isEqualTo(element);
        assertThat(faces.warnings()).as(id).containsExactly(warnings);
        String css = element.isEmpty() ? "" : element.substring(31, element.length() - 10);
        assertThat(FontFaces.css(fonts(id))).as(id).isEqualTo(css);
    }

    /** The families of a {@code settings} case, as WordPress gives them (JSON text). */
    private static void assertFamilies(String id, String json) {
        JsonNode settings = CASES.path("settings").path(id);
        assertThat(settings.isMissingNode()).as(id).isFalse();
        assertThat(text(FontFamilies.fromSettings(settings, CHILD_FONTS_URIS)))
                .as(id)
                .isEqualTo(normal(json));
    }

    static String text(List<JsonNode> families) {
        return Functions.comparable(PhpArrays.NODES.arrayNode().addAll(families));
    }

    static String normal(String json) {
        try {
            return Functions.comparable(OracleJson.MAPPER.readTree(json));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Defaults first (family, style, weight, display), then the face's other valid properties in their order; unknown
     * keys dropped.
     */
    @Test
    void hb26DeclarationOrder() {
        assertFaces(
                "declaration-order",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Sans\";"
                        + "font-style:normal;font-weight:500;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');unicode-range:U+0-FF;"
                        + "ascent-override:90%;}\n</style>\n");
        assertFaces(
                "keys-order",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:K;font-style:italic;"
                        + "font-weight:300;font-display:swap;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
    }

    /** A display outside the five keywords (case included) becomes {@code fallback}. */
    @Test
    void hb26FontDisplayFallback() {
        assertFaces(
                "font-display",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:QwMono;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:QwMono;font-style:normal;font-weight:400;font-display:swap;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:QwMono;font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
    }

    /** A value PHP's {@code empty} treats as empty is left out, defaults included; a space is not empty. */
    @Test
    void hb26EmptyValuesLeftOut() {
        assertFaces(
                "empty-values",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:QwMono;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
        assertFaces(
                "empty-values-other",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-display:auto;"
                        + "src:url('a.woff2') format('woff2');font-feature-settings: ;}\n"
                        + "</style>\n");
    }

    /** A name with a space and no quote is put in double quotes; a tab, a quote or a line feed changes nothing. */
    @Test
    void hb26QuotedFamilyWithSpace() {
        assertFaces(
                "quotes",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Sans\";"
                        + "font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:\"Qw Sans\";font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:'Qw Sans';font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:Qw\tSans;font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:\" \";font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
        assertFaces(
                "family-whitespace",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:\" A \";font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('a.woff2') format('woff2');}\n"
                        + "@font-face{font-family:A B';font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('a.woff2') format('woff2');}\n</style>\n");
        assertFaces(
                "family-line-feed",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A\n"
                        + "B;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
    }

    /** An object or list of variation settings is written pair after pair with nothing between pairs. */
    @Test
    void hb26VariationSettingsWithoutSeparator() {
        assertFaces(
                "variation-settings",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');"
                        + "font-variation-settings:wght 400wdth 100;}\n"
                        + "@font-face{font-family:B;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');"
                        + "font-variation-settings:'wght' 400;}\n@font-face{font-family:C;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:D;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');"
                        + "font-variation-settings:0 a1 b;}\n@font-face{font-family:E;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');"
                        + "font-variation-settings:x Array;}\n</style>\n");
    }

    /** Lists and objects as {@code Array}, {@code true} as 1, floats with 14 digits, any text weight. */
    @Test
    void hb26ValuesWrittenAsPhpWritesThem() {
        assertFaces(
                "array-values",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:Array;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');font-feature-settings:Array;"
                        + "}\n</style>\n");
        assertFaces(
                "scalar-values",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');unicode-range:1;"
                        + "size-adjust:1.5;ascent-override:1.0E+20;}\n"
                        + "</style>\n");
        assertFaces(
                "weight-text",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:bold;font-display:fallback;src:url('a.woff2') format('woff2');}\n"
                        + "@font-face{font-family:A;font-style:normal;font-weight:-1;font-display:fallback;"
                        + "src:url('a.woff2') format('woff2');}\n</style>\n");
    }

    /** Faces without a text family, a usable source or a text or integer weight are dropped with a notice each. */
    @Test
    void hb26InvalidFacesDroppedWithNotices() {
        assertFaces(
                "weight-types",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:E;font-style:normal;"
                        + "font-weight:700;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n",
                FontFaces.WEIGHT_WARNING,
                FontFaces.WEIGHT_WARNING,
                FontFaces.WEIGHT_WARNING,
                FontFaces.WEIGHT_WARNING);
        assertFaces(
                "family-types",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:ok;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n",
                FontFaces.FAMILY_WARNING,
                FontFaces.FAMILY_WARNING,
                FontFaces.FAMILY_WARNING,
                FontFaces.FAMILY_WARNING);
        assertFaces(
                "src-types",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:G;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.ttf') format('truetype');}\n"
                        + "</style>\n",
                FontFaces.SRC_WARNING,
                FontFaces.SRC_WARNING,
                FontFaces.SRC_ENTRY_WARNING,
                FontFaces.SRC_ENTRY_WARNING,
                FontFaces.SRC_WARNING,
                FontFaces.SRC_ENTRY_WARNING,
                FontFaces.SRC_WARNING,
                FontFaces.SRC_ENTRY_WARNING,
                FontFaces.SRC_WARNING);
        assertFaces("src-array-entry", "", FontFaces.SRC_ENTRY_WARNING);
    }

    /**
     * {@code data:} URLs first as written, then the last file of each extension in the order woff2, woff, ttf, eot,
     * otf.
     */
    @Test
    void hb27SrcOrder() {
        assertFaces(
                "three-sources",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:QwMono;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url(data:font/woff2;base64,AAAA),"
                        + " url('https://cdn.example/qwmono.woff') format('woff'),"
                        + " url('http://example.org/wp-content/themes/qwtj-child-fonts/assets/fonts/qwmono.otf'"
                        + ") format('opentype');}\n</style>\n");
        assertFaces(
                "src-order",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:QwMono;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url(data:font/woff2;base64,AAAA),"
                        + " url( data:x), url(data:y), url('.woff2') format('woff2'),"
                        + " url('https://cdn.example/qw2.woff') format('woff'),"
                        + " url('https://cdn.example/qw.ttf') format('truetype'),"
                        + " url('https://cdn.example/qw.eot') format('embedded-opentype'),"
                        + " url('https://cdn.example/qwa.otf') format('opentype');}\n"
                        + "</style>\n");
        assertFaces(
                "src-keyed",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url(data:q),"
                        + " url('a.woff2') format('woff2');}\n</style>\n");
        assertFaces(
                "src-data-trim",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url(  data:z ), url(\tdata:q);}\n"
                        + "</style>\n");
    }

    /** A query string makes the extension unreadable: the only source is dropped and the face has no {@code src}. */
    @Test
    void hb27QueryStringDropped() {
        assertFaces(
                "src-query-only",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:QwMono;font-style:normal;"
                        + "font-weight:400;font-display:fallback;}\n"
                        + "</style>\n");
    }

    /**
     * The extension is PHP's {@code pathinfo} extension: trailing slashes ignored, letter case kept, backslashes not
     * separators.
     */
    @Test
    void hb27ExtensionReadAsPathinfo() {
        assertFaces(
                "pathinfo",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:P0;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('a.woff2/') format('woff2');}\n"
                        + "@font-face{font-family:P1;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('a.woff2//') format('woff2');}\n@font-face{font-family:P2;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('/a.woff2') format('woff2');}\n"
                        + "@font-face{font-family:P3;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('a/.woff2') format('woff2');}\n@font-face{font-family:P4;font-style:normal;"
                        + "font-weight:400;font-display:fallback;}\n"
                        + "@font-face{font-family:P5;font-style:normal;font-weight:400;font-display:fallback;}"
                        + "\n@font-face{font-family:P6;font-style:normal;font-weight:400;font-display:fallback;"
                        + "}\n@font-face{font-family:P7;font-style:normal;font-weight:400;"
                        + "font-display:fallback;}\n@font-face{font-family:P8;font-style:normal;"
                        + "font-weight:400;font-display:fallback;}\n"
                        + "@font-face{font-family:P9;font-style:normal;font-weight:400;font-display:fallback;}"
                        + "\n@font-face{font-family:P10;font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url('a\\b.ttf') format('truetype');}\n"
                        + "@font-face{font-family:P11;font-style:normal;font-weight:400;font-display:fallback;}"
                        + "\n@font-face{font-family:P12;font-style:normal;font-weight:400;"
                        + "font-display:fallback;}\n@font-face{font-family:P13;font-style:normal;"
                        + "font-weight:400;font-display:fallback;}\n"
                        + "@font-face{font-family:P14;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('a..woff') format('woff');}\n@font-face{font-family:P15;font-style:normal;"
                        + "font-weight:400;font-display:fallback;}\n"
                        + "@font-face{font-family:P16;font-style:normal;font-weight:400;font-display:fallback;}"
                        + "\n@font-face{font-family:P17;font-style:normal;font-weight:400;"
                        + "font-display:fallback;src:url(data:);}\n@font-face{font-family:P18;"
                        + "font-style:normal;font-weight:400;font-display:fallback;}\n"
                        + "@font-face{font-family:P19;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url(' .woff2') format('woff2');}\n</style>\n");
    }

    /** The whole text goes through {@code wp_strip_all_tags}: a tag in a name is removed with what follows it. */
    @Test
    void hb28StripAllTags() {
        assertFaces(
                "strip-tags",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:Qw;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "@font-face{font-family:B;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2'),"
                        + " url('https://cdn.example/qw.woff') format('woff');}\n"
                        + "@font-face{font-family:C\n</style>\n");
        assertFaces("strip-to-nothing", "<style class=\"wp-fonts-local\">\n@font-face{font-family:\n" + "</style>\n");
    }

    /** No element when no face survives; families that are not lists or objects are skipped, their keys ignored. */
    @Test
    void hb28ElementOnlyWhenAFaceSurvives() {
        assertFaces("none-survive", "", FontFaces.SRC_WARNING);
        assertFaces(
                "family-not-array",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:ok;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://cdn.example/qw.woff2') format('woff2');}\n"
                        + "</style>\n");
        assertFaces(
                "fonts-keyed",
                "<style class=\"wp-fonts-local\">\n@font-face{font-family:A;font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('a.woff2') format('woff2');}\n"
                        + "@font-face{font-family:B;font-style:normal;font-weight:400;font-display:fallback;"
                        + "src:url('b.woff2') format('woff2');}\n</style>\n");
    }

    /** Origins in the settings' order, a family repeated by a later origin listed again. */
    @Test
    void hb23FamiliesOfEveryOriginWithoutDeduplication() {
        assertFamilies(
                "origins-order",
                "[[{\"src\":[\"https://fonts.example/qw-a.woff2\"],\"font-family\":\"QwA\"}],"
                        + "[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-b.woff"
                        + "2\"],\"font-family\":\"Qw B\"}],"
                        + "[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-a.woff"
                        + "2\"],\"font-family\":\"QwA\",\"font-weight\":\"700\"}],"
                        + "[{\"src\":[\"https://fonts.example/qw-a.woff2\"],\"font-family\":\"QwA\","
                        + "\"font-style\":\"italic\"}]]");
    }

    /**
     * The name is the part before the first comma with quotes trimmed; numbers and {@code true} as PHP writes them;
     * empty names skipped.
     */
    @Test
    void hb23FamilyNameCutAtFirstComma() {
        assertFamilies(
                "names",
                "[[{\"src\":[\"a.woff2\"],\"font-family\":\"Qw Mono\"}],[{\"src\":[\"a.woff2\"],"
                        + "\"font-family\":\" Qw Serif \"}],[{\"src\":[\"a.woff2\"],\"font-family\":\"5\"}],"
                        + "[{\"src\":[\"a.woff2\"],\"font-family\":\"1\"}],[{\"src\":[\"a.woff2\"],"
                        + "\"font-family\":\"1.5\"}],[{\"src\":[\"a.woff2\"],\"font-family\":\"  \"}],"
                        + "[{\"src\":[\"a.woff2\"],\"font-family\":\"a\"}],[{\"src\":[\"a.woff2\"],"
                        + "\"font-family\":\"a\"}],[{\"src\":[\"a.woff2\"],\"font-family\":\"\\tA\"}]]");
        assertFamilies("names-zero", "[[{\"src\":[\"a.woff2\"],\"font-family\":\"00\"}]]");
    }

    /** The family's name replaces whatever name the face gives, in either spelling. */
    @Test
    void hb23FaceTakesTheFamilyName() {
        assertFamilies(
                "face-family",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/b.woff2\"],"
                        + "\"font-family\":\"Outer\"},{\"font-family\":\"Outer\",\"src\":[\"x.woff\"]},"
                        + "{\"font-family\":\"Outer\",\"src\":[\"x.woff\"]}]]");
        assertFamilies(
                "face-family-other-cases",
                "[[{\"src\":[\"a\"],\"font-family\":\"F\"},{\"src\":[\"a\"],\"font-family\":\"F\"}]]");
    }

    /**
     * Empty faces, definitions and origins that are not lists or objects are skipped; a {@code null} face is an empty
     * face.
     */
    @Test
    void hb23ShapesWordPressSkips() {
        assertFamilies(
                "faces",
                "[[{\"src\":[\"a.woff2\"],\"font-family\":\"F\"},{\"src\":[\"a.woff2\"],"
                        + "\"font-family\":\"F\"}],[{\"font-family\":\"F\"}],[{\"font-family\":\"F\"}],"
                        + "[{\"font-family\":\"F\"}]]");
        assertFamilies("definitions", "[[{\"src\":[\"a.woff2\"],\"font-family\":\"F\"}]]");
        assertFamilies("origin-not-array", "[[{\"src\":[\"a.woff2\"],\"font-family\":\"F\"}]]");
        assertFamilies("families-text", "[]");
        assertFamilies("families-list", "[[{\"src\":[\"a.woff2\"],\"font-family\":\"F\"}]]");
    }

    /**
     * Keys in kebab case as WordPress walks them: later keys win, integer keys are dropped, {@code src} resolved first.
     */
    @Test
    void hb23KeysInKebabCase() {
        assertFamilies(
                "kebab",
                "[[{\"src\":[\"a\"],\"font-family\":\"A\",\"x-foo\":1,\"foo-bar-baz\":2,"
                        + "\"font-weight\":4,\"a-1-b\":5,\"x\":7}]]");
        assertFamilies(
                "kebab-odd",
                "[[{\"src\":[\"a\"],\"\":1,\"font-family\":\"F\",\"abc\":2,\"a-bc\":3,\"a-b\":5,"
                        + "\"x\":6,\"\u00e9-a\":7,\"x-1-y-2\":8,\"font-weight-1\":9}]]");
        assertFamilies(
                "kebab-collisions",
                "[[{\"font-weight\":\"2\",\"src\":[\"a\"],\"font-family\":\"A\"},"
                        + "{\"font-weight\":\"1\",\"src\":[\"a\"],\"font-family\":\"A\"}]]");
        assertFamilies("integer-keys", "[[{\"src\":[\"a\"],\"01\":\"w\",\"font-family\":\"F\"}]]");
        assertFamilies(
                "src-other-cases",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/y.woff2\"],"
                        + "\"font-family\":\"F\"},{\"src\":\"file:./x.woff2\",\"font-family\":\"F\"},"
                        + "{\"font-family\":\"F\",\"src\":\"file:./x.woff2\"}]]");
    }

    /** Each source text starting with {@code file:./} resolved, child file first; other sources kept as written. */
    @Test
    void hb25ThemeFileSourcesResolved() {
        assertFamilies(
                "basic",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/assets/a.woff2\","
                        + "\"https://x/y.ttf\",\"data:a\"],\"font-family\":\"Qw Sans\",\"font-weight\":\"400\","
                        + "\"font-style\":\"normal\",\"font-display\":\"swap\",\"unicode-range\":\"U+0\","
                        + "\"font-variation-settings\":{\"wght\":1},\"not-a-property\":1}]]");
        assertFamilies(
                "src-shapes",
                "[[{\"src\":\"\",\"font-family\":\"A\"},{\"src\":[5],\"font-family\":\"A\"},"
                        + "{\"src\":null,\"font-family\":\"A\"},"
                        + "{\"src\":{\"k\":\"http://example.org/wp-content/themes/qwtj-parent/c.woff2\","
                        + "\"j\":\"d\"},\"font-family\":\"A\"},{\"font-family\":\"A\"},"
                        + "{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/e.woff2\","
                        + "\"x file:./f\",\"FILE:./g\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/h.woff2\","
                        + "\"http://example.org/wp-content/themes/qwtj-child-fonts\","
                        + "\"http://example.org/wp-content/themes/qwtj-child-fonts\"],\"font-family\":\"A\"}]]");
        assertFamilies(
                "src-null-in-list",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/a.woff2\",null,true,"
                        + "1.5],\"font-family\":\"F\"}]]");
        assertFamilies(
                "src-object",
                "[[{\"src\":{\"a\":\"http://example.org/wp-content/themes/qwtj-parent/x.woff2\"},"
                        + "\"font-family\":\"F\"}]]");
        assertFamilies(
                "src-scalars",
                "[[{\"src\":[true],\"font-family\":\"F\"},{\"src\":false,\"font-family\":\"F\"},"
                        + "{\"src\":0,\"font-family\":\"F\"},{\"src\":\"0\",\"font-family\":\"F\"},"
                        + "{\"src\":[\"http://example.org/wp-content/themes/qwtj-child-fonts\"],"
                        + "\"font-family\":\"F\"},{\"src\":[],\"font-family\":\"F\"}]]");
        assertFamilies(
                "uri-characters",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/a b'c.woff2\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/../x.woff2\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/?q=1\",\"file://./x\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/ //x\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/abs\"],\"font-family\":\"F\"}]]");
    }

    /**
     * The variations' families: the theme scope's in file order (the child's files, then the parent's that the child
     * does not replace), a family repeated by two files listed twice, the block style partial's left out.
     */
    @Test
    void hb24VariationFamiliesInFileOrder() throws Exception {
        Path child = TestThemes.DIR.resolve("qwtj-child-fonts");
        Path parent = TestThemes.DIR.resolve("qwtj-parent");
        List<StyleVariation> variations = StyleVariations.list(
                ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii()),
                GeneratedThemes.variationFiles(child),
                GeneratedThemes.variationFiles(parent),
                child.toAbsolutePath().toString(),
                parent.toAbsolutePath().toString());
        assertThat(variations).anyMatch(StyleVariation::blockScope);
        List<JsonNode> families = FontFamilies.fromVariations(variations, CHILD_FONTS_URIS);
        assertThat(text(families))
                .isEqualTo(normal("[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-serif"
                        + "-italic.woff2\"],\"font-family\":\"Qw Serif\",\"font-style\":\"italic\","
                        + "\"font-weight\":\"400\"},"
                        + "{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-serif.w"
                        + "off2\"],\"font-family\":\"Qw Serif\",\"font-weight\":\"400 900\"}],"
                        + "[{\"src\":[\"http://example.org/wp-content/themes/qwtj-child-fonts/assets/fonts/qw-s"
                        + "ans.woff2\"],\"font-family\":\"Qw Sans\"}],"
                        + "[{\"src\":[\"https://fonts.example/qw-hand.woff2\","
                        + "\"https://fonts.example/qw-hand.woff2?v=3\"],\"font-family\":\"QwHand\"}]]"));
        assertThat(FontFaces.element(families))
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:\"Qw Serif\";"
                        + "font-style:italic;font-weight:400;font-display:fallback;"
                        + "src:url('http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-serif-ital"
                        + "ic.woff2') format('woff2');}\n@font-face{font-family:\"Qw Serif\";font-style:normal;"
                        + "font-weight:400 900;font-display:fallback;"
                        + "src:url('http://example.org/wp-content/themes/qwtj-parent/assets/fonts/qw-serif.woff"
                        + "2') format('woff2');}\n@font-face{font-family:\"Qw Sans\";font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('http://example.org/wp-content/themes/qwtj-child-fonts/assets/fonts/qw-sans."
                        + "woff2') format('woff2');}\n@font-face{font-family:QwHand;font-style:normal;"
                        + "font-weight:400;font-display:fallback;"
                        + "src:url('https://fonts.example/qw-hand.woff2') format('woff2');}\n"
                        + "</style>\n");
    }

    /**
     * Variation families under text keys (possible only in variation data not built by construction) are merged as
     * PHP's {@code array_merge} merges: a later family under the same text key takes the earlier one's place, integer
     * keys are appended.
     */
    @Test
    void hb24TextKeysMergeAsArrayMerge() {
        JsonNode first = normalTree("{\"settings\":{\"typography\":{\"fontFamilies\":{\"theme\":{"
                + "\"qw\":{\"fontFamily\":\"QwA\",\"fontFace\":[{\"src\":\"https://f.example/a.woff2\"}]},"
                + "\"0\":{\"fontFamily\":\"QwZero\",\"fontFace\":[{\"src\":\"https://f.example/z.woff2\"}]}}}}}}");
        JsonNode second = normalTree("{\"settings\":{\"typography\":{\"fontFamilies\":{\"theme\":{"
                + "\"qw\":{\"fontFamily\":\"QwB\",\"fontFace\":[{\"src\":\"https://f.example/b.woff2\"}]},"
                + "\"x\":{\"fontFamily\":\"QwX\",\"fontFace\":[{\"src\":\"https://f.example/x.woff2\"}]},"
                + "\"5\":{\"fontFamily\":\"QwFive\",\"fontFace\":[{\"src\":\"https://f.example/5.woff2\"}]}}}}}}");
        List<StyleVariation> variations = List.of(
                new StyleVariation("a.json", "A", first, false), new StyleVariation("b.json", "B", second, false));
        assertThat(text(FontFamilies.fromVariations(variations, CHILD_FONTS_URIS)))
                .isEqualTo(normal("[[{\"src\":[\"https://f.example/b.woff2\"],\"font-family\":\"QwB\"}],"
                        + "[{\"src\":[\"https://f.example/z.woff2\"],\"font-family\":\"QwZero\"}],"
                        + "[{\"src\":[\"https://f.example/x.woff2\"],\"font-family\":\"QwX\"}],"
                        + "[{\"src\":[\"https://f.example/5.woff2\"],\"font-family\":\"QwFive\"}]]"));
    }

    private static JsonNode normalTree(String json) {
        try {
            return OracleJson.MAPPER.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Only theme file references reach the URL function, each once, with every {@code file:./} removed; a family name,
     * another property, a {@code data:} URL, a URL holding {@code file:./} later, a script URL or another letter case
     * never does. The printed text is WordPress's.
     */
    @Test
    void resolverSeesOnlyThemeFiles() {
        List<String> seen = new ArrayList<>();
        UnaryOperator<String> recording = rest -> {
            seen.add(rest);
            return CHILD_FONTS_URIS.apply(rest);
        };
        List<JsonNode> families =
                FontFamilies.fromSettings(CASES.path("settings").path("resolver"), recording);
        assertThat(seen).containsExactly("a.woff2", "c.ttf?x=</style>");
        assertFamilies(
                "resolver",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/a.woff2\","
                        + "\"https://x/file:./b.woff2\",\"data:file:./\",\"javascript:alert(1)\","
                        + "\"http://example.org/wp-content/themes/qwtj-parent/c.ttf?x=</style>\","
                        + "\"FILE:./d.woff\"],\"font-family\":\"file:./x\",\"font-style\":\"file:./e\","
                        + "\"font-variation-settings\":{\"file:./f\":\"file:./g\"}}]]");
        assertThat(FontFaces.element(families))
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:file:./x;"
                        + "font-style:file:./e;font-weight:400;font-display:fallback;src:url(data:file:./),"
                        + " url('https://x/file:./b.woff2') format('woff2'),"
                        + " url('FILE:./d.woff') format('woff');font-variation-settings:file:./f file:./g;}\n"
                        + "</style>\n");
    }

    /** A function answering {@code null} gives an empty source, as an empty URL. */
    @Test
    void missingUrlIsEmpty() {
        ObjectNode settings = PhpArrays.NODES.objectNode();
        settings.putObject("typography")
                .putObject("fontFamilies")
                .putArray("theme")
                .addObject()
                .put("fontFamily", "Qw")
                .putArray("fontFace")
                .addObject()
                .put("src", "file:./a.woff2");
        assertThat(text(FontFamilies.fromSettings(settings, rest -> null)))
                .isEqualTo(normal("[[{\"src\":[\"\"],\"font-family\":\"Qw\"}]]"));
    }

    /**
     * Shapes on which WordPress stops with a type error are read as absent: a face that is not a list or object is
     * skipped when written and when read, as is a family whose name is a list or object or whose faces are a scalar;
     * a source entry that is a list is kept as it is (and the face is then dropped when written).
     */
    @Test
    void typeErrorShapesReadAsAbsent() {
        assertFaces("d4-face-not-array", "");
        assertFaces("d4-face-number", "");
        for (String id : List.of(
                "d4-name-list",
                "d4-name-object",
                "d4-faces-text",
                "d4-faces-number",
                "d4-faces-true",
                "d4-typography-text")) {
            assertFamilies(id, "[]");
        }
        assertFamilies("d4-face-text", "[[]]");
        assertFamilies("d4-face-number", "[[]]");
        assertFamilies("d4-face-empty-text", "[[]]");
        assertFamilies(
                "d4-src-entry-list",
                "[[{\"src\":[\"http://example.org/wp-content/themes/qwtj-parent/a.woff2\",[\"x\"]],"
                        + "\"font-family\":\"F\"}]]");
        assertThat(FontFaces.write(FontFamilies.fromSettings(
                                CASES.path("settings").path("d4-src-entry-list"), CHILD_FONTS_URIS))
                        .warnings())
                .containsExactly(FontFaces.SRC_ENTRY_WARNING);
    }

    /** Families and faces handed in are not changed, and the answers are new each time. */
    @Test
    void inputsStayUnchanged() {
        JsonNode settings = CASES.path("settings").path("basic").deepCopy();
        List<JsonNode> first = FontFamilies.fromSettings(settings, CHILD_FONTS_URIS);
        assertThat(settings).isEqualTo(CASES.path("settings").path("basic"));
        ((ObjectNode) first.get(0).get(0)).put("font-family", "changed");
        assertThat(text(FontFamilies.fromSettings(settings, CHILD_FONTS_URIS))).doesNotContain("changed");
        List<JsonNode> fonts = fonts("declaration-order");
        String before = fonts.toString();
        FontFaces.write(fonts);
        assertThat(fonts.toString()).isEqualTo(before);
    }
}
