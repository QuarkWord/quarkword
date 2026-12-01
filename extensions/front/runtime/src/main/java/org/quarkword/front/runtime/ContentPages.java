package org.quarkword.front.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The content pages of a post, as WordPress splits its content when it sets the post up for display: around each
 * {@code <!--nextpage-->} marker one line break on each side is removed, the block delimiters {@code <!-- wp:nextpage
 * -->} and {@code <!-- /wp:nextpage -->} are removed, a marker at the very start is dropped, and the content is split
 * on the markers. Content without a marker is one page.
 */
public final class ContentPages {

    /** The marker that separates content pages. */
    public static final String MARKER = "<!--nextpage-->";

    private ContentPages() {}

    /** The number of content pages of {@code content}. */
    public static int count(String content) {
        Objects.requireNonNull(content, "content");
        if (!content.contains(MARKER)) {
            return 1;
        }
        String text = split(content);
        int pages = 1;
        int from = 0;
        while (true) {
            int at = text.indexOf(MARKER, from);
            if (at < 0) {
                return pages;
            }
            pages++;
            from = at + MARKER.length();
        }
    }

    /**
     * The content pages of {@code content}, in order: the text between the markers once they are processed as
     * {@link ContentPages} says (a page may be empty); content without a marker is one page, as stored.
     */
    public static List<String> pages(String content) {
        Objects.requireNonNull(content, "content");
        if (!content.contains(MARKER)) {
            return List.of(content);
        }
        String text = split(content);
        List<String> pages = new ArrayList<>();
        int from = 0;
        while (true) {
            int at = text.indexOf(MARKER, from);
            if (at < 0) {
                pages.add(text.substring(from));
                return pages;
            }
            pages.add(text.substring(from, at));
            from = at + MARKER.length();
        }
    }

    /** The content with its markers processed and a leading marker dropped, ready to be split on the markers. */
    private static String split(String content) {
        String text = content.replace("\n" + MARKER + "\n", MARKER)
                .replace("\n" + MARKER, MARKER)
                .replace(MARKER + "\n", MARKER)
                .replace("<!-- wp:nextpage -->", "")
                .replace("<!-- /wp:nextpage -->", "");
        if (text.startsWith(MARKER)) {
            text = text.substring(MARKER.length());
        }
        return text;
    }

    /** The number of markers in {@code content}, as WordPress's 404 decision counts them (no other processing). */
    static int markers(String content) {
        int count = 0;
        int from = 0;
        while (true) {
            int at = content.indexOf(MARKER, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + MARKER.length();
        }
    }
}
