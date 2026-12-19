package org.quarkword.lib.wphtml;

import java.util.List;
import java.util.Objects;

/**
 * WordPress's rich-text replacement of a bound block attribute ({@code WP_Block}'s block bindings): the content of
 * one element of the block's HTML is replaced by the bound value. The element is found and its end is read with the
 * tree-building rules of WordPress's HTML processor, so implied closers and the markup WordPress stops on give
 * WordPress's output.
 *
 * <p>Stateless and thread-safe.
 */
public final class RichTextReplacement {

    private RichTextReplacement() {}

    /**
     * Replaces the content of the bound element of {@code html} with {@code value}, as given (the caller filters it).
     *
     * <p>The element: for each name of {@code tagNames} in order, the first opening tag of that name (ASCII
     * case-insensitive) in the HTML, wherever it is nested; the first name that finds one wins. A start tag the HTML
     * standard ignores in a body ({@code html}, {@code body}, {@code head}) is no element. So a heading bound
     * with {@code h1} to {@code h6} and saved as {@code <h3>a</h3><h1>b</h1>} replaces the {@code h1}.
     *
     * <p>A {@code </p>} with no open {@code p} creates a {@code p} element with no opening tag. As the element of
     * {@code p}, it is replaced from the start of the HTML: the result is {@code value}, then the HTML from that
     * {@code </p>} (or from the first of {@code innerBlockStarts} before it). When it is the HTML's first element and
     * the first name finds nothing, the later names are not tried and the HTML comes back unchanged. The
     * {@code tbody}, {@code tr} or {@code colgroup} that a table part implies has no opening tag either, and is
     * replaced from the start of the HTML in the same way.
     *
     * <p>What is replaced:
     *
     * <ul>
     *   <li>when an end tag of the element's own name closes it, everything between its opening tag and that end tag,
     *       or up to the first of {@code innerBlockStarts} that lies inside, so that the markup of inner blocks is
     *       kept;
     *   <li>when the element is closed implicitly (by a start tag such as {@code <div>} after a {@code <p>}, by an
     *       ancestor's or another element's end tag, or by the end of the HTML), nothing is replaced: the result is the HTML up
     *       to the end of the opening tag, then {@code value}, then the HTML again from the start of the opening tag.
     *       {@code innerBlockStarts} play no part then.
     * </ul>
     *
     * <p>The HTML comes back unchanged when it has no tag, when no name finds an element, when the element found is
     * void, raw text or a self-closing SVG or MathML element ({@code br}, {@code img}, {@code textarea},
     * {@code <g/>}: it has no content to replace), and when the walk meets
     * markup WordPress's HTML processor stops on before the element is closed, while any of the names is searched
     * ({@code plaintext}, a formatting element that would have to be reopened, a stray end tag of a formatting
     * element, misnested formatting around a special element, a {@code </form>} whose form is not the current
     * node, anything a table would move out of itself, an {@code <a>} that takes the element itself out of the middle
     * of the stack, and one that takes an earlier {@code a} out from below it when the element one level above it
     * then closes under another name). Tables, {@code select}, {@code template}
     * and SVG and MathML content are read as WordPress's processor reads them.
     *
     * @param html the block's HTML
     * @param tagNames the element names to try, in order
     * @param value the replacement, inserted as it is
     * @param innerBlockStarts where each inner block's markup starts in {@code html}, ascending char offsets
     * @return the HTML with the element's content replaced, or {@code html} itself
     */
    public static String replace(String html, List<String> tagNames, String value, int[] innerBlockStarts) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(tagNames, "tagNames");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(innerBlockStarts, "innerBlockStarts");
        boolean first = true;
        for (String tagName : tagNames) {
            FragmentWalk.Result found = FragmentWalk.find(html, Objects.requireNonNull(tagName, "tagName"));
            switch (found.outcome()) {
                case NOT_FOUND -> {
                    if (first && found.firstTagIsStrayP()) {
                        // WordPress cannot return to a first element with no opening tag to try the next name
                        return html;
                    }
                    first = false;
                    continue;
                }
                case STOPPED -> {
                    return html;
                }
                case IMPLIED -> {
                    return html.substring(0, found.openerEnd()) + value + html.substring(found.openerStart());
                }
                case CLOSED -> {
                    int end = found.closerStart();
                    for (int start : innerBlockStarts) {
                        if (start >= found.openerEnd()) {
                            end = Math.min(end, start);
                            break;
                        }
                    }
                    return html.substring(0, found.openerEnd()) + value + html.substring(end);
                }
            }
        }
        return html;
    }
}
