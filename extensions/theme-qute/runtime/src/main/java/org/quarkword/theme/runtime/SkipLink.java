package org.quarkword.theme.runtime;

import java.util.Optional;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's skip link, built on the server as its block template pass builds it: in the first {@code div} with the
 * class {@code wp-site-blocks}, the next {@code main} element (its name in any case) is the target. A {@code main}
 * without an {@code id}, with an empty one or with a bare {@code id} attribute gets {@value #TARGET}, written as the tag
 * processor writes an attribute (in place of a bare one, else right after the tag name); any other {@code id} is kept,
 * whatever it holds. The link, {@code <a class="skip-link screen-reader-text" id="wp-skip-link" href="#id">Skip to
 * content</a>} with the fragment escaped as {@code esc_url} escapes a URL, goes immediately before that {@code div}.
 * Without such a {@code div} or {@code main} the markup is returned unchanged.
 */
public final class SkipLink {

    /** The id a target without one gets. */
    static final String TARGET = "wp--skip-link--target";

    private static final TagQuery WRAPPER = TagQuery.tag("div").withClassName("wp-site-blocks");
    private static final String BOOKMARK = "wrapper";
    private static final Kses KSES = Kses.wordPress();

    private SkipLink() {}

    /** {@code html} with the skip link added, or as given when it has no target. */
    public static String insert(String html) {
        if (html == null || html.isEmpty()) {
            return html == null ? "" : html;
        }
        HtmlTagProcessor tags = new HtmlTagProcessor(html);
        if (!tags.nextTag(WRAPPER) || !tags.setBookmark(BOOKMARK)) {
            return html;
        }
        if (!tags.nextTag("main")) {
            return html;
        }
        String id = tags.getAttribute("id");
        if (id == null || id.isEmpty()) {
            id = TARGET;
            tags.setAttribute("id", id);
        }
        String updated = tags.getUpdatedHtml();
        Optional<HtmlSpan> wrapper = tags.bookmarkSpan(BOOKMARK);
        if (wrapper.isEmpty()) {
            return html;
        }
        int at = wrapper.get().start();
        return new StringBuilder(updated.length() + 120)
                .append(updated, 0, at)
                .append("<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\" href=\"")
                .append(KSES.escUrl("#" + id))
                .append("\">Skip to content</a>")
                .append(updated, at, updated.length())
                .toString();
    }
}
