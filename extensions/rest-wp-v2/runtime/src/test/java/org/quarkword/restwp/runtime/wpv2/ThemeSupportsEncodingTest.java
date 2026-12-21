package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The active theme's {@code theme_supports} as WordPress shows them: each feature's first argument sanitised by the
 * feature's schema. The calls are a classic theme's {@code add_theme_support} calls; the expected values are
 * WordPress's answers to the same calls.
 */
class ThemeSupportsEncodingTest {

    @Test
    void oddScalarSettings() {
        ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
        call(
                supports,
                "custom-logo",
                "{\"width\":\"120\",\"height\":\"abc\",\"flex-width\":1,\"flex-height\":\"false\","
                        + "\"header-text\":\"site-title\",\"unlink-homepage-logo\":\"0\",\"extra\":1}");
        call(
                supports,
                "custom-header",
                "{\"width\":\"1200px\",\"height\":12.7,\"flex-height\":\"yes\",\"flex-width\":0,"
                        + "\"default-image\":\"https://e.x/a b.png\",\"default-text-color\":123,\"header-text\":\"\","
                        + "\"uploads\":\"1\",\"video\":1,\"random-default\":\"true\",\"wp-head-callback\":\"x\"}");
        call(
                supports,
                "custom-background",
                "{\"default-color\":123,\"default-preset\":\"bogus\",\"default-repeat\":\"no-repeat\","
                        + "\"default-attachment\":true,\"default-image\":\"javascript:alert(1)\",\"other\":\"x\"}");
        call(
                supports,
                "editor-color-palette",
                "[{\"name\":\"R\",\"slug\":\"r\",\"color\":\"#f00\",\"extra\":1},\"notanobject\",{\"name\":5}]");
        call(
                supports,
                "editor-font-sizes",
                "[{\"name\":\"S\",\"size\":\"1.5\",\"slug\":\"s\"},{\"name\":\"T\",\"size\":13.5,\"slug\":\"t\"},"
                        + "{\"name\":\"U\",\"size\":\"big\",\"slug\":\"u\"},{\"size\":16}]");
        call(
                supports,
                "editor-gradient-presets",
                "[{\"name\":\"G\",\"gradient\":\"linear-gradient(red,blue)\",\"slug\":\"g\",\"x\":1}]");
        call(
                supports,
                "editor-spacing-sizes",
                "[{\"name\":\"One\",\"size\":\"1rem\",\"slug\":\"10\"},{\"name\":\"Two\",\"size\":2,\"slug\":20}]");
        call(supports, "html5", "[\"caption\",\"bogus\",\"caption\"]");
        call(supports, "post-formats", "[\"aside\",\"bogus\",\"standard\",\"video\",\"aside\"]");
        call(supports, "post-thumbnails", "{\"1\":\"post\",\"3\":\"page\"}");
        call(supports, "align-wide", "\"x\"");
        assertThat(php(ThemeRecords.supports(supports.build()))).isEqualTo(php(json(SHAPES_ONE)));
    }

    @Test
    void bareAndOddlyTypedArguments() {
        ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
        call(supports, "custom-logo");
        call(supports, "custom-header");
        call(supports, "custom-background");
        call(supports, "editor-color-palette");
        call(supports, "editor-font-sizes", "false");
        call(supports, "editor-gradient-presets", "\"abc\"");
        call(supports, "editor-spacing-sizes", "{\"a\":{\"name\":\"x\"}}");
        call(supports, "post-thumbnails");
        call(supports, "post-formats", "{\"a\":\"aside\",\"b\":\"video\"}");
        call(supports, "html5", "{\"x\":\"caption\",\"y\":\"gallery\"}");
        assertThat(php(ThemeRecords.supports(supports.build()))).isEqualTo(php(json(SHAPES_TWO)));
    }

