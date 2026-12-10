package org.quarkword.lib.wpformatting;

import java.util.Objects;

/**
 * The word count of WordPress's time-to-read block, written to agree with the block editor's counter. It is not
 * {@code wp_trim_words}'s splitter: tags, comments, entities, dashes and punctuation are handled differently.
 */
public final class ReadingTime {

    private ReadingTime() {}

    /**
     * The time-to-read block's count of {@code text}, the editor's counter (not {@code wp_trim_words}):
     * <ol>
     *   <li>a text that is blank after PHP's {@code trim} counts 0;
     *   <li>every tag ({@code <} or {@code </}, an ASCII letter, then anything up to the next {@code >}) becomes a line
     *       break, and then every HTML comment, block delimiters included, is removed;
     *   <li>{@code &nbsp;} and {@code &#160;} (in any case) become a space;
     *   <li>for {@link WordCountType#WORDS}: entities ({@code &}, then at least one character other than ASCII white
     *       space, up to the nearest {@code ;}) are removed, {@code --} and the em dash become a space, ASCII
     *       punctuation and digits, U+0080–00BF, {@code ×}, {@code ÷}, U+2000–2BFF and U+2E00–2E7F are removed, and
     *       each run of characters ended by white space (or the end of the text) is a word;
     *   <li>for the character types: each entity counts as one character, and each code point counts, except white
     *       space for {@link WordCountType#CHARACTERS_EXCLUDING_SPACES}, and except form feed, line feed, carriage
     *       return, tab, vertical tab, the soft hyphen and the line and paragraph separators for
     *       {@link WordCountType#CHARACTERS_INCLUDING_SPACES}.
     * </ol>
     * White space here is ASCII white space, U+0085, U+00A0, U+1680, U+180E, U+2000–200A, U+2028, U+2029, U+202F,
     * U+205F and U+3000. Linear in the text, without regular expressions.
     */
    public static int count(String text, WordCountType type) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(type, "type");
        if (isBlank(text)) {
            return 0;
        }
        String plain = spaces(withoutComments(withoutTags(text)));
        return switch (type) {
            case WORDS -> words(plain);
            case CHARACTERS_EXCLUDING_SPACES -> characters(plain, false);
            case CHARACTERS_INCLUDING_SPACES -> characters(plain, true);
        };
    }

    /** Blank after PHP's {@code trim}: only space, tab, line feed, carriage return, NUL and vertical tab. */
    private static boolean isBlank(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r' && c != '\0' && c != '\u000b') {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** Each {@code <} or {@code </}, an ASCII letter, and anything up to the next {@code >} becomes a line feed. */
    static String withoutTags(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        int i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '<') {
                int j = i + 1;
                if (j < n && text.charAt(j) == '/') {
                    j++;
                }
                if (j < n && isAsciiLetter(text.charAt(j))) {
                    int close = text.indexOf('>', j + 1);
                    if (close < 0) {
                        // no '>' is left, so no later tag can close either
                        out.append(text, i, n);
                        break;
                    }
                    out.append('\n');
                    i = close + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** Removes each {@code <!--} with the nearest {@code -->} after it, and what lies between. */
    static String withoutComments(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int from = 0;
        while (true) {
            int open = text.indexOf("<!--", from);
            if (open < 0) {
                break;
            }
            int close = text.indexOf("-->", open + 4);
            if (close < 0) {
                // no "-->" is left, so no later comment can close either
                break;
            }
            out.append(text, from, open);
            from = close + 3;
        }
        return out.append(text, from, text.length()).toString();
    }

    /** {@code &nbsp;} and {@code &#160;}, in any case, become a space. */
    static String spaces(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        int i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '&' && (text.regionMatches(true, i, "&nbsp;", 0, 6) || text.startsWith("&#160;", i))) {
                out.append(' ');
                i += 6;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** ASCII white space as an entity's body may not hold it. */
    private static boolean isAsciiSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000b' || c == '\f' || c == '\r';
    }

    /**
     * Each entity ({@code &}, at least one character other than ASCII white space, then the nearest {@code ;}) is
     * replaced by {@code replacement}; scanning goes on after it.
     */
    static String entities(String text, String replacement) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        int i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c != '&') {
                out.append(c);
                i++;
                continue;
            }
            int j = i + 1;
            int end = -1;
            while (j < n) {
                char d = text.charAt(j);
                if (isAsciiSpace(d)) {
                    break;
                }
                if (d == ';' && j >= i + 2) {
                    end = j;
                    break;
                }
                j++;
            }
            if (end >= 0) {
                out.append(replacement);
                i = end + 1;
            } else {
                // every '&' before j fails at the same white space (or end), so copy up to it
                out.append(text, i, j);
                i = j;
            }
        }
        return out.toString();
    }

    /** White space as the counter's patterns read it. */
    static boolean isSpace(int cp) {
        return (cp >= '\t' && cp <= '\r')
                || cp == ' '
                || cp == 0x85
                || cp == 0xA0
                || cp == 0x1680
                || cp == 0x180E
                || (cp >= 0x2000 && cp <= 0x200A)
                || cp == 0x2028
                || cp == 0x2029
                || cp == 0x202F
                || cp == 0x205F
                || cp == 0x3000;
    }

    /** Characters the words count removes: ASCII punctuation and digits, Latin-1 marks, signs and general symbols. */
    private static boolean isRemovedInWords(int cp) {
        return (cp >= 0x21 && cp <= 0x40)
                || (cp >= 0x5B && cp <= 0x60)
                || (cp >= 0x7B && cp <= 0x7E)
                || (cp >= 0x80 && cp <= 0xBF)
                || cp == 0xD7
                || cp == 0xF7
                || (cp >= 0x2000 && cp <= 0x2BFF)
                || (cp >= 0x2E00 && cp <= 0x2E7F);
    }

    private static int words(String text) {
        String bare = entities(text, "");
        int count = 0;
        boolean inWord = false;
        int n = bare.length();
        int i = 0;
        while (i < n) {
            int cp = bare.codePointAt(i);
            int width = Character.charCount(cp);
            if (cp == '-' && i + 1 < n && bare.charAt(i + 1) == '-') {
                cp = ' ';
                width = 2;
            } else if (cp == 0x2014) {
                cp = ' ';
            }
            i += width;
            if (isRemovedInWords(cp)) {
                continue;
            }
            if (isSpace(cp)) {
                if (inWord) {
                    count++;
                    inWord = false;
                }
            } else {
                inWord = true;
            }
        }
        // the text ends in the line feed WordPress appends
        return inWord ? count + 1 : count;
    }

    private static int characters(String text, boolean includingSpaces) {
        String counted = entities(text, "a");
        int count = 0;
        int n = counted.length();
        int i = 0;
        while (i < n) {
            int cp = counted.codePointAt(i);
            i += Character.charCount(cp);
            if (includingSpaces) {
                boolean skipped = cp == '\f'
                        || cp == '\n'
                        || cp == '\r'
                        || cp == '\t'
                        || cp == '\u000b'
                        || cp == 0xAD
                        || cp == 0x2028
                        || cp == 0x2029;
                if (!skipped) {
                    count++;
                }
            } else if (!isSpace(cp)) {
                count++;
            }
        }
        return count;
    }
}
