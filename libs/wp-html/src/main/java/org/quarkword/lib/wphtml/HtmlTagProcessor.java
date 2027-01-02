package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.wpkses.HtmlDecoder;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's HTML tag processor ({@code WP_HTML_Tag_Processor}): a cursor that walks the tags and other tokens of an
 * HTML text, reads and changes their attributes and classes, and gives back the text with every change applied,
 * byte for byte as WordPress writes it.
 *
 * <p>A processor is mutable and not thread-safe: one caller owns it. The input string is never changed; edits are
 * queued and applied to a new document by {@link #getUpdatedHtml()}, after which offsets refer to that document. URI
 * attributes and their escaping come from the {@link Kses} instance the processor was made with.
 *
 * <p>Tokens are read one at a time. The elements whose content is not markup (SCRIPT, STYLE, TEXTAREA, TITLE,
 * IFRAME, NOEMBED, NOFRAMES and XMP) are read whole, opener through closer, as one tag token. A token that runs past
 * the end of the input is never visited: the processor stops before it and {@link #pausedAtIncompleteToken()} is
 * true.
 *
 * <p>A bookmark remembers a token by name, so that {@link #seek} can return to it, and {@link #bookmarkSpan} gives
 * where it lies in the current document.
 *
 * <p>The balanced-tag methods ({@link #nextBalancedTagCloserTag}, {@link #skipToTagCloser},
 * {@link #contentBetweenBalancedTemplateTags}, {@link #setContentBetweenBalancedTags} and
 * {@link #appendContentAfterTemplateTagCloser}) are those of WordPress's interactivity directives processor. They
 * take none of the bookmarks a caller may set, so they work whatever the caller holds. A text replacement they queue
 * is applied when the processor moves on past the tag before it, so the next token read is in the new text.
 */
public final class HtmlTagProcessor {

    /** The most bookmarks a processor holds at once. */
    public static final int MAX_BOOKMARKS = 10;

    /** The most {@link #seek} calls that move the processor; later ones fail. */
    public static final int MAX_SEEK_OPS = 1000;

    /** The tags that are not void and still never visit a closer of their own: their content is not markup. */
    private static final Set<String> NO_CLOSER_VISIT =
            Set.of("SCRIPT", "IFRAME", "NOEMBED", "NOFRAMES", "STYLE", "TEXTAREA", "TITLE", "XMP");

    /** {@link Kses#wordPress()}'s URI attribute names, shared by every processor that uses it. */
    private static final Set<String> WORDPRESS_URI_ATTRIBUTES =
            Set.copyOf(Kses.wordPress().uriAttributes());

    private static final int BEFORE = 0;
    private static final int ON_TOKEN = 1;
    private static final int ENDED = 2;
    private static final int PAUSED = 3;

    private final Text document;
    private final Kses kses;
    private Scanner scanner;
    private final ClassUpdates classUpdates = new ClassUpdates();
    /** The current tag's queued attribute changes, by comparable name, in the order each name was first changed. */
    private final LinkedHashMap<String, Replacement> updates = new LinkedHashMap<>();
    /** Queued changes no longer tied to a name: duplicate removals and the changes of earlier tags. */
    private final List<Replacement> queued = new ArrayList<>();
    /** The current tag's duplicate spans by comparable name, built on the first removal; null until then. */
    private Map<String, List<HtmlSpan>> duplicatesByName;
    /** Bookmarked spans by name; every flush moves them. */
    private final Map<String, HtmlSpan> bookmarks = new HashMap<>();
    /** The seeks that moved the processor. */
    private int seeks;
    /** The seeks refused because {@link #MAX_SEEK_OPS} had been reached. */
    private int refusedSeeks;
    /** The largest start of a queued text replacement ({@link Replacement.Kind#TEXT}); -1 when none is queued. */
    private int lastTextStart = -1;
    /** The URI attribute names, looked up on first use. */
    private Set<String> uriAttributes;

    private int state = BEFORE;
    /** Where the next token starts. */
    private int cursor;
    /**
     * Where the last PRE or LISTING opener read ended: a text token starting exactly here drops one leading LF. It is
     * not moved when edits are applied, as in WordPress, so an applied edit before it ends the rule for that text.
     */
    private int newlineSkippedAt = -1;

    /** A processor over {@code html} that treats URI attributes as {@link Kses#wordPress()} does. */
    public HtmlTagProcessor(String html) {
        this(html, Kses.wordPress());
    }

    /** A processor over {@code html} whose URI attributes and URL escaping come from {@code kses}. */
    public HtmlTagProcessor(String html, Kses kses) {
        this.document = Text.of(Objects.requireNonNull(html, "html"));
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
        leaveToken();
        // a text replacement at or after the current token's end is applied first, so it is read as the next tokens
        if (state == ON_TOKEN && lastTextStart >= scanner.tokenEnd) {
            flush();
        }
        return readTokenAt(cursor);
    }

    /** Reads the token at {@code at}: the processor is then on it, or at the end, or paused before it. */
    private boolean readTokenAt(int at) {
        int result = scanner.scan(at);
        if (result == Scanner.FOUND) {
            state = ON_TOKEN;
            cursor = scanner.tokenEnd;
            notePreOrListing();
            return true;
        }
        state = result == Scanner.END ? ENDED : PAUSED;
        cursor = at;
        scanner.reset(at);
        return false;
    }

    private void notePreOrListing() {
        if (isPreOrListingOpener()) {
            newlineSkippedAt = scanner.tokenEnd;
        }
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
            if (query.className() != null && !hasClass(query.className())) {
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
            return Ascii.upper(name().replace('\u0000', '\uFFFD'));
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

    /**
     * The value of the current opener's attribute {@code name}, compared ASCII case-insensitively: the first occurrence
     * of the name, with CR LF and CR as LF and NUL as U+FFFD, then character references decoded as in an attribute.
     * Null when the attribute is missing or has no value, and off an opening tag; {@link #hasAttribute} tells a
     * boolean attribute from a missing one. A NUL in {@code name} never matches. A change queued on this tag is seen:
     * the value it writes, read back the same way. {@code </br>} counts as a closing tag here, although
     * {@link #isTagCloser()} is false on it.
     */
    public String getAttribute(String name) {
        Objects.requireNonNull(name, "name");
        if (!onOpener()) {
            return null;
        }
        String key = Ascii.lower(name);
        Replacement pending = pending(key);
        if (pending != null) {
            return pending.kind() == Replacement.Kind.VALUE ? HtmlDecoder.decodeAttribute(pending.value()) : null;
        }
        return originalValue(scanner.attributes.get(key));
    }

    /**
     * Whether the current opener has the attribute {@code name}, with a value or without one, queued changes
     * included.
     */
    public boolean hasAttribute(String name) {
        Objects.requireNonNull(name, "name");
        if (!onOpener()) {
            return false;
        }
        String key = Ascii.lower(name);
        Replacement pending = pending(key);
        return pending != null ? !pending.isRemoval() : scanner.attributes.containsKey(key);
    }

    /**
     * Whether {@code className} is one of the current opener's class names, compared exactly ({@link #classList()}).
     * False off an opening tag and for {@code ""}.
     */
    public boolean hasClass(String className) {
        Objects.requireNonNull(className, "className");
        String value = onOpener() ? getAttribute("class") : null;
        return value != null && ClassUpdates.contains(value, className);
    }

    /**
     * The current opener's distinct class names in first-occurrence order: the decoded {@code class} value split on
     * space, TAB, LF, FF and CR, queued changes included. Empty when there is no class value or no opening tag
     * ({@code </br>} counts as a closing tag here). The list is an unmodifiable snapshot.
     */
    public List<String> classList() {
        String value = onOpener() ? getAttribute("class") : null;
        return value == null ? List.of() : classUpdates.classList(value);
    }

    /**
     * The current opener's attribute names that start with {@code prefix}, compared ASCII case-insensitively: each
     * name once, ASCII-lowercased with NUL as U+FFFD: first the names of attributes queued to be added, in the order
     * they were first set, then the tag's own names in source order, without those queued for removal. Empty off an
     * opening tag ({@code </br>} counts as a closing tag here); unmodifiable.
     */
    public List<String> getAttributeNamesWithPrefix(String prefix) {
        String lower = Ascii.lower(Objects.requireNonNull(prefix, "prefix"));
        if (!onOpener()) {
            return List.of();
        }
        if (!classUpdates.isEmpty() && "class".startsWith(lower)) {
            if (scanner.attributes.containsKey("class")
                    ? classUpdates.contains(ClassUpdates.Action.REMOVE)
                    : classUpdates.contains(ClassUpdates.Action.ADD)) {
                applyClassUpdates();
            }
        }
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, Replacement> update : updates.entrySet()) {
            String name = update.getKey();
            if (!update.getValue().isRemoval() && !scanner.attributes.containsKey(name) && name.startsWith(lower)) {
                names.add(name);
            }
        }
        for (String name : scanner.attributes.keySet()) {
            Replacement pending = updates.get(name);
            if (name.startsWith(lower) && (pending == null || !pending.isRemoval())) {
                names.add(name);
            }
        }
        return Collections.unmodifiableList(names);
    }

    /**
     * Sets the current opener's attribute {@code name} to {@code value}. Returns false, and changes nothing, off an
     * opening tag, for an invalid name, for a null value, and when a URI attribute's non-empty value escapes to
     * nothing (a refused URL). An existing attribute is rewritten where it is, its first occurrence only; a new one is
     * inserted right after the tag name. The value is written double-quoted, URI attributes escaped as a URL by the
     * processor's {@link Kses} and all others with {@code < > & " '} as character references. The name is written as
     * given. Setting {@code class} drops the queued {@link #addClass}/{@link #removeClass} calls.
     */
    public boolean setAttribute(String name, String value) {
        Objects.requireNonNull(name, "name");
        if (!onOpener() || !AttributeNames.isValid(name) || value == null) {
            return false;
        }
        String escaped;
        if (isUriAttribute(name)) {
            escaped = kses.escUrl(value);
            if (escaped.isEmpty() && !value.isEmpty()) {
                return false;
            }
        } else {
            escaped = AttributeEscaper.plain(value);
        }
        queueSet(name, name + "=\"" + escaped + "\"", Replacement.Kind.VALUE, escaped);
        return true;
    }

    /**
     * {@code true} writes {@code name} as a bare attribute, without a value; {@code false} is
     * {@link #removeAttribute(String)}. Otherwise as {@link #setAttribute(String, String)}.
     */
    public boolean setAttribute(String name, boolean value) {
        Objects.requireNonNull(name, "name");
        if (!onOpener() || !AttributeNames.isValid(name)) {
            return false;
        }
        if (!value) {
            return removeAttribute(name);
        }
        queueSet(name, name, Replacement.Kind.BOOLEAN, null);
        return true;
    }

    /** Sets the attribute to the decimal text of {@code value}, as {@link #setAttribute(String, String)}. */
    public boolean setAttribute(String name, long value) {
        return setAttribute(name, Long.toString(value));
    }

    /**
     * Sets the attribute to PHP's text of {@code value} (14 significant digits, such as {@code 1}, {@code 0.3} or
     * {@code 1.0E+20}), as {@link #setAttribute(String, String)}.
     */
    public boolean setAttribute(String name, double value) {
        return setAttribute(name, PhpFloats.toPhpString(value));
    }

    /**
     * Removes the current opener's attribute {@code name}, compared ASCII case-insensitively, with every duplicate of
     * it; the whitespace around them stays. Returns false off an opening tag and when the tag has no such attribute;
     * a queued new attribute of that name is then dropped. Removing {@code class} drops the queued class changes.
     * Removing the same name again on the same tag queues its duplicates only once (WordPress queues them again and
     * its flush then copies overlapping tails; README "Differences from WordPress").
     */
    public boolean removeAttribute(String name) {
        Objects.requireNonNull(name, "name");
        if (!onOpener()) {
            return false;
        }
        String key = Ascii.lower(name);
        if (key.equals("class")) {
            classUpdates.clear();
        }
        AttributeToken attribute = scanner.attributes.get(key);
        if (attribute == null) {
            updates.remove(key);
            return false;
        }
        updates.put(key, Replacement.removal(attribute.start(), attribute.length()));
        List<HtmlSpan> spans = duplicates().remove(key);
        if (spans != null) {
            for (HtmlSpan span : spans) {
                queued.add(Replacement.removal(span.start(), span.length()));
            }
        }
        return true;
    }

    /**
     * Queues adding the class {@code className} to the current opener; the class attribute is rewritten when the
     * change is applied, and not at all when the class is already there. Names are used as given. False off an
     * opening tag.
     */
    public boolean addClass(String className) {
        Objects.requireNonNull(className, "className");
        if (!onOpener()) {
            return false;
        }
        classUpdates.add(className);
        return true;
    }

    /**
     * Queues removing the class {@code className}, every occurrence of it, from the current opener; a class attribute
     * left empty is removed. False off an opening tag.
     */
    public boolean removeClass(String className) {
        Objects.requireNonNull(className, "className");
        if (!onOpener()) {
            return false;
        }
        classUpdates.remove(className);
        return true;
    }

    /**
     * The document with every queued change applied. The changes are applied to the processor's document too: it
     * stays on the same token, now read from the new document, and later edits build on it.
     */
    public String getUpdatedHtml() {
        flush();
        return document.toString();
    }

    /**
     * Applies every queued change to the document, in place, moves the bookmarks, and reads the current token again
     * where it now is. Its cost is the size of the changes plus how far they lie from the previous ones.
     */
    private void flush() {
        applyClassUpdates();
        if (updates.isEmpty() && queued.isEmpty()) {
            return;
        }
        List<Replacement> all = new ArrayList<>(queued.size() + updates.size());
        all.addAll(queued);
        all.addAll(updates.values());
        queued.clear();
        updates.clear();
        duplicatesByName = null;
        lastTextStart = -1;
        Flush flush = new Flush(all);
        int tokenStart = scanner.tokenStart;
        flush.apply(document);
        for (Iterator<Map.Entry<String, HtmlSpan>> it = bookmarks.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, HtmlSpan> bookmark = it.next();
            HtmlSpan shifted = flush.shift(bookmark.getValue());
            if (shifted == null) {
                it.remove();
            } else {
                bookmark.setValue(shifted);
            }
        }
        scanner = new Scanner(document);
        if (state == ON_TOKEN) {
            scanner.scan(flush.shift(tokenStart));
            cursor = scanner.tokenEnd;
            notePreOrListing();
        } else {
            cursor = flush.shift(cursor);
            scanner.reset(cursor);
        }
    }

    /**
     * Bookmarks the current token as {@code name}: the span of a tag from {@code <} through {@code >}, of a special
     * element from its opener through its closer, of any other token its whole text. Setting a name again moves it.
     * Returns false at the end, when paused before an incomplete token, and for a new name when
     * {@link #MAX_BOOKMARKS} are set.
     *
     * @throws IllegalStateException before the first token has been read
     */
    public boolean setBookmark(String name) {
        Objects.requireNonNull(name, "name");
        if (state == BEFORE) {
            throw new IllegalStateException("no current token");
        }
        if (state != ON_TOKEN || (!bookmarks.containsKey(name) && bookmarks.size() >= MAX_BOOKMARKS)) {
            return false;
        }
        bookmarks.put(name, new HtmlSpan(scanner.tokenStart, scanner.tokenEnd - scanner.tokenStart));
        return true;
    }

    /** Whether a bookmark {@code name} is set. */
    public boolean hasBookmark(String name) {
        return bookmarks.containsKey(Objects.requireNonNull(name, "name"));
    }

    /** Removes the bookmark {@code name}; false when there is none. */
    public boolean releaseBookmark(String name) {
        return bookmarks.remove(Objects.requireNonNull(name, "name")) != null;
    }

    /**
     * Moves back (or forward) to the token bookmarked as {@code name}: every queued change is applied first, as by
     * {@link #getUpdatedHtml()}, then the token is read again, and {@link #nextTag()} and the others go on after it.
     * Returns true without doing anything when the processor is already on that token. Returns false for an unknown
     * name and, once {@link #MAX_SEEK_OPS} seeks have moved the processor, for every later seek that would move it
     * ({@link #refusedSeeks()} counts those).
     */
    public boolean seek(String name) {
        HtmlSpan span = bookmarks.get(Objects.requireNonNull(name, "name"));
        if (span == null) {
            return false;
        }
        if (onSpan(span.start(), span.end())) {
            return true;
        }
        if (!countSeek()) {
            return false;
        }
        flush();
        span = bookmarks.get(name);
        if (span == null) {
            return false;
        }
        leaveToken();
        return readTokenAt(span.start());
    }

    /**
     * How many seeks were refused because {@link #MAX_SEEK_OPS} seeks had already moved the processor: those of
     * {@link #seek} and the seek back of {@link #setContentBetweenBalancedTags}. WordPress raises a notice for each;
     * this library raises none, and a caller that reports them reads this count.
     */
    public int refusedSeeks() {
        return refusedSeeks;
    }

    /**
     * {@link #getAttributeNamesWithPrefix} where WordPress's {@code get_attribute_names_with_prefix} gives a list,
     * empty where it gives {@code null}: on a closing tag, on {@code </br>}, on a token that is not a tag, before the
     * first token and at the end. On an opening tag the list is present, possibly empty.
     */
    public Optional<List<String>> attributeNamesIfOpener(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        return onOpener() ? Optional.of(getAttributeNamesWithPrefix(prefix)) : Optional.empty();
    }

    /**
     * Whether the current token is a tag whose closer the balanced-tag walks look for: every tag, opener or closer, but
     * the void elements ({@link HtmlElements#isVoid}) and SCRIPT, IFRAME, NOEMBED, NOFRAMES, STYLE, TEXTAREA, TITLE and
     * XMP, whose content is not markup. NOSCRIPT and TEMPLATE count. As in WordPress the test is on {@link #getTag()},
     * so it is false on text, comments and doctypes, and true on a processing instruction whose target is not a void
     * element's name ({@code <?xml x?>}).
     */
    public boolean hasAndVisitsItsCloserTag() {
        String tag = getTag();
        return tag != null && !HtmlElements.isVoid(tag) && !NO_CLOSER_VISIT.contains(tag);
    }

    /**
     * From a tag that {@link #hasAndVisitsItsCloserTag visits its closer}, moves to its balanced closer: the tags with
     * the same name (ASCII case-insensitive, self-closing flags ignored) are counted, openers up and closers down, and
     * every other token is passed over unchecked; the first closer met at depth 0 is the one. Returns false without
     * moving when the current token does not visit its closer, and false at the end of the input, or paused, when
     * there is no such closer. Started on a closing tag, it looks for the next closer of that name at depth 0.
     */
    public boolean nextBalancedTagCloserTag() {
        String tag = getTag();
        if (!hasAndVisitsItsCloserTag()) {
            return false;
        }
        TagQuery sameName = TagQuery.tag(tag).visitingClosers();
        int depth = 0;
        while (nextTag(sameName)) {
            if (!isTagCloser()) {
                depth++;
            } else if (depth == 0) {
                return true;
            } else {
                depth--;
            }
        }
        return false;
    }

    /**
     * Moves past every token to the closer of the current tag's name (as {@link #getTag()} gives it) at depth 0, as
     * WordPress does from an SVG or MATH opener: tags of that name count, openers up and closers down, except those
     * with a self-closing flag ({@code <svg/>}); started on a closer, the depth starts at one all the same. On the way,
     * {@code onDirectivesInside} runs once for each opening tag met that has an attribute whose name starts with
     * {@code data-wp-} (ASCII case-insensitive), self-closing ones included. Returns true when that closer was
     * reached; otherwise the processor ends up at the end of the input (or paused), as for a self-closing
     * {@code <svg/>} or an unclosed {@code <svg>}, and returns false.
     */
    public boolean skipToTagCloser(Runnable onDirectivesInside) {
        Objects.requireNonNull(onDirectivesInside, "onDirectivesInside");
        String tag = getTag();
        int depth = 1;
        while (depth > 0 && nextTag(TagQuery.any().visitingClosers())) {
            if (onOpener() && !getAttributeNamesWithPrefix("data-wp-").isEmpty()) {
                onDirectivesInside.run();
            }
            if (hasSelfClosingFlag()) {
                continue;
            }
            if (getTag().equals(tag)) {
                depth += isTagCloser() ? -1 : 1;
            }
        }
        return depth == 0;
    }

    /**
     * On a TEMPLATE tag ({@link #getTag()} equal to {@code TEMPLATE}), the text between it and its balanced closer,
     * as written; the queued changes are applied first. The processor is then on that closer; it is not moved back.
     * Empty, and nothing is applied, when the current token is not TEMPLATE; empty, at the end of the input, when it
     * has no balanced closer ({@link #nextBalancedTagCloserTag}).
     */
    public Optional<String> contentBetweenBalancedTemplateTags() {
        if (!"TEMPLATE".equals(getTag())) {
            return Optional.empty();
        }
        flush();
        int openerEnd = scanner.tokenEnd;
        if (!nextBalancedTagCloserTag()) {
            return Optional.empty();
        }
        return Optional.of(document.substring(openerEnd, scanner.tokenStart));
    }

    /**
     * Replaces the content between the current tag and its balanced closer ({@link #nextBalancedTagCloserTag}) with
     * {@code newContent} escaped as WordPress's {@code esc_html} does ({@code & < > " '} written {@code &amp; &lt; &gt;
     * &quot; &#039;}, an existing character reference kept), then seeks back to the tag (one counted seek) and returns
     * true. The queued changes are applied first, whatever the result. The replacement stays queued until the
     * processor moves on past the tag, or {@link #getUpdatedHtml()} or a seek applies it, so the next token read is
     * the first one after the new content. Returns false, without a replacement, before the first token, at the end,
     * and when the current tag does not visit its closer or has no balanced closer (the processor is then at the end
     * of the input, or paused). When the seek back is refused ({@link #MAX_SEEK_OPS}), it still returns true, the
     * replacement stays queued, and the processor stays on the closer; {@link #refusedSeeks()} counts it.
     */
    public boolean setContentBetweenBalancedTags(String newContent) {
        Objects.requireNonNull(newContent, "newContent");
        flush();
        int openerStart = scanner.tokenStart;
        int openerEnd = scanner.tokenEnd;
        if (!nextBalancedTagCloserTag()) {
            return false;
        }
        int closerStart = scanner.tokenStart;
        // nothing was queued since the flush above, so the opener's span is still current
        if (countSeek()) {
            leaveToken();
            readTokenAt(openerStart);
        }
        queueText(openerEnd, closerStart - openerEnd, Kses.escAttr(newContent));
        return true;
    }

    /**
     * On the closer of a TEMPLATE ({@link #isTagCloser()} and {@link #getTag()} equal to {@code TEMPLATE}), queues
     * {@code newContent}, as given, right after it, once the queued changes have been applied, and returns true; moving
     * on applies it, so the next token read is its first. Several calls insert each text before the earlier ones.
     * Returns false, changing nothing, anywhere else and for {@code ""} and {@code "0"} (PHP's empty strings).
     */
    public boolean appendContentAfterTemplateTagCloser(String newContent) {
        Objects.requireNonNull(newContent, "newContent");
        if (newContent.isEmpty() || newContent.equals("0") || !isTagCloser() || !"TEMPLATE".equals(getTag())) {
            return false;
        }
        flush();
        queueText(scanner.tokenEnd, 0, newContent);
        return true;
    }

    /**
     * Where the bookmark {@code name} lies, in chars of the current document: the input until the first
     * {@link #getUpdatedHtml()} (or {@link #seek}) that applies changes, then that call's result. Queued changes move
     * it only once applied. Empty when there is no such bookmark.
     */
    public Optional<HtmlSpan> bookmarkSpan(String name) {
        return Optional.ofNullable(bookmarks.get(Objects.requireNonNull(name, "name")));
    }

    /**
     * The same as {@link #getUpdatedHtml()}: it applies the queued changes and moves the bookmark spans. Do not call it
     * for logging or in a debugger while spans are in use.
     */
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
            if (scanner.tokenStart == newlineSkippedAt && text.startsWith("\n")) {
                text = text.substring(1);
            }
            return text.indexOf('\u0000') < 0 ? text : dropNul(text);
        }
        if (type == TokenType.TAG) {
            if (scanner.special == SpecialElements.NONE) {
                return "";
            }
            String raw = newlines(scanner.openerEnd, scanner.closerStart).replace('\u0000', '\uFFFD');
            if (scanner.special != SpecialElements.RCDATA) {
                return raw;
            }
            String text = HtmlDecoder.decodeText(raw);
            boolean textarea =
                    scanner.nameLength == 8 && Ascii.regionMatchesIgnoreCase(document, scanner.nameStart, "textarea");
            return textarea && text.startsWith("\n") ? text.substring(1) : text;
        }
        return newlines(scanner.textStart, scanner.textEnd).replace('\u0000', '\uFFFD');
    }

    /** The kind of the current comment; null unless the token is a comment. */
    CommentType commentType() {
        return tokenType() == TokenType.COMMENT ? scanner.commentType : null;
    }

    /** The current document, which offsets and spans refer to. */
    String document() {
        return document.toString();
    }

    /** The Kses instance that decides URI attributes and escapes their values. */
    Kses kses() {
        return kses;
    }

    /** Whether the current token is an opening tag; {@code </br>} is a closer here. */
    boolean onOpener() {
        return tokenType() == TokenType.TAG && !scanner.closer;
    }

    /** The current opener's attributes (first occurrences, by comparable name, in source order); empty otherwise. */
    Map<String, AttributeToken> attributes() {
        return tokenType() == TokenType.TAG ? scanner.attributes : Map.of();
    }

    /** The spans of the current opener's duplicate attributes; empty otherwise. */
    List<HtmlSpan> duplicateAttributes() {
        return tokenType() == TokenType.TAG ? scanner.duplicates : List.of();
    }

    /** Whether the processor is on the token that spans {@code [start, end)}. */
    private boolean onSpan(int start, int end) {
        // a bookmark on the current token has its start and length: two bookmarks of one token are equal
        return state == ON_TOKEN && scanner.tokenStart == start && scanner.tokenEnd == end;
    }

    /** Counts a seek that moves the processor; false, counted as refused, once {@link #MAX_SEEK_OPS} have moved it. */
    private boolean countSeek() {
        if (seeks >= MAX_SEEK_OPS) {
            refusedSeeks++;
            return false;
        }
        seeks++;
        return true;
    }

    /** Queues a replacement, not an attribute edit, of {@code length} chars from {@code start} by {@code text}. */
    private void queueText(int start, int length, String text) {
        queued.add(new Replacement(start, length, text, Replacement.Kind.TEXT, null));
        lastTextStart = Math.max(lastTextStart, start);
    }

    /** The queued change of the current opener's attribute {@code key}; the class changes are applied first. */
    private Replacement pending(String key) {
        if (key.equals("class")) {
            applyClassUpdates();
        }
        return updates.get(key);
    }

    /** An attribute's value as written, with CR LF and CR as LF, NUL as U+FFFD and character references decoded. */
    private String originalValue(AttributeToken attribute) {
        if (attribute == null || attribute.isBoolean()) {
            return null;
        }
        int start = attribute.valueStart();
        return HtmlDecoder.decodeAttribute(
                newlines(start, start + attribute.valueLength()).replace('\u0000', '\uFFFD'));
    }

    private boolean isUriAttribute(String name) {
        if (uriAttributes == null) {
            uriAttributes = kses == Kses.wordPress() ? WORDPRESS_URI_ATTRIBUTES : new HashSet<>(kses.uriAttributes());
        }
        return uriAttributes.contains(Ascii.lower(name));
    }

    /** Queues writing the attribute {@code name} as {@code text}: over its first occurrence, or after the tag name. */
    private void queueSet(String name, String text, Replacement.Kind kind, String value) {
        String key = Ascii.lower(name);
        if (key.equals("class")) {
            classUpdates.clear();
        }
        AttributeToken attribute = scanner.attributes.get(key);
        Replacement replacement = attribute != null
                ? new Replacement(attribute.start(), attribute.length(), text, kind, value)
                : new Replacement(scanner.nameStart + scanner.nameLength, 0, " " + text, kind, value);
        updates.put(key, replacement);
    }

    /** The current tag's duplicate spans by comparable name, each name's taken out once its removal queues them. */
    private Map<String, List<HtmlSpan>> duplicates() {
        if (duplicatesByName == null) {
            duplicatesByName = new HashMap<>();
            List<HtmlSpan> spans = scanner.duplicates;
            for (int i = 0; i < spans.size(); i++) {
                duplicatesByName
                        .computeIfAbsent(scanner.duplicateNames.get(i), k -> new ArrayList<>())
                        .add(spans.get(i));
            }
        }
        return duplicatesByName;
    }

    /**
     * Turns the queued class changes into a change of the class attribute: rewritten when the class names change,
     * removed with its duplicates when none are left, untouched otherwise.
     */
    private void applyClassUpdates() {
        if (classUpdates.isEmpty()) {
            return;
        }
        String value;
        Replacement pendingClass = updates.get("class");
        if (pendingClass != null) {
            value = pendingClass.kind() == Replacement.Kind.VALUE
                    ? HtmlDecoder.decodeAttribute(pendingClass.value())
                    : "";
        } else {
            AttributeToken attribute = scanner.attributes.get("class");
            value = attribute == null || attribute.isBoolean() ? "" : originalValue(attribute);
        }
        String updated = classUpdates.apply(value);
        if (updated == null) {
            return;
        }
        if (updated.isEmpty()) {
            removeAttribute("class");
        } else {
            setAttribute("class", updated);
        }
    }

    /** Before moving to another token: the class changes are applied and the tag's changes stop being by name. */
    private void leaveToken() {
        applyClassUpdates();
        if (!updates.isEmpty()) {
            queued.addAll(updates.values());
            updates.clear();
        }
        duplicatesByName = null;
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
                c = '\uFFFD';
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
