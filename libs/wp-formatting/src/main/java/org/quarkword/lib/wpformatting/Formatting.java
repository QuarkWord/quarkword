package org.quarkword.lib.wpformatting;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** WordPress's stateless text formatting functions, with WordPress's output. */
public final class Formatting {

    private Formatting() {}

    /**
     * {@code wp_html_split}: the text as alternating text and markup chunks (text at even indexes, markup at odd
     * ones), starting and ending with a possibly empty text chunk. Joined, the chunks give back the input.
     */
    public static List<String> htmlSplit(String input) {
        Objects.requireNonNull(input, "input");
        return List.copyOf(HtmlSplitter.split(input));
    }

    /**
     * {@code wp_replace_in_html_tags}: replaces text inside markup only (tags, comments and CDATA), never in the
     * text between them. With one pair every occurrence of its key is replaced; with several, all are applied at
     * once and the longest key wins at each position. Empty keys are ignored. Returns {@code haystack} itself when
     * nothing changed. The table is built once per call, so the cost is O(length of {@code haystack} times longest key)
     * plus the total length of the keys.
     */
    public static String replaceInHtmlTags(String haystack, Map<String, String> pairs) {
        Objects.requireNonNull(haystack, "haystack");
        Objects.requireNonNull(pairs, "pairs");
        Map<String, String> table = new LinkedHashMap<>();
        for (Map.Entry<String, String> pair : pairs.entrySet()) {
            String key = Objects.requireNonNull(pair.getKey(), "pairs key");
            String value = Objects.requireNonNull(pair.getValue(), "pairs value");
            if (!key.isEmpty()) {
                table.put(key, value);
            }
        }
        if (table.isEmpty()) {
            return haystack;
        }
        Strtr strtr = Strtr.compile(table);
        StringBuilder out = new StringBuilder();
        boolean[] changed = {false};
        HtmlSplitter.forEachChunk(haystack, (start, end, markup) -> {
            if (!markup) {
                out.append(haystack, start, end);
                return;
            }
            String chunk = haystack.substring(start, end);
            String replaced = strtr.replace(chunk);
            if (!replaced.equals(chunk)) {
                changed[0] = true;
            }
            out.append(replaced);
        });
        return changed[0] ? out.toString() : haystack;
    }

    /**
     * {@code wpautop} with line breaks on: blank lines become paragraphs and single newlines {@code <br />}, with
     * WordPress's handling of block tags, {@code <pre>} blocks, script, style, svg and math, and markup. Text that
     * holds only spaces, tabs, line feeds, carriage returns, NULs and vertical tabs gives {@code ""}; any other
     * result ends with a line feed. The default output limit of {@link AutopOptions} applies.
     *
     * @throws FormattingLimitException when the text it would build is longer than the default output limit
     */
    public static String autop(String text) {
        return autop(text, true);
    }

    /**
     * {@code wpautop}: as {@link #autop(String)}; with {@code br} false single newlines stay as they are. Line
     * breaks right after a block tag or right before a paragraph, list or table tag are removed either way. The
     * default output limit of {@link AutopOptions} applies.
     *
     * @throws FormattingLimitException when the text it would build is longer than the default output limit
     */
    public static String autop(String text, boolean br) {
        Objects.requireNonNull(text, "text");
        return Autop.autop(text, br, AutopOptions.defaults().outputLimit(text.length()));
    }

