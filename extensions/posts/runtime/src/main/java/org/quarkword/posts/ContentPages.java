package org.quarkword.posts;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;

/**
 * The content pages of a post and the text WordPress shows for one of them.
 *
 * <p>WordPress splits a post's content when it sets the post up for display: around each {@code <!--nextpage-->}
 * marker one line break on each side is removed, the block delimiters {@code <!-- wp:nextpage -->} and {@code <!--
 * /wp:nextpage -->} are removed, a marker at the very start is dropped, and the content is split on the markers.
 * Content without a marker is one page, as stored.
 *
 * <p>{@link #shown} is {@code get_the_content()} for one of those pages, before the content filters.
 */
public final class ContentPages {

    /** The marker that separates content pages. */
    public static final String MARKER = "<!--nextpage-->";

    private static final String MORE = "<!--more";
    private static final String COMMENT_END = "-->";
    private static final String NO_TEASER = "<!--noteaser-->";
    private static final String MORE_BLOCK = "<!-- wp:more ";
    private static final String CORE_MORE_BLOCK = "<!-- wp:core/more ";
    private static final String DELIMITER_START = "<!-- ";
    private static final String MORE_NAME = "wp:more";
    private static final String SPACED_END = " -->";

    private ContentPages() {}

    /** The number of content pages of {@code content}. */
    public static int count(String content) {
        Objects.requireNonNull(content, "content");
        if (!content.contains(MARKER)) {
            return 1;
        }
        return markers(split(content)) + 1;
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

    /** The number of markers in {@code content}, as WordPress's 404 decision counts them (no other processing). */
    public static int markers(String content) {
        Objects.requireNonNull(content, "content");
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

    /**
     * {@code get_the_content()} for content page {@code page} of {@code content}, the content of post {@code id}.
     *
     * <ul>
     *   <li>The page is clamped to the post's pages: below 1 is page 1, beyond the last is the last.
     *   <li>The page's first more tag is {@code <!--more}, then any text without a line feed, then {@code -->}. When
     *       the page has the {@code core/more} block, its delimiters are removed first (each {@code <!-- wp:more} or
     *       {@code <!-- /wp:more} up to the first {@code " -->"} on its line). The page is cut at the tag.
     *   <li>With {@code more} (the full view), the tag becomes {@code <span id="more-{id}"></span>}. The text before
     *       it goes when the post's content holds {@code <!--noteaser-->} and the post has one page or this is page 1.
     *   <li>Without {@code more}, the text before the tag is kept and followed by {@code
     *       " <a href=\"{permalink}#more-{id}\" class=\"more-link\">{link text}</a>"}; the whole output is then
     *       tag-balanced ({@code force_balance_tags}). The link text is {@code moreLinkText} (the caller builds
     *       WordPress's default), or the tag's own text when that text as written is not PHP-empty (so {@code
     *       <!--more0-->} keeps the default) and {@code moreLinkText} is not empty: that
     *       text trimmed as PHP trims, its NUL bytes and backslash-zero runs removed ({@code wp_kses_no_null}), its
     *       tags stripped. A link text that is PHP-empty ({@code ""} or {@code "0"}) writes no link.
     *   <li>A page without a more tag is returned as it is; no tag is balanced.
     * </ul>
     *
     * {@code permalink} is written as given; the caller escapes nothing in it.
     */
    public static String shown(String content, long id, int page, boolean more, String permalink, String moreLinkText) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(permalink, "permalink");
        Objects.requireNonNull(moreLinkText, "moreLinkText");
        List<String> pages = pages(content);
        boolean multipage = content.contains(MARKER);
        int shown = Math.min(Math.max(page, 1), pages.size());
        String text = pages.get(shown - 1);
        int start = moreTag(text);
        if (start < 0) {
            return text;
        }
        int tagEnd = text.indexOf(COMMENT_END, start + MORE.length());
        String tag = text.substring(start, tagEnd + COMMENT_END.length());
        String custom = text.substring(start + MORE.length(), tagEnd);
        if (text.contains(MORE_BLOCK) || text.contains(CORE_MORE_BLOCK)) {
            text = withoutMoreDelimiters(text);
        }
        int cut = text.indexOf(tag);
        String teaser = cut < 0 ? text : text.substring(0, cut);
        if (more && content.contains(NO_TEASER) && (!multipage || shown == 1)) {
            teaser = "";
        }
        if (cut < 0) {
            return teaser;
        }
        if (more) {
            return teaser + "<span id=\"more-" + id + "\"></span>" + text.substring(cut + tag.length());
        }
        String linkText = moreLinkText;
        if (!phpEmpty(custom) && !phpEmpty(moreLinkText)) {
            linkText = Kses.stripTags(Kses.noNull(phpTrim(custom)));
        }
        String output = teaser;
        if (!phpEmpty(linkText)) {
            output += " <a href=\"" + permalink + "#more-" + id + "\" class=\"more-link\">" + linkText + "</a>";
        }
        return Formatting.forceBalanceTags(output);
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

    /**
     * The start of the first more tag, or -1: {@code <!--more}, then any text without a line feed, then {@code -->}
     * (case-sensitive). A {@code <!--more} with no closer on its line is not a tag and the search goes on.
     */
    private static int moreTag(String text) {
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
    private static String withoutMoreDelimiters(String page) {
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

    /** PHP's {@code trim} with its default characters: space, tab, line feed, carriage return, NUL and vertical tab. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    /** PHP's {@code empty} for a string: {@code ""} or {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }
}
