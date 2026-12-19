package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.RichTextReplacement;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code WP_Block::replace_html}: the bound values written into a block's saved markup, before its
 * renderer runs. For each computed attribute in order, the type's attribute definition picks the method:
 *
 * <ul>
 *   <li>{@code source} {@code rich-text} or {@code html}: the value's PHP text, filtered as {@code wp_kses_post}
 *       filters it, replaces the content of the element {@link RichTextReplacement} finds for the {@code selector}
 *       split on commas (the names as written), up to the first inner block inside it;
 *   <li>{@code source} {@code attribute}: the first tag named by {@code selector} (a bare tag name) gets its
 *       {@code attribute} set as the tag processor sets it: a text as text, {@code true} as a bare attribute,
 *       {@code false} removing it, numbers in PHP's text; a URL that escapes to nothing is refused and the saved one
 *       stays;
 *   <li>any other {@code source}, or none, leaves the markup alone.
 * </ul>
 *
 * Once a replacement changes the markup, the inner blocks' offsets no longer match it and are dropped for the
 * attributes that follow. Internal to the module.
 */
final class BoundHtml {

    private static final Kses KSES = Kses.wordPress();

    private static final int[] NO_OFFSETS = {};

    private BoundHtml() {}

    /**
     * The markup {@code content} with {@code computed}'s values written in.
     *
     * @param content the block's markup, its inner blocks rendered in place
     * @param computed what the block's bindings computed
     * @param typeAttributes the block type's attribute definitions
     * @param innerBlockStarts where each inner block's markup starts in {@code content}, ascending
     */
    static String apply(
            String content, BlockBindings.Computed computed, ObjectNode typeAttributes, int[] innerBlockStarts) {
        String html = content;
        int[] starts = innerBlockStarts;
        for (Map.Entry<String, BindingValue> bound : computed.values().entrySet()) {
            JsonNode definition = typeAttributes.get(bound.getKey());
            if (definition == null || !definition.isObject()) {
                continue;
            }
            String source = definition.path("source").textValue();
            String selector = definition.path("selector").textValue();
            String replaced = html;
            if (("rich-text".equals(source) || "html".equals(source)) && selector != null) {
                String value = KSES.post(bound.getValue().phpString());
                replaced = RichTextReplacement.replace(html, split(selector), value, starts);
            } else if ("attribute".equals(source) && selector != null) {
                String attribute = definition.path("attribute").textValue();
                if (attribute != null) {
                    replaced = setAttribute(html, selector, attribute, bound.getValue());
                }
            }
            if (!replaced.equals(html)) {
                html = replaced;
                starts = NO_OFFSETS;
            }
        }
        return html;
    }

    /** PHP's {@code explode(',', $selector)}: every piece as written, empty ones included. */
    static List<String> split(String selector) {
        List<String> names = new ArrayList<>();
        int from = 0;
        int comma;
        while ((comma = selector.indexOf(',', from)) >= 0) {
            names.add(selector.substring(from, comma));
            from = comma + 1;
        }
        names.add(selector.substring(from));
        return names;
    }

    /** {@code html} with the first {@code tag}'s {@code attribute} set to {@code value}, or {@code html} itself. */
    private static String setAttribute(String html, String tag, String attribute, BindingValue value) {
        HtmlTagProcessor tags = new HtmlTagProcessor(html, KSES);
        if (!tags.nextTag(tag)) {
            return html;
        }
        boolean set = switch (value) {
            case BindingValue.Text text -> tags.setAttribute(attribute, text.value());
            case BindingValue.Int number -> tags.setAttribute(attribute, number.value());
            case BindingValue.Decimal number -> tags.setAttribute(attribute, number.value());
            case BindingValue.Bool bool -> tags.setAttribute(attribute, bool.value());
            // never computed: no value and an unusable one keep the saved attribute before this runs
            case BindingValue.None none -> false;
            case BindingValue.Unusable unusable -> false;
        };
        return set ? tags.getUpdatedHtml() : html;
    }
}