    @Test
    void firstArgumentListsAndNumbers() {
        ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
        call(
                supports,
                "editor-color-palette",
                "[{\"name\":\"A\",\"slug\":\"a\",\"color\":\"#000\"}]",
                "[{\"name\":\"B\",\"slug\":\"b\",\"color\":\"#fff\"}]");
        call(
                supports,
                "custom-logo",
                "{\"width\":-5,\"height\":\" 12\",\"header-text\":[\"site-title\",5,true],\"flex-width\":\"off\","
                        + "\"flex-height\":[]}");
        call(
                supports,
                "custom-header",
                "{\"width\":true,\"height\":\"1.9e2\",\"header-text\":\"no\",\"default-text-color\":\"fff\"}");
        call(supports, "custom-background", "{\"default-color\":false,\"default-size\":\"cover\"}");
        call(
                supports,
                "editor-font-sizes",
                "[{\"name\":\"Huge\",\"size\":\"2.0\",\"slug\":\"h\"},{\"name\":\"Neg\",\"size\":-1.25,\"slug\":\"n\"},"
                        + "{\"name\":\"Big\",\"size\":1e20,\"slug\":\"b\"}]");
        call(supports, "editor-gradient-presets", "[]");
        call(supports, "editor-spacing-sizes", "true");
        call(supports, "post-thumbnails", "[\"post\"]");
        call(supports, "post-thumbnails", "[\"page\",\"post\"]");
        assertThat(php(ThemeRecords.supports(supports.build()))).isEqualTo(php(json(SHAPES_THREE)));
    }

    @Test
    void aThemeDeclaringNothing() {
        assertThat(php(ThemeRecords.supports(ThemeSupportSet.builder().base().build())))
                .isEqualTo("{\"align-wide\":false,\"automatic-feed-links\":false,\"block-templates\":false,"
                        + "\"block-template-parts\":false,\"custom-background\":false,\"custom-header\":false,"
                        + "\"custom-logo\":false,\"customize-selective-refresh-widgets\":false,"
                        + "\"dark-editor-style\":false,\"disable-custom-colors\":false,"
                        + "\"disable-custom-font-sizes\":false,\"disable-custom-gradients\":false,"
                        + "\"disable-layout-styles\":false,\"editor-color-palette\":false,\"editor-font-sizes\":false,"
                        + "\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,\"editor-styles\":false,"
                        + "\"html5\":false,\"formats\":[\"standard\"],\"post-thumbnails\":false,"
                        + "\"responsive-embeds\":false,\"title-tag\":false,\"wp-block-styles\":false}");
    }

    @Test
    void valuesWordPressCannotEncodeShowTheDefault() {
        // a number past the largest float, and a list where a URL belongs (WordPress fails on both): the default
        ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
        call(supports, "editor-font-sizes", "[{\"name\":\"Inf\",\"size\":\"1e999\",\"slug\":\"i\"}]");
        call(supports, "custom-header", "{\"default-image\":[\"a\"]}");
        JsonNode shown = ThemeRecords.supports(supports.build());
        assertThat(shown.get("editor-font-sizes").toString()).isEqualTo("false");
        assertThat(shown.get("custom-header").toString()).isEqualTo("false");
    }

    private static void call(ThemeSupportSet.Builder supports, String feature, String... arguments) {
        List<JsonNode> args = new ArrayList<>();
        for (String argument : arguments) {
            args.add(json(argument));
        }
        supports.add(feature, args);
    }

    private static String php(JsonNode value) {
        return new String(RestJson.encode(value, false), StandardCharsets.UTF_8);
    }