    /**
     * {@code wpautop} with the given options. Throws {@link FormattingLimitException} when the text it would build
     * is longer than the options' output limit; with {@code <pre>} blocks this is known, and thrown, before the
     * blocks are put back.
     *
     * @throws FormattingLimitException when the text it would build is longer than the options' output limit
     */
    public static String autop(String text, AutopOptions options) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(options, "options");
        return Autop.autop(text, options.lineBreaks(), options.outputLimit(text.length()));
    }

    /**
     * {@code convert_chars}: each {@code &} becomes {@code &#038;} unless it ends the text, is followed by
     * {@code #}, or looks like a named reference. That test takes the char after {@code &} as it is and then wants
     * 1 to 8 ASCII letters or digits 1 to 4 and a {@code ;}, so {@code &abcdefghi;} is kept and {@code &a;} is
     * not. An {@code &} before a non-ASCII char is always escaped. The char after an {@code &} is never itself
     * checked, so {@code &&amp;} is kept. Text without {@code &} is returned as it is.
     */
    public static String convertChars(String content) {
        Objects.requireNonNull(content, "content");
        return ConvertChars.apply(content);
    }

    /**
     * {@code ent2ncr}: each named character reference WordPress knows (the HTML 4 names, {@code &brkbar;},
     * {@code &hibar;} and {@code &die;}) written as its numeric reference, {@code &amp;} as {@code &#38;} and
     * {@code &nbsp;} as {@code &#160;}; names match exactly, case included, with their {@code ;}. Every other text
     * is kept ({@code &apos;}, {@code &AMP;}, {@code &amp} without {@code ;}, numeric references).
     */
    public static String ent2ncr(String text) {
        return Ent2Ncr.apply(Objects.requireNonNull(text, "text"));
    }

    /**
     * {@code capital_P_dangit} with WordPress's English opening curly double quote ({@code &#8220;}). See
     * {@link #capitalPDangit(String, CapitalPMode, TexturizeStrings)}.
     */
    public static String capitalPDangit(String text, CapitalPMode mode) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(mode, "mode");
        return CapitalP.apply(text, mode, CapitalP.ENGLISH_OPENING_DOUBLE_QUOTE);
    }

    /**
     * {@code capital_P_dangit}: corrects the case-sensitive spelling "Wordpress" to "WordPress". In
     * {@link CapitalPMode#SIMPLE} mode every occurrence is corrected, even inside a word. In
     * {@link CapitalPMode#JUDICIOUS} mode only those right after a space, {@code &#8216;}, the opening double quote of
     * {@code strings}, {@code >} or {@code (} are, one prefix after the other in that order; a "Wordpress" at the
     * start of the text stays. Text without "Wordpress" is returned as it is.
     */
    public static String capitalPDangit(String text, CapitalPMode mode, TexturizeStrings strings) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(strings, "strings");
        return CapitalP.apply(text, mode, strings.openingDoubleQuote());
    }

    /**
     * {@code force_balance_tags}: closes every element left open, innermost first, and drops closing tags of
     * elements that are not open. A closing tag for an element further down closes the ones above it first; a new
     * element of the same name as the innermost open one closes it, except for article, aside, blockquote, details,
     * div, figure, object, q, section and span. Void tags such as {@code <br>} and {@code <img>} become
     * self-closing, and any other self-closed tag such as {@code <div/>} becomes an empty element. Tag names are
     * written in ASCII lower case; attributes keep their text but lose surrounding whitespace. A {@code <} before
     * an ASCII digit becomes {@code &lt;}. Comments are not skipped: tags inside them are balanced too.
     */
    public static String forceBalanceTags(String text) {
        Objects.requireNonNull(text, "text");
        return BalanceTags.apply(text);
    }

    /**
     * {@code balanceTags}: {@link #forceBalanceTags(String)} when {@code force} is true or the site option
     * {@code use_balanceTags} is on ({@code useBalanceTagsOption}); otherwise {@code text} itself, unchanged.
     */
    public static String balanceTags(String text, boolean force, boolean useBalanceTagsOption) {
        Objects.requireNonNull(text, "text");
        return force || useBalanceTagsOption ? BalanceTags.apply(text) : text;
    }

    /**
     * {@code sanitize_html_class(text)} without a fallback: every percent-encoded octet ({@code %} and two hexadecimal
     * digits) removed first, then every character outside {@code A-Z a-z 0-9 _ -}. So {@code %41b} gives {@code b},
     * {@code %%41x} gives {@code x} and {@code a%4} gives {@code a4}; any character outside ASCII is removed.
     */
    public static String sanitizeHtmlClass(String text) {
        Objects.requireNonNull(text, "text");
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        int i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '%' && i + 2 < n && isHex(text.charAt(i + 1)) && isHex(text.charAt(i + 2))) {
                // the octets go first, so what they leave around them is not read as a new one
                i += 3;
                continue;
            }
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                out.append(c);
            }
            i++;
        }
        return out.toString();
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /** PHP's {@code trim}: removes spaces, tabs, line feeds, carriage returns, NULs and vertical tabs at both ends. */
    public static String phpTrim(String text) {
        Objects.requireNonNull(text, "text");
        int start = 0;
        int end = text.length();
        while (start < end && Chars.isPhpTrim(text.charAt(start))) {
            start++;
        }
        while (end > start && Chars.isPhpTrim(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }
}
