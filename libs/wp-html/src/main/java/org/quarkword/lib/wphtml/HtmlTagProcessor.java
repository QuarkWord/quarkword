package org.quarkword.lib.wphtml;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.wpkses.HtmlDecoder;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's HTML tag processor ({@code WP_HTML_Tag_Processor}): a cursor that walks the tags and other tokens of an
 * HTML text, reads and changes their attributes and classes, and gives back the text with every change applied,
 * byte for byte as WordPress writes it.
 *
 * <p>A processor is mutable and not thread-safe: one caller owns it. The input string is never changed; edits are
 * queued and applied to a new document. URI attributes and their escaping come from the {@link Kses} instance the
 * processor was made with.
 *
 * <p>Tokens are read one at a time. The elements whose content is not markup (SCRIPT, STYLE, TEXTAREA, TITLE,
 * IFRAME, NOEMBED, NOFRAMES and XMP) are read whole, opener through closer, as one tag token. A token that runs past
 * the end of the input is never visited: the processor stops before it and {@link #pausedAtIncompleteToken()} is
 * true.
 */
public final class HtmlTagProcessor {

    private static final int BEFORE = 0;
    private static final int ON_TOKEN = 1;
    private static final int ENDED = 2;
    private static final int PAUSED = 3;

    private final String document;
    private final Kses kses;
    private final Scanner scanner;
    private int state = BEFORE;
    /** Where the next token starts. */
    private int cursor;
    /** Whether the token before the current one was a PRE or LISTING opener. */
    private boolean afterPreOrListing;

    /** A processor over {@code html} that treats URI attributes as {@link Kses#wordPress()} does. */
    public HtmlTagProcessor(String html) {
        this(html, Kses.wordPress());
    }

    /** A processor over {@code html} whose URI attributes and URL escaping come from {@code kses}. */
    public HtmlTagProcessor(String html, Kses kses) {
        this.document = Objects.requireNonNull(html, "html");
        this.kses = Objects.requireNonNull(kses, "kses");
        this.scanner = new Scanner(document);
    }

    /**
     * Moves to the next token of any kind: a tag (a whole special element counts as one), text, a comment, a
     * doctype, a funky comment, a presumptuous tag or a processing instruction. Returns false at the end of the
     * input and when the next token is incomplete; it then keeps returning false.
     */
    public boolean nextToken() {
        if (state == ENDED || state == PAUSED) {
            return false;
        }
        boolean preOrListing = state == ON_TOKEN && isPreOrListingOpener();
        int result = scanner.scan(cursor);
        if (result == Scanner.FOUND) {
            state = ON_TOKEN;
            cursor = scanner.tokenEnd;
            afterPreOrListing = preOrListing;
            return true;
        }
        state = result == Scanner.END ? ENDED : PAUSED;
        scanner.reset(cursor);
        afterPreOrListing = false;
        return false;
    }

    /** Moves to the next opening tag: {@code next_tag()}. */
    public boolean nextTag() {
        return nextTag(TagQuery.any());
    }

    /** Moves to the next opening tag with this name, ASCII case-insensitive: {@code next_tag('p')}. */
    public boolean nextTag(String tagName) {
        return nextTag(TagQuery.tag(Objects.requireNonNull(tagName, "tagName")));
    }

    /**
     * Moves to the {@code matchOffset}-th tag from here that matches {@code query}, skipping every other token.
     * Closing tags are skipped unless the query visits them. Returns false at the end or on incomplete input.
     */
    public boolean nextTag(TagQuery query) {
        Objects.requireNonNull(query, "query");
        int matches = 0;
        while (nextToken()) {
            if (scanner.type != TokenType.TAG) {
                continue;
            }
            if (scanner.closer && !query.visitClosers()) {
                continue;
            }
            if (query.tagName() != null && !nameMatches(query.tagName())) {
                continue;
            }
            if (query.className() != null) {
                continue;
            }
            if (++matches >= query.matchOffset()) {
                return true;
            }
        }
        return false;
    }

    /** Whether the processor stopped before a token that runs past the end of the input. */
    public boolean pausedAtIncompleteToken() {
        return state == PAUSED;
    }

    /** The kind of the current token; null before the first token, after the end and when paused. */
    public TokenType tokenType() {
        return state == ON_TOKEN ? scanner.type : null;
    }

    /**
     * The tag name for a tag (as {@link #getTag()}), {@code "html"} for a doctype, otherwise the token type's
     * WordPress name such as {@code "#text"}; null when there is no token.
     */
    public String tokenName() {
        TokenType type = tokenType();
        if (type == null) {
            return null;
        }
        return switch (type) {
            case TAG -> getTag();
            case DOCTYPE -> "html";
            default -> type.wordPressName();
        };
    }

    /**
     * The current tag's name, ASCII-uppercased with NUL as U+FFFD; the target as written for a processing
     * instruction or a comment that looks like one; otherwise null.
     */
    public String getTag() {
        TokenType type = tokenType();
        if (type == TokenType.TAG) {
            return Ascii.upper(name().replace('\u0000', '�'));
        }
        if (type == TokenType.PROCESSING_INSTRUCTION
                || (type == TokenType.COMMENT && scanner.commentType == CommentType.PI_NODE_LOOKALIKE)) {
            return name();
        }
        return null;
    }

    /** Whether the current token is a closing tag; {@code </br>} is not one here, as in browsers. */
    public boolean isTagCloser() {
        return tokenType() == TokenType.TAG
                && scanner.closer
                && !(scanner.nameLength == 2 && Ascii.regionMatchesIgnoreCase(document, scanner.nameStart, "br"));
    }

    /** Whether the current tag ends in {@code />}; it has no effect on parsing. */
    public boolean hasSelfClosingFlag() {
        return tokenType() == TokenType.TAG && scanner.selfClosing;
    }

    /** The document with every queued change applied. */
    public String getUpdatedHtml() {
        return document;
    }

    /** The same as {@link #getUpdatedHtml()}. */
    @Override
    public String toString() {
        return getUpdatedHtml();
    }

    /**
     * The current token's text, as WordPress's {@code get_modifiable_text} gives it, with CR LF and CR as LF: for text,
     * decoded with NUL dropped; for TEXTAREA and TITLE, the decoded content; for the other special elements, comments,
     * doctypes, funky comments and processing instructions, the raw text with NUL as U+FFFD. One leading LF is dropped
     * from TEXTAREA content and from text right after a PRE or LISTING opener. {@code ""} when there is no text.
     */
    String modifiableText() {
        TokenType type = tokenType();
        if (type == null) {
            return "";
        }
        if (type == TokenType.TEXT) {
            String text = HtmlDecoder.decodeText(newlines(scanner.textStart, scanner.textEnd));
            if (afterPreOrListing && text.startsWith("\n")) {
                text = text.substring(1);
            }
            return text.indexOf('\u0000') < 0 ? text : dropNul(text);
        }
        if (type == TokenType.TAG) {
            if (scanner.special == SpecialElements.NONE) {
                return "";
            }
            String raw = newlines(scanner.openerEnd, scanner.closerStart).replace('\u0000', '�');
            if (scanner.special != SpecialElements.RCDATA) {
                return raw;
            }
            String text = HtmlDecoder.decodeText(raw);
            boolean textarea =
                    scanner.nameLength == 8 && Ascii.regionMatchesIgnoreCase(document, scanner.nameStart, "textarea");
            return textarea && text.startsWith("\n") ? text.substring(1) : text;
        }
        return newlines(scanner.textStart, scanner.textEnd).replace('\u0000', '�');
    }

    /** The kind of the current comment; null unless the token is a comment. */
    CommentType commentType() {
        return tokenType() == TokenType.COMMENT ? scanner.commentType : null;
    }

    /** The current document, which offsets and spans refer to. */
    String document() {
        return document;
    }

    /** The Kses instance that decides URI attributes and escapes their values. */
    Kses kses() {
        return kses;
    }

    /** The current opener's attributes (first occurrences, by comparable name, in source order); empty otherwise. */
    Map<String, AttributeToken> attributes() {
        return tokenType() == TokenType.TAG ? scanner.attributes : Map.of();
    }

    /** The spans of the current opener's duplicate attributes; empty otherwise. */
    List<HtmlSpan> duplicateAttributes() {
        return tokenType() == TokenType.TAG ? scanner.duplicates : List.of();
    }

    private String name() {
        return document.substring(scanner.nameStart, scanner.nameStart + scanner.nameLength);
    }

    /** The current tag's name, as {@link #getTag()} gives it, equals {@code tagName} ASCII case-insensitively. */
    private boolean nameMatches(String tagName) {
        if (tagName.length() != scanner.nameLength) {
            return false;
        }
        for (int i = 0; i < tagName.length(); i++) {
            char c = document.charAt(scanner.nameStart + i);
            if (c == '\u0000') {
                c = '�';
            }
            if (Ascii.toLower(c) != Ascii.toLower(tagName.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private boolean isPreOrListingOpener() {
        if (scanner.type != TokenType.TAG || scanner.closer) {
            return false;
        }
        return (scanner.nameLength == 3 && Ascii.regionMatchesIgnoreCase(document, scanner.nameStart, "pre"))
                || (scanner.nameLength == 7 && Ascii.regionMatchesIgnoreCase(document, scanner.nameStart, "listing"));
    }

    /** {@code document[start, end)} with CR LF and every other CR as LF. */
    private String newlines(int start, int end) {
        int cr = start;
        while (cr < end && document.charAt(cr) != '\r') {
            cr++;
        }
        if (cr == end) {
            return document.substring(start, end);
        }
        StringBuilder out = new StringBuilder(end - start);
        out.append(document, start, cr);
        for (int i = cr; i < end; i++) {
            char c = document.charAt(i);
            if (c != '\r') {
                out.append(c);
            } else {
                out.append('\n');
                if (i + 1 < end && document.charAt(i + 1) == '\n') {
                    i++;
                }
            }
        }
        return out.toString();
    }

    private static String dropNul(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\u0000') {
                out.append(c);
            }
        }
        return out.toString();
    }
}