    private static JsonNode json(String text) {
        try {
            return RestJson.READER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // WordPress's theme_supports for the calls of each test, verbatim

    private static final String SHAPES_ONE =
            "{\"align-wide\":true,\"automatic-feed-links\":false,\"block-templates\":false,"
                    + "\"block-template-parts\":false,\"custom-background\":{\"default-image\":\"\","
                    + "\"default-preset\":\"bogus\",\"default-position-x\":\"left\",\"default-position-y\":\"top\","
                    + "\"default-size\":\"auto\",\"default-repeat\":\"no-repeat\",\"default-attachment\":\"1\","
                    + "\"default-color\":\"123\"},\"custom-header\":{\"default-image\":\"https://e.x/a%20b.png\","
                    + "\"random-default\":false,\"width\":1200,\"height\":12,\"flex-height\":true,\"flex-width\":false,"
                    + "\"default-text-color\":\"123\",\"header-text\":false,\"uploads\":true,\"video\":true},"
                    + "\"custom-logo\":{\"width\":120,\"height\":0,\"flex-width\":true,\"flex-height\":false,"
                    + "\"header-text\":[\"site-title\"],\"unlink-homepage-logo\":false},"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,"
                    + "\"editor-color-palette\":[{\"name\":\"R\",\"slug\":\"r\",\"color\":\"#f00\"},[],{\"name\":\"5\"}],"
                    + "\"editor-font-sizes\":[{\"name\":\"S\",\"size\":1.5,\"slug\":\"s\"},{\"name\":\"T\",\"size\":13.5,"
                    + "\"slug\":\"t\"},{\"name\":\"U\",\"size\":0,\"slug\":\"u\"},{\"size\":16}],"
                    + "\"editor-gradient-presets\":[{\"name\":\"G\",\"gradient\":\"linear-gradient(red,blue)\","
                    + "\"slug\":\"g\"}],\"editor-spacing-sizes\":[{\"name\":\"One\",\"size\":\"1rem\",\"slug\":\"10\"},"
                    + "{\"name\":\"Two\",\"size\":\"2\",\"slug\":\"20\"}],\"editor-styles\":false,\"html5\":[\"caption\","
                    + "\"bogus\",\"caption\"],\"formats\":[\"standard\",\"aside\",\"video\",\"aside\"],"
                    + "\"post-thumbnails\":[\"post\",\"page\"],\"responsive-embeds\":false,\"title-tag\":false,"
                    + "\"wp-block-styles\":false}";

    private static final String SHAPES_TWO =
            "{\"align-wide\":false,\"automatic-feed-links\":false,\"block-templates\":false,"
                    + "\"block-template-parts\":false,\"custom-background\":{\"default-image\":\"\","
                    + "\"default-preset\":\"default\",\"default-position-x\":\"left\",\"default-position-y\":\"top\","
                    + "\"default-size\":\"auto\",\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\","
                    + "\"default-color\":\"\"},\"custom-header\":{\"default-image\":\"\",\"random-default\":false,"
                    + "\"width\":0,\"height\":0,\"flex-height\":true,\"flex-width\":true,\"default-text-color\":\"\","
                    + "\"header-text\":true,\"uploads\":true,\"video\":false},\"custom-logo\":{\"width\":0,\"height\":0,"
                    + "\"flex-width\":true,\"flex-height\":true,\"header-text\":[],\"unlink-homepage-logo\":false},"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,\"editor-color-palette\":true,"
                    + "\"editor-font-sizes\":false,\"editor-gradient-presets\":[[]],\"editor-spacing-sizes\":null,"
                    + "\"editor-styles\":false,\"html5\":null,\"formats\":[\"standard\",\"aside\",\"video\"],"
                    + "\"post-thumbnails\":true,\"responsive-embeds\":false,\"title-tag\":false,\"wp-block-styles\":false}";

    private static final String SHAPES_THREE =
            "{\"align-wide\":false,\"automatic-feed-links\":false,\"block-templates\":false,"
                    + "\"block-template-parts\":false,\"custom-background\":{\"default-image\":\"\","
                    + "\"default-preset\":\"default\",\"default-position-x\":\"left\",\"default-position-y\":\"top\","
                    + "\"default-size\":\"cover\",\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\","
                    + "\"default-color\":\"\"},\"custom-header\":{\"default-image\":\"\",\"random-default\":false,"
                    + "\"width\":1,\"height\":190,\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"fff\","
                    + "\"header-text\":true,\"uploads\":true,\"video\":false},\"custom-logo\":{\"width\":-5,\"height\":12,"
                    + "\"flex-width\":true,\"flex-height\":false,\"header-text\":[\"site-title\",\"5\",\"1\"],"
                    + "\"unlink-homepage-logo\":false},\"customize-selective-refresh-widgets\":false,"
                    + "\"dark-editor-style\":false,\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,"
                    + "\"editor-color-palette\":[{\"name\":\"A\",\"slug\":\"a\",\"color\":\"#000\"}],"
                    + "\"editor-font-sizes\":[{\"name\":\"Huge\",\"size\":2,\"slug\":\"h\"},{\"name\":\"Neg\",\"size\":-1.25,"
                    + "\"slug\":\"n\"},{\"name\":\"Big\",\"size\":1.0e+20,\"slug\":\"b\"}],\"editor-gradient-presets\":[],"
                    + "\"editor-spacing-sizes\":true,\"editor-styles\":false,\"html5\":false,\"formats\":[\"standard\"],"
                    + "\"post-thumbnails\":[\"post\",\"page\"],\"responsive-embeds\":false,\"title-tag\":false,"
                    + "\"wp-block-styles\":false}";
}
