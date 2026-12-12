package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * What the next and previous pagination links share, as WordPress's two render callbacks read their block and its
 * context: the label, the wrapper attributes, the {@code pages} cap, the custom link and the enhanced-pagination
 * directives.
 */
final class PaginationLinks {

    private static final Kses KSES = Kses.wordPress();

    private PaginationLinks() {}

    /**
     * The label and the link's attributes: the saved {@code label}, attribute-escaped, when it is a text PHP reads as
     * non-empty (not {@code ""} or {@code "0"}), else {@code fallback}. With a context {@code showLabel} PHP reads as
     * false (set and not truthy) the visible label is empty and the wrapper attributes end with
     * {@code aria-label="<label>"}, the label written once. The arrow then goes after ({@code next}) or before the
     * visible label.
     */
    record Label(String visible, String attributes) {}

    static Label label(BlockRenderContext context, BlockWrapper wrapper, String fallback, boolean next) {
        JsonNode saved = context.attributes().get("label");
        String text = saved != null && saved.isTextual() && PhpValues.truthy(saved)
                ? Kses.escAttr(saved.textValue())
                : fallback;
        JsonNode showLabel = context.blockContext().get("showLabel");
        boolean shown = showLabel == null || showLabel.isNull() || PhpValues.truthy(showLabel);
        String attributes = wrapper.attributes();
        String visible = shown ? text : "";
        if (visible.isEmpty()) {
            attributes = attributes + " aria-label=\"" + text + "\"";
        }
        String arrow = PaginationArrows.arrow(context.blockContext().get("paginationArrow"), next);
        return new Label(next ? visible + arrow : arrow + visible, attributes);
    }

    /** PHP's {@code (int)} of the context's {@code query.pages}; 0 when it is not set. */
    static long pages(ObjectNode blockContext) {
        JsonNode query = blockContext.get("query");
        if (query == null || !query.isObject()) {
            return 0;
        }
        JsonNode pages = query.get("pages");
        return pages == null || pages.isNull() ? 0 : PhpValues.toLong(pages);
    }

    /**
     * {@code <a href="…" attributes>label</a>} for page {@code page} of a custom query: {@code add_query_arg(key, page)}
     * on the request's address as received (slashed, as WordPress reads it; empty without a main query), through
     * {@code esc_url}. The page is written as PHP prints it.
     */
    static String customLink(RenderScope scope, String key, String page, Label label) {
        String uri = scope.mainQuery().map(MainQuery::requestUri).orElse("");
        String href = KSES.escUrl(PhpUrls.addQueryArg(key, page, uri));
        return "<a href=\"" + href + "\" " + label.attributes() + ">" + label.visible() + "</a>";
    }

    /**
     * {@code <a href="…" attributes>label</a>} for an inherited link to {@code pagenumLink} (escaped again, as
     * WordPress's {@code esc_url} does), with the label as {@code get_next_posts_link} and
     * {@code get_previous_posts_link} write it ({@link #postsLinkLabel}).
     */
    static String inheritLink(String pagenumLink, Label label) {
        return "<a href=\"" + KSES.escUrl(pagenumLink) + "\" " + label.attributes() + ">"
                + postsLinkLabel(label.visible()) + "</a>";
    }

    /** {@code page + 1} as PHP computes and prints it: past the largest integer, a float. */
    static String plusOne(long page) {
        return page == Long.MAX_VALUE ? PhpValues.floatString((double) page + 1) : Long.toString(page + 1);
    }

    /**
     * The label as the posts-link functions write it: every {@code &} followed by a character other than {@code #}
     * and not starting a run of 1 to 8 ASCII letters (either case) and a {@code ;} becomes {@code &#038;}, so
     * {@code &sup2;} is written {@code &#038;sup2;} while {@code &amp;} and {@code &#038;} stay. The label is always
     * attribute-escaped first, so every {@code &} in it starts a reference; on other text the result could differ from
     * WordPress's pattern, which consumes the character after an {@code &} (in {@code &&b} only the first is written
     * {@code &#038;}).
     */
    static String postsLinkLabel(String label) {
        int amp = label.indexOf('&');
        if (amp < 0) {
            return label;
        }
        StringBuilder out = new StringBuilder(label.length() + 16);
        int length = label.length();
        for (int i = 0; i < length; i++) {
            char c = label.charAt(i);
            if (c == '&' && i + 1 < length && label.charAt(i + 1) != '#' && !namedReferenceFollows(label, i + 1)) {
                out.append("&#038;");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Whether, after the {@code &} at {@code start - 1} and the character at {@code start}, the text goes on with 1 to
     * 8 ASCII letters and a {@code ;}. The pattern consumes that one character first, so the letters start after it.
     */
    private static boolean namedReferenceFollows(String text, int start) {
        int i = start + 1;
        int letters = 0;
        while (i < text.length() && letters < 8 && isAsciiLetter(text.charAt(i))) {
            i++;
            letters++;
            if (i < text.length() && text.charAt(i) == ';') {
                return true;
            }
        }
        return false;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /**
     * With a truthy context {@code enhancedPagination}: the first {@code <a>} of {@code html} with the class
     * {@code wp-block-query-pagination-<type>} gets {@code data-wp-key="query-pagination-<type>"} and the navigate,
     * prefetch and watch directives (the tag processor writes new attributes in name order, before the others).
     */
    static String enhanced(ObjectNode blockContext, String html, String type) {
        if (html.isEmpty() || !PhpValues.truthy(blockContext.get("enhancedPagination"))) {
            return html;
        }
        String className = "wp-block-query-pagination-" + type;
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        if (!processor.nextTag(TagQuery.tag("a").withClassName(className))) {
            return html;
        }
        processor.setAttribute("data-wp-key", "query-pagination-" + type);
        processor.setAttribute("data-wp-on--click", "core/query::actions.navigate");
        processor.setAttribute("data-wp-on--mouseenter", "core/query::actions.prefetch");
        processor.setAttribute("data-wp-watch", "core/query::callbacks.prefetch");
        return processor.getUpdatedHtml();
    }
}
