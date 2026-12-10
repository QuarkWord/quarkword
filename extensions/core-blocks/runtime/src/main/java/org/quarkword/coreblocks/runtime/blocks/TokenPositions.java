package org.quarkword.coreblocks.runtime.blocks;

import java.util.Arrays;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TokenType;

/**
 * Where an offset of some HTML lies for the tag processor: at the start of a tag, inside an HTML comment
 * ({@code <!-- ... -->}), or elsewhere (inside a tag's attributes, the text of a special element such as {@code script}
 * or {@code textarea}, another kind of comment). WordPress places some markup with regular expressions over the raw
 * text; a renderer that follows them asks this before it writes there, so that what it writes stays an element of its
 * own. The tokens are read once, as far as the offsets asked for, so a series of questions costs one pass.
 */
final class TokenPositions {

    /** Where an offset lies. */
    enum Kind {
        TAG_START,
        IN_COMMENT,
        OTHER
    }

    private static final String BOOKMARK = "token";

    private final String html;
    private final HtmlTagProcessor processor;
    private int[] starts = new int[16];
    private int[] ends = new int[16];
    private TokenType[] types = new TokenType[16];
    private int count;
    private boolean done;

    TokenPositions(String html) {
        this.html = html;
        this.processor = new HtmlTagProcessor(html);
    }

    /** Where {@code offset} lies. */
    Kind kind(int offset) {
        int index = tokenAt(offset);
        if (index < 0) {
            return Kind.OTHER;
        }
        if (types[index] == TokenType.TAG && starts[index] == offset) {
            return Kind.TAG_START;
        }
        return isHtmlComment(index) && offset > starts[index] ? Kind.IN_COMMENT : Kind.OTHER;
    }

    /** Whether a token ends right before {@code offset}, so that what is written there starts a token of its own. */
    boolean endsToken(int offset) {
        if (offset <= 0) {
            return false;
        }
        int index = tokenAt(offset - 1);
        return index >= 0 && ends[index] == offset;
    }

    /**
     * Whether {@code from} (inside an HTML comment) and {@code to} (exclusive) lie in the same HTML comment, before its
     * closing {@code -->}.
     */
    boolean sameComment(int from, int to) {
        int index = tokenAt(from);
        if (index < 0 || !isHtmlComment(index) || from <= starts[index]) {
            return false;
        }
        return to <= ends[index] - 3;
    }

    private boolean isHtmlComment(int index) {
        // <!-- --> is the shortest comment that is not closed abruptly; bogus comments end at the first >
        return types[index] == TokenType.COMMENT
                && ends[index] - starts[index] >= 7
                && html.startsWith("<!--", starts[index]);
    }

    /** The index of the token that holds {@code offset}, or -1 when no token does. */
    private int tokenAt(int offset) {
        while (!done && (count == 0 || ends[count - 1] <= offset)) {
            readNext();
        }
        int low = 0;
        int high = count - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (ends[middle] <= offset) {
                low = middle + 1;
            } else if (starts[middle] > offset) {
                high = middle - 1;
            } else {
                return middle;
            }
        }
        return -1;
    }

    private void readNext() {
        if (!processor.nextToken()) {
            done = true;
            return;
        }
        processor.setBookmark(BOOKMARK);
        HtmlSpan span = processor.bookmarkSpan(BOOKMARK).orElseThrow();
        if (count == starts.length) {
            starts = Arrays.copyOf(starts, count * 2);
            ends = Arrays.copyOf(ends, count * 2);
            types = Arrays.copyOf(types, count * 2);
        }
        starts[count] = span.start();
        ends[count] = span.end();
        types[count] = processor.tokenType();
        count++;
    }
}
