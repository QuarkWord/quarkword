package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The gallery's gap, as WordPress's gallery writes it: the custom property {@code --wp--style--unstable-gallery-gap}
 * on {@code .wp-block-gallery.<unique class>}, stored in the request's {@code block-supports} store as CSS rules
 * ({@code wp_style_engine_get_stylesheet_from_css_rules}), once for the block and once per viewport breakpoint that
 * sets one.
 */
final class GalleryGap {

    /** The custom property the gallery's stylesheet reads. */
    static final String PROPERTY = "--wp--style--unstable-gallery-gap";

    /** The gap when none is set, or when the set one is refused. */
    static final String FALLBACK = "var( --wp--style--gallery-gap-default, var( --gallery-block--gutter-size,"
            + " var( --wp--style--block-gap, 0.5em ) ) )";

    private static final String PRESET = "var:preset|spacing|";

    private static final String STORE = "block-supports";

    private GalleryGap() {}

    /**
     * The gap a saved or global {@code blockGap} value gives: an object or a list takes its {@code left} key (none
     * gives the fallback); a value that is not text counts as empty; text holding a backslash, {@code (}, {@code &},
     * {@code =}, <code>}</code> or {@code /*} is refused; text holding {@code var:preset|spacing|} becomes the CSS
     * variable of the spacing preset after the last {@code |} (in kebab case); {@code "0"} becomes {@code 0px}; empty
     * text gives the fallback.
     */
    static String value(JsonNode gap) {
        JsonNode value = gap;
        if (value != null && value.isContainerNode()) {
            value = value.isObject() ? value.get("left") : null;
            if (value == null) {
                return FALLBACK;
            }
        }
        String text = value != null && value.isTextual() ? value.textValue() : "";
        if (refused(text)) {
            return FALLBACK;
        }
        if (text.contains(PRESET)) {
            String slug = text.substring(text.lastIndexOf('|') + 1);
            return "var(--wp--preset--spacing--" + StyleEngine.toKebabCase(slug) + ")";
        }
        if (text.equals("0")) {
            return "0px";
        }
        return text.isEmpty() ? FALLBACK : text;
    }

    private static boolean refused(String text) {
        for (int i = 0; i < text.length(); i++) {
            switch (text.charAt(i)) {
                case '\\', '(', '&', '=', '}' -> {
                    return true;
                }
                case '/' -> {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '*') {
                        return true;
                    }
                }
                default -> {}
            }
        }
        return false;
    }

    /**
     * Stores the gallery's gap rules for {@code uniqueClass}: the block's {@code style.spacing.blockGap} when the key
     * is there (a null value included), else the global one ({@code globalGallery}, the global styles of
     * {@code core/gallery}); then, in the order of {@code queries}, each breakpoint's {@code spacing.blockGap} of the
     * block when the key is there, else the global breakpoint's when the block sets no gap of its own, inside the
     * breakpoint's media query. A breakpoint whose value is null writes no rule.
     */
    static void store(
            String uniqueClass,
            JsonNode blockStyle,
            JsonNode globalGallery,
            Map<String, String> queries,
            StyleStores stores) {
        String selector = ".wp-block-gallery." + uniqueClass;
        boolean blockHasGap = hasGap(blockStyle);
        JsonNode base = blockHasGap ? gap(blockStyle) : gap(globalGallery);
        List<CssRuleEntry> rules = new ArrayList<>();
        rules.add(CssRuleEntry.of(selector, Map.of(PROPERTY, value(base))));
        for (Map.Entry<String, String> query : queries.entrySet()) {
            JsonNode blockBreakpoint = object(blockStyle, query.getKey());
            JsonNode breakpoint;
            if (hasGap(blockBreakpoint)) {
                breakpoint = gap(blockBreakpoint);
            } else if (!blockHasGap && hasGap(object(globalGallery, query.getKey()))) {
                breakpoint = gap(object(globalGallery, query.getKey()));
            } else {
                continue;
            }
            if (breakpoint.isNull()) {
                continue;
            }
            rules.add(CssRuleEntry.of(selector, Map.of(PROPERTY, value(breakpoint)), query.getValue()));
        }
        StyleEngine.stylesheetFromCssRules(rules, StylesheetOptions.defaults().withContext(stores, STORE));
    }

    /** Whether {@code style}'s {@code spacing} object has the key {@code blockGap}, whatever it holds. */
    private static boolean hasGap(JsonNode style) {
        JsonNode spacing = object(style, "spacing");
        return spacing != null && spacing.has("blockGap");
    }

    /** {@code style.spacing.blockGap}; null when it is missing. */
    private static JsonNode gap(JsonNode style) {
        JsonNode spacing = object(style, "spacing");
        return spacing == null ? null : spacing.get("blockGap");
    }

    /** The object at key {@code key} of {@code node}; null when either is not an object or the key is missing. */
    private static JsonNode object(JsonNode node, String key) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(key);
        return value != null && value.isObject() ? value : null;
    }
}
