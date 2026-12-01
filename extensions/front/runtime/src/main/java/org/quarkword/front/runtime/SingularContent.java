package org.quarkword.front.runtime;

import java.util.List;
import java.util.Objects;

/**
 * The content WordPress's {@code the_content()} starts from on a post's own singular view, where the more tag is
 * shown in full: the requested content page of a {@code <!--nextpage-->} post (page 1 when none is asked for, the last
 * page when the request asks for one beyond it); on that page the first more tag ({@code <!--more}, any text on the
 * same line, {@code -->}) becomes {@code <span id="more-{id}"></span>}, the {@code core/more} block's delimiters
 * removed first when the page has that block (its more text is dropped). With {@code <!--noteaser-->} anywhere in the
 * post, the text before the more tag goes, on a post of one page or on page 1. Nothing else changes: no tag is
 * balanced.
 */
final class SingularContent {

    private static final String MORE = "<!--more";
    private static final String COMMENT_END = "-->";
    private static final String NO_TEASER = "<!--noteaser-->";
    private static final String MORE_BLOCK = "<!-- wp:more ";
    private static final String CORE_MORE_BLOCK = "<!-- wp:core/more ";
    private static final String DELIMITER_START = "<!-- ";
    private static final String MORE_NAME = "wp:more";
    private static final String SPACED_END = " -->";

    private SingularContent() {}

    /** The shown text of {@code content} for content page {@code page} of the post {@code id}. */
    static String of(String content, long id, int page) {
        Objects.requireNonNull(content, "content");
        List<String> pages = ContentPages.pages(content);
        boolean multipage = content.contains(ContentPages.MARKER);
        int shown = Math.min(Math.max(page, 1), pages.size());
        String text = pages.get(shown - 1);
        int more = moreTag(text);
        if (more < 0) {
            return text;
        }
        String tag = text.substring(more, text.indexOf(COMMENT_END, more + MORE.length()) + COMMENT_END.length());
        if (text.contains(MORE_BLOCK) || text.contains(CORE_MORE_BLOCK)) {
            text = withoutMoreDelimiters(text);
        }
        int cut = text.indexOf(tag);
        boolean noTeaser = content.contains(NO_TEASER) && (!multipage || shown == 1);
        String teaser = cut < 0 ? text : text.substring(0, cut);
        if (noTeaser) {
            teaser = "";
        }
        if (cut < 0) {
            return teaser;
        }
        return teaser + "<span id=\"more-" + id + "\"></span>" + text.substring(cut + tag.length());
    }

    /**
     * The start of the first more tag, or -1: {@code <!--more}, then any text without a line feed, then {@code -->}
     * (case-sensitive). A {@code <!--more} with no closer on its line is not a tag and the search goes on.
     */
    static int moreTag(String text) {
        int from = 0;
        int end = -2;
        while (true) {
            int start = text.indexOf(MORE, from);
            if (start < 0) {
                return -1;
            }
            int after = start + MORE.length();
            if (end != -1 && end < after) {
                end = text.indexOf(COMMENT_END, after);
            }
            if (end < 0) {
                return -1;
            }
            int lineFeed = text.indexOf('\n', after);
            if (lineFeed < 0 || lineFeed > end) {
                return start;
            }
            from = lineFeed;
        }
    }

    /**
     * The page without the {@code core/more} block's delimiters: each {@code <!-- wp:more} or {@code <!-- /wp:more} up
     * to the first {@code " -->"} after it on the same line (so a void {@code <!-- wp:more /-->} and a delimiter without
     * the space before {@code -->} stay).
     */
    static String withoutMoreDelimiters(String page) {
        StringBuilder out = null;
        int copied = 0;
        int from = 0;
        // the next " -->" and line feed at or after the last search point, so that each is searched for once
        int close = -2;
        int lineFeed = -2;
        while (true) {
            int start = page.indexOf(DELIMITER_START, from);
            if (start < 0) {
                break;
            }
            int name = start + DELIMITER_START.length();
            if (name < page.length() && page.charAt(name) == '/') {
                name++;
            }
            int end = -1;
            if (page.startsWith(MORE_NAME, name)) {
                int after = name + MORE_NAME.length();
                if (close != -1 && close < after) {
                    close = page.indexOf(SPACED_END, after);
                }
                if (lineFeed != -1 && lineFeed < after) {
                    lineFeed = page.indexOf('\n', after);
                }
                if (close >= 0 && (lineFeed < 0 || lineFeed > close)) {
                    end = close + SPACED_END.length();
                }
            }
            if (end < 0) {
                from = start + 1;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(page.length());
            }
            out.append(page, copied, start);
            copied = end;
            from = end;
        }
        if (out == null) {
            return page;
        }
        return out.append(page, copied, page.length()).toString();
    }
}
