package org.quarkword.blocksrender.runtime;

import java.util.Objects;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * The content a generated excerpt is built from, as WordPress's {@code get_the_content('')} gives it outside the
 * post's own singular view and outside feeds (a REST field, an archive, the excerpt of another post): the first page
 * of a {@code <!--nextpage-->} post, cut at its first {@code <!--more-->} tag with the cut text's tags balanced; when
 * the page names the {@code core/more} block, that block's delimiters are removed first. Without a more tag the page
 * is returned as stored, unbalanced, and so is a page whose more tag went with a removed delimiter.
 */
public final class PostTeaser {

    private static final String NEXTPAGE = "<!--nextpage-->";
    private static final String MORE = "<!--more";
    private static final String COMMENT_END = "-->";
    private static final String MORE_BLOCK = "<!-- wp:more ";
    private static final String CORE_MORE_BLOCK = "<!-- wp:core/more ";
    private static final String DELIMITER_START = "<!-- ";
    private static final String MORE_NAME = "wp:more";
    private static final String SPACED_END = " -->";

    private PostTeaser() {}

    /** The teaser of {@code content}: page one up to the more tag. */
    public static String of(String content) {
        Objects.requireNonNull(content, "content");
        String page = firstPage(content);
        int more = moreTag(page);
        if (more < 0) {
            return page;
        }
        String tag = page.substring(more, page.indexOf(COMMENT_END, more + MORE.length()) + COMMENT_END.length());
        if (page.contains(MORE_BLOCK) || page.contains(CORE_MORE_BLOCK)) {
            page = withoutMoreDelimiters(page);
        }
        int cut = page.indexOf(tag);
        return cut < 0 ? page : Formatting.forceBalanceTags(page.substring(0, cut));
    }

    /**
     * The page without the {@code core/more} block's delimiters, as WordPress removes them before it cuts at the more
     * tag: each {@code <!-- wp:more} or {@code <!-- /wp:more} up to the first {@code " -->"} after it on the same line
     * (so a void {@code <!-- wp:more /-->} and a delimiter without the space before {@code -->} stay).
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

    /**
     * Page one as WordPress splits the pages: when the content holds a page break, a line feed right before or after a
     * break is dropped (one each), the {@code core/nextpage} block delimiters go, a break at the very start is dropped
     * once, and the text up to the first break remains. Content without a break is one page.
     */
    static String firstPage(String content) {
        if (!content.contains(NEXTPAGE)) {
            return content;
        }
        String text = content.replace("\n" + NEXTPAGE + "\n", NEXTPAGE)
                .replace("\n" + NEXTPAGE, NEXTPAGE)
                .replace(NEXTPAGE + "\n", NEXTPAGE)
                .replace("<!-- wp:nextpage -->", "")
                .replace("<!-- /wp:nextpage -->", "");
        if (text.startsWith(NEXTPAGE)) {
            text = text.substring(NEXTPAGE.length());
        }
        int cut = text.indexOf(NEXTPAGE);
        return cut < 0 ? text : text.substring(0, cut);
    }

    /**
     * The start of the first more tag, or -1: {@code <!--more}, then any text without a line feed, then {@code -->}
     * (WordPress's {@code <!--more(.*?)?-->}, case-sensitive). A {@code <!--more} with no closer on its line is not a
     * tag and the search goes on.
     */
    static int moreTag(String text) {
        int from = 0;
        while (true) {
            int start = text.indexOf(MORE, from);
            if (start < 0) {
                return -1;
            }
            int after = start + MORE.length();
            int end = text.indexOf(COMMENT_END, after);
            if (end >= 0) {
                int lineFeed = text.indexOf('\n', after);
                if (lineFeed < 0 || lineFeed > end) {
                    return start;
                }
            }
            from = start + 1;
        }
    }
}
