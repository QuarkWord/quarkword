package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Own block types and documents of the stylesheet unit tests, and a shortcut to write a document's stylesheet. Every
 * expected text of those tests is WordPress's answer for the same input.
 */
final class SheetFixtures {

    private SheetFixtures() {}

    /**
     * Own block types: layout support with and without a default gap, a separator, a button width, features, block
     * style variations, a block on {@code body}, and a block with pseudo classes (named as the block WordPress gives
     * them to, no other data).
     */
    static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(
                    List.of(
                            type(
                                    "qwtj/cols",
                                    null,
                                    "{\"layout\":true,\"spacing\":{\"blockGap\":"
                                            + "{\"__experimentalDefault\":\"2em\"}}}"),
                            type("qwtj/g", null, "{\"layout\":true}"),
                            type("qwtj/sep", "{\"root\":\".wp-block-separator\"}", null),
                            type(
                                    "qwtj/btn",
                                    "{\"root\":\".wp-block-qwtj-btn\",\"dimensions\":{\"width\":\".wp-block-button\"}}",
                                    null),
                            type(
                                    "qwtj/feat",
                                    "{\"root\":\".s\",\"color\":\".s .c\",\"typography\":{\"root\":\".s .t\","
                                            + "\"fontSize\":\".s .fs\"},\"css\":\".s-css\"}",
                                    null),
                            type(
                                    "qwtj/search",
                                    "{\"root\":\".wp-block-qwtj-search\"}",
                                    "{\"typography\":{\"__experimentalSelector\":\".inner\"}}"),
                            type("qwtj/duo", null, "{\"color\":{\"__experimentalDuotone\":\"img\"}}"),
                            type(
                                    "qwtj/btnlay",
                                    "{\"root\":\".bl\",\"dimensions\":{\"width\":\".wp-block-button\"},"
                                            + "\"color\":\".bl .c\"}",
                                    "{\"layout\":true}"),
                            type("qwtj/pfx", "{\"root\":\".p\",\"color\":\".is-style-v .c\"}", null),
                            type("qwtj/body", "{\"root\":\"body\"}", null),
                            type("core/navigation-link", null, null),
                            type("core/button", null, null)),
                    PhpSanitizeTitle.ascii())
            .withRegisteredStyles(Map.of(
                    "qwtj/g",
                    List.of("outline"),
                    "qwtj/btnlay",
                    List.of("v"),
                    "qwtj/pfx",
                    List.of("v"),
                    "core/navigation-link",
                    List.of("outline")))
            .withLimits(UserDataLimits.none());

    private static BlockTypeData type(String name, String selectors, String supports) {
        return new BlockTypeData(name, json(selectors), json(supports), List.of());
    }

    static JsonNode json(String text) {
        return text == null ? null : PhpArrays.decode(text).value().orElseThrow();
    }

    /** The document of a theme.json text, theme origin. */
    static ThemeJson document(String text) {
        return ENVIRONMENT.create(json(text), Origin.THEME);
    }

    /** An own test theme's theme.json, theme origin. */
    static ThemeJson theme(String name) throws IOException {
        return document(Files.readString(TestThemes.DIR.resolve(name).resolve("theme.json")));
    }

    /** The {@code styles} type of the document with the options. */
    static String styles(ThemeJson document, StylesheetOptions options) {
        return document.stylesheet(EnumSet.of(StylesheetType.STYLES), EnumSet.allOf(Origin.class), options);
    }

    /** The {@code styles} type without the root layout rules. */
    static String blockStyles(ThemeJson document) {
        return styles(document, StylesheetOptions.defaults().withSkipRootLayoutStyles(true));
    }

    static String sheet(ThemeJson document, Set<StylesheetType> types) {
        return document.stylesheet(types, EnumSet.allOf(Origin.class), StylesheetOptions.defaults());
    }

    static String text(JsonNode node) {
        try {
            return OracleJson.MAPPER.writeValueAsString(node);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
