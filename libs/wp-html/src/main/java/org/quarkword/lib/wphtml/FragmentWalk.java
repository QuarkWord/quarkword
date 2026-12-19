package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.quarkword.lib.wpkses.HtmlDecoder;

/**
 * The part of the HTML standard's tree building (a fragment whose context is {@code body}) that tells where one element
 * ends, as WordPress's HTML processor reads it: the first opening tag with a given name, then the token that takes that
 * element off the stack of open elements.
 *
 * <p>The walk keeps the stack of open elements with each element's namespace, the insertion mode and the stack of
 * template insertion modes, the form element pointer and the list of active formatting elements. It follows the in-body
 * rules, the table, caption, column group, table body, row, cell and template modes, {@code select} as the standard
 * parses it since customizable selects ({@code select} bounds every scope), and foreign content ({@code svg},
 * {@code math}) with its breakout tags and integration points. The tokenizer reads foreign content when the current
 * node is an SVG or MathML element that is no integration point: there no element's content is raw text, and CDATA
 * sections are real.
 *
 * <p>Three outcomes come from it:
 *
 * <ul>
 *   <li>{@link Outcome#CLOSED}: an end tag of the element's own name took it off the stack;
 *   <li>{@link Outcome#IMPLIED}: something else did (a start tag, an ancestor's or another element's end tag, or the
 *       end of the input, an unfinished last token included);
 *   <li>{@link Outcome#STOPPED}: the walk met markup that WordPress's processor does not support before the element was
 *       found or before it was closed. A token is one step: when a step stops, an element it closed on the way does not
 *       count.
 * </ul>
 *
 * <p>Markup WordPress stops on: {@code plaintext}; a formatting element that has to be reopened after it was closed
 * implicitly; a stray end tag of a formatting element; an end tag of a formatting element that has a special element
 * open inside it; a {@code </form>} whose form is not the current node; anything that a table would move out of itself
 * (text other than whitespace, or a tag a table cannot hold); and an {@code <a>} that takes the element sought, an
 * earlier out-of-scope {@code a}, out of the middle of the stack.
 *
 * <p>WordPress follows the element sought by its depth. When an {@code <a>} takes an earlier {@code a} out of the
 * middle of the stack below it, the walk ends at the pop of the element one level above it (one more per such
 * removal): with that element's name the outcome is as for the element itself, with another name WordPress keeps the
 * HTML (a stop).
 *
 * <p>Where WordPress's processor differs from the standard, the walk follows WordPress: its list item scope is also
 * bounded by {@code button}; it reads {@code </br>} as a {@code <br>} start tag in a template too; it splits the
 * whitespace (after any NUL characters) that starts a text in a table into a text of its own; and it passes over a
 * token the tree builder ignores (an ignored tag, a doctype, a text of NUL characters only), so that an element such a
 * token closed is noticed at the next token, where a stop still keeps the HTML.
 *
 * <p>An element the parser creates with no tag of its own (the {@code tbody}, {@code tr} or {@code colgroup} a table
 * part implies, or the {@code p} of a stray {@code </p>}) is found like any other; its opening tag is taken to be the
 * empty span at the start of the HTML.
 *
 * <p>Every step costs constant time apart from the elements it pops and the text it reads: each open element records
 * the nearest special element, scope boundaries, heading, HTML element and mode-setting element below it, and both the
 * stack and the formatting list index their elements by name, so no step scans the stack. When an {@code a} is taken
 * out of the middle of the stack, the records of the elements above it are rebuilt; each element is rebuilt at most
 * once that way. The walk is linear in the input.
 */
final class FragmentWalk {

    /** How the walk ended. */
    enum Outcome {
        /** No opening tag of the name. */
        NOT_FOUND,
        /** Closed by an end tag of its own name. */
        CLOSED,
        /** Closed implicitly. */
        IMPLIED,
        /** The walk stopped; the HTML stays as it is. */
        STOPPED
    }

    /**
     * Where the element lies: its opening tag at {@code [openerStart, openerEnd)} and, for {@link Outcome#CLOSED},
     * its end tag from {@code closerStart}. Offsets are -1 where they do not apply. {@code firstTagIsStrayP}: the first
     * element of the HTML is the {@code p} that a {@code </p>} with no open {@code p} creates.
     *
     * <p>An element with no opening tag (that {@code p}, or a {@code tbody}, {@code tr} or {@code colgroup} a table
     * part implies) has {@code openerStart} and {@code openerEnd} 0: WordPress treats the HTML's start as its opening
     * tag.
     */
    record Result(Outcome outcome, int openerStart, int openerEnd, int closerStart, boolean firstTagIsStrayP) {}

    private static final Result STOPPED = new Result(Outcome.STOPPED, -1, -1, -1, false);

    // namespaces
    private static final int HTML = 0;
    private static final int SVG = 1;
    private static final int MATHML = 2;

    // insertion modes
    private static final int IN_BODY = 0;
    private static final int IN_TABLE = 1;
    private static final int IN_CAPTION = 2;
    private static final int IN_COLUMN_GROUP = 3;
    private static final int IN_TABLE_BODY = 4;
    private static final int IN_ROW = 5;
    private static final int IN_CELL = 6;
    private static final int IN_TEMPLATE = 7;

    // element kinds, as bits
    private static final int SPECIAL = 1;
    /** A boundary of every scope ("has an element in scope"). */
    private static final int SCOPE = 1 << 1;
    /** Also a boundary of list item scope. */
    private static final int LIST_SCOPE = 1 << 2;
    /** Also a boundary of button scope. */
    private static final int BUTTON_SCOPE = 1 << 3;

    private static final int HEADING = 1 << 4;
    /** Popped by "generate implied end tags". */
    private static final int IMPLIED_END = 1 << 5;
    /** Special, but passed over when an {@code li}, {@code dd} or {@code dt} start tag looks for one to close. */
    private static final int NOT_LIST_STOP = 1 << 6;
    /** A boundary of table scope. */
    private static final int TABLE_SCOPE = 1 << 7;
    /** Sets the insertion mode when "reset the insertion mode appropriately" reaches it. */
    private static final int MODE = 1 << 8;

    private static final Map<String, Integer> KINDS = kinds();

    /** Start tags that leave foreign content: the current node becomes an HTML element or an integration point. */
    private static final Set<String> BREAKOUT = Set.of(
            "b",
            "big",
            "blockquote",
            "body",
            "br",
            "center",
            "code",
            "dd",
            "div",
            "dl",
            "dt",
            "em",
            "embed",
            "h1",
            "h2",
            "h3",
            "h4",
            "h5",
            "h6",
            "head",
            "hr",
            "i",
            "img",
            "li",
            "listing",
            "menu",
            "meta",
            "nobr",
            "ol",
            "p",
            "pre",
            "ruby",
            "s",
            "small",
            "span",
            "strong",
            "strike",
            "sub",
            "sup",
            "table",
            "tt",
            "u",
            "ul",
            "var");

    private final String doc;
    private final String targetName;
    private final Scanner scanner;

    private Element[] stack = new Element[16];
    private int size;
    /** The topmost open HTML element of each name; each element links to the next one of its name below it. */
    private final Map<String, Element> topmostByName = new HashMap<>();
    /** The same for SVG and MathML elements, by lower-case name. */
    private final Map<String, Element> topmostForeignByName = new HashMap<>();

    private int templates;
    private int mode = IN_BODY;
    private int[] templateModes = new int[4];
    private int templateModeCount;

    private Element formPointer;

    /** The list of active formatting elements, oldest first; removed entries are dropped from the end lazily. */
    private final List<Entry> formatting = new ArrayList<>();
    /** The newest entry of each name; each entry links to the previous one of its name. */
    private final Map<String, Entry> newestEntryByName = new HashMap<>();
    /** The markers in the list, newest last. */
    private final List<Entry> markers = new ArrayList<>();

    private int entries;

    private Element target;
    /** Whether a start tag or a {@code </p>} that creates a p has been read. */
    private boolean firstTagSeen;

    private boolean firstTagIsStrayP;
    /** The element sought is the p that the current {@code </p>} creates. */
    private boolean strayPSought;

    private int openerStart = -1;
    private int openerEnd = -1;
    /** The stack's size when the element sought was pushed: WordPress's depth for it. */
    private int targetDepth;
    /** The stack fell below {@link #targetDepth}. */
    private boolean targetPopped;
    /**
     * The element whose pop took the stack below {@link #targetDepth}: the element sought, unless an {@code a} was
     * taken out of the middle of the stack below it.
     */
    private Element closedBy;

    /** The current start tag was ignored: it makes no element. */
    private boolean ignored;
    /** The current {@code </br>} is read as a {@code <br>} start tag. */
    private boolean brStart;
    /** The current text is dropped. */
    private boolean textDropped;
    /** Counts the pushes and pops, and the elements a stray {@code </p>} creates. */
    private int changes;

    private FragmentWalk(String doc, String targetName) {
        this.doc = doc;
        this.targetName = targetName;
        this.scanner = new Scanner(doc);
    }

    /**
     * Walks {@code html} to the first opening tag named {@code tagName} (ASCII case-insensitive) and on to the token
     * that closes that element.
     */
    static Result find(String html, String tagName) {
        return new FragmentWalk(html, Ascii.lower(tagName).replace('\u0000', '�')).walk();
    }

    private Result walk() {
        push("html", HTML, KINDS.get("html"), false, false);
        int at = 0;
        while (readToken(at) == Scanner.FOUND) {
            at = scanner.tokenEnd;
            int changesBefore = changes;
            boolean poppedBefore = targetPopped;
            if (!step()) {
                return STOPPED;
            }
            if (strayPSought) {
                return new Result(Outcome.CLOSED, 0, 0, scanner.tokenStart, firstTagIsStrayP);
            }
            if (targetPopped && visited(changesBefore)) {
                if (!targetName.equals(closedBy.name)) {
                    // WordPress's depth ended on another element: it keeps the HTML
                    return STOPPED;
                }
                // an end tag of the name closed it; one read after an ignored token closed it is another element's
                boolean own = !poppedBefore
                        && scanner.type == TokenType.TAG
                        && scanner.closer
                        && targetName.equals(tagName());
                return own
                        ? new Result(Outcome.CLOSED, openerStart, openerEnd, scanner.tokenStart, firstTagIsStrayP)
                        : new Result(Outcome.IMPLIED, openerStart, openerEnd, -1, firstTagIsStrayP);
            }
        }
        // the end of the input, or a last token that runs past it: every open element is closed implicitly, the stack
        // falling below the element's depth when the element now at that depth is popped
        if (target == null) {
            return new Result(Outcome.NOT_FOUND, -1, -1, -1, firstTagIsStrayP);
        }
        Element last = targetPopped ? closedBy : stack[targetDepth - 1];
        return targetName.equals(last.name)
                ? new Result(Outcome.IMPLIED, openerStart, openerEnd, -1, firstTagIsStrayP)
                : STOPPED;
    }

    /**
     * Whether WordPress's processor stops on the token just read. It passes over a token the tree builder ignores, so a
     * target closed by an ignored token is noticed at the next token it stops on.
     */
    private boolean visited(int changesBefore) {
        return switch (scanner.type) {
            case TAG -> !scanner.closer || brStart ? !ignored : changes != changesBefore;
            case TEXT -> !textDropped;
            case DOCTYPE -> false;
            default -> true;
        };
    }

    /** Reads the token at {@code at} in the namespace the current node gives. */
    private int readToken(int at) {
        Element current = current();
        scanner.foreignContent = current.ns != HTML && !current.htmlIntegration && !current.mathTextIntegration;
        return scanner.scan(at);
    }

    /** One token; false when the walk stops. */
    private boolean step() {
        return switch (scanner.type) {
            case TEXT -> text();
            case TAG -> tag();
            // comments, doctypes, processing instructions, CDATA sections and the other bogus comments change no
            // element
            default -> true;
        };
    }

    private boolean tag() {
        String name = tagName();
        ignored = false;
        brStart = false;
        boolean ok = scanner.closer ? endTag(name) : startTag(name);
        boolean start = !scanner.closer || brStart;
        if (start && !ignored) {
            firstTagSeen = true;
        }
        // a void or raw-text element of the name is found but never left open: WordPress keeps the HTML; an ignored
        // start tag is not an element, and the search goes on
        return ok && (!start || ignored || target != null || !targetName.equals(name));
    }

    private String tagName() {
        return Ascii.lower(doc.substring(scanner.nameStart, scanner.nameStart + scanner.nameLength))
                .replace('\u0000', '�');
    }

    // ---- the tree construction dispatcher

    private boolean text() {
        textDropped = false;
        Element current = current();
        if (current.ns != HTML && !current.htmlIntegration && !current.mathTextIntegration) {
            // text in foreign content changes no element
            return true;
        }
        return switch (mode) {
            case IN_TABLE, IN_TABLE_BODY, IN_ROW -> tableText();
            case IN_COLUMN_GROUP -> columnGroupText();
            default -> bodyText();
        };
    }

    private boolean startTag(String name) {
        Element current = current();
        boolean htmlRules = current.ns == HTML
                || (current.mathTextIntegration && !"mglyph".equals(name) && !"malignmark".equals(name))
                || (current.ns == MATHML && "annotation-xml".equals(current.name) && "svg".equals(name))
                || current.htmlIntegration;
        return htmlRules ? modeStart(name) : foreignStart(name);
    }

    private boolean endTag(String name) {
        return current().ns == HTML ? modeEnd(name) : foreignEnd(name);
    }

    private boolean modeStart(String name) {
        return switch (mode) {
            case IN_TABLE -> tableStart(name);
            case IN_CAPTION -> captionStart(name);
            case IN_COLUMN_GROUP -> columnGroupStart(name);
            case IN_TABLE_BODY -> tableBodyStart(name);
            case IN_ROW -> rowStart(name);
            case IN_CELL -> cellStart(name);
            case IN_TEMPLATE -> templateModeStart(name);
            default -> bodyStart(name);
        };
    }

    private boolean modeEnd(String name) {
        return switch (mode) {
            case IN_TABLE -> tableEnd(name);
            case IN_CAPTION -> captionEnd(name);
            case IN_COLUMN_GROUP -> columnGroupEnd(name);
            case IN_TABLE_BODY -> tableBodyEnd(name);
            case IN_ROW -> rowEnd(name);
            case IN_CELL -> cellEnd(name);
            case IN_TEMPLATE -> templateModeEnd(name);
            default -> bodyEnd(name);
        };
    }

    private boolean ignore() {
        ignored = true;
        return true;
    }

    // ---- in body

    private boolean bodyText() {
        for (int i = scanner.textStart; i < scanner.textEnd; i++) {
            if (doc.charAt(i) != '\u0000') {
                return reconstructionNotNeeded();
            }
        }
        // a text of NUL characters only is dropped
        textDropped = true;
        return true;
    }

    private boolean bodyStart(String name) {
        if (scanner.special != SpecialElements.NONE) {
            return rawTextElement(name);
        }
        switch (name) {
            case "html",
                    "body",
                    "frameset",
                    "frame",
                    "head",
                    "caption",
                    "col",
                    "colgroup",
                    "tbody",
                    "td",
                    "tfoot",
                    "th",
                    "thead",
                    "tr" -> {
                // ignored in body: no element
                return ignore();
            }
            case "base", "basefont", "bgsound", "link", "meta", "param", "source", "track" -> {
                return true;
            }
            case "template" -> {
                return templateStart();
            }
            case "address",
                    "article",
                    "aside",
                    "blockquote",
                    "center",
                    "details",
                    "dialog",
                    "dir",
                    "div",
                    "dl",
                    "fieldset",
                    "figcaption",
                    "figure",
                    "footer",
                    "header",
                    "hgroup",
                    "main",
                    "menu",
                    "nav",
                    "ol",
                    "p",
                    "search",
                    "section",
                    "summary",
                    "ul",
                    "pre",
                    "listing" -> {
                closePInButtonScope();
                insert(name);
                return true;
            }
            case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                closePInButtonScope();
                if ((current().kind & HEADING) != 0) {
                    pop();
                }
                insert(name);
                return true;
            }
            case "form" -> {
                if (formPointer != null && templates == 0) {
                    return ignore();
                }
                closePInButtonScope();
                Element form = insert(name);
                if (templates == 0) {
                    formPointer = form;
                }
                return true;
            }
            case "li", "dd", "dt" -> {
                Element stop = stack[current().listStopAt];
                if ("li".equals(name) ? "li".equals(stop.name) : "dd".equals(stop.name) || "dt".equals(stop.name)) {
                    generateImpliedEndTags(stop.name);
                    popThrough(stop);
                }
                closePInButtonScope();
                insert(name);
                return true;
            }
            case "plaintext" -> {
                // WordPress stops: its tokenizer cannot switch to the plaintext state
                return false;
            }
            case "button" -> {
                Element open = topmostByName.get("button");
                if (inScope(open)) {
                    generateImpliedEndTags(null);
                    popThrough(open);
                }
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                return true;
            }
            case "a" -> {
                Entry earlier = newestEntry("a");
                if (earlier != null) {
                    if (!adoptionAgency("a")) {
                        return false;
                    }
                    if (!earlier.removed) {
                        removeEntry(earlier);
                    }
                    if (earlier.element.open) {
                        removeFromStack(earlier.element);
                    }
                }
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                addFormatting(insert(name));
                return true;
            }
            case "b", "big", "code", "em", "font", "i", "s", "small", "strike", "strong", "tt", "u" -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                addFormatting(insert(name));
                return true;
            }
            case "nobr" -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                if (inScope(topmostByName.get("nobr"))) {
                    if (!adoptionAgency(name) || !reconstructionNotNeeded()) {
                        return false;
                    }
                }
                addFormatting(insert(name));
                return true;
            }
            case "applet", "marquee", "object" -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                addMarker();
                return true;
            }
            case "table" -> {
                closePInButtonScope();
                insert(name);
                mode = IN_TABLE;
                return true;
            }
            case "area", "br", "embed", "img", "image", "keygen", "wbr" -> {
                // void: inserted and popped at once
                return reconstructionNotNeeded();
            }
            case "input" -> {
                Element select = topmostByName.get("select");
                if (inScope(select)) {
                    popThrough(select);
                }
                return reconstructionNotNeeded();
            }
            case "hr" -> {
                closePInButtonScope();
                if (inScope(topmostByName.get("select"))) {
                    generateImpliedEndTags(null);
                }
                return true;
            }
            case "select" -> {
                Element select = topmostByName.get("select");
                if (inScope(select)) {
                    popThrough(select);
                    return ignore();
                }
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                return true;
            }
            case "option", "optgroup" -> {
                if (inScope(topmostByName.get("select"))) {
                    generateImpliedEndTags("option".equals(name) ? "optgroup" : null);
                } else if (current().ns == HTML && "option".equals(current().name)) {
                    pop();
                }
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                return true;
            }
            case "rb", "rtc" -> {
                if (inScope(topmostByName.get("ruby"))) {
                    generateImpliedEndTags(null);
                }
                insert(name);
                return true;
            }
            case "rp", "rt" -> {
                if (inScope(topmostByName.get("ruby"))) {
                    generateImpliedEndTags("rtc");
                }
                insert(name);
                return true;
            }
            case "svg", "math" -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insertForeign(name, "svg".equals(name) ? SVG : MATHML);
                return true;
            }
            default -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                return true;
            }
        }
    }

    /** An element the tag processor reads whole, opener through closer: pushed and popped in one token. */
    private boolean rawTextElement(String name) {
        if ("xmp".equals(name)) {
            closePInButtonScope();
            return reconstructionNotNeeded();
        }
        return true;
    }

    private boolean bodyEnd(String name) {
        switch (name) {
            case "body", "html" -> {
                // a fragment has no body element in scope
                return true;
            }
            case "address",
                    "article",
                    "aside",
                    "blockquote",
                    "button",
                    "center",
                    "details",
                    "dialog",
                    "dir",
                    "div",
                    "dl",
                    "fieldset",
                    "figcaption",
                    "figure",
                    "footer",
                    "header",
                    "hgroup",
                    "listing",
                    "main",
                    "menu",
                    "nav",
                    "ol",
                    "pre",
                    "search",
                    "section",
                    "summary",
                    "ul" -> {
                Element open = topmostByName.get(name);
                if (inScope(open)) {
                    generateImpliedEndTags(null);
                    popThrough(open);
                }
                return true;
            }
            case "form" -> {
                if (templates > 0) {
                    Element form = topmostByName.get("form");
                    if (inScope(form)) {
                        generateImpliedEndTags(null);
                        popThrough(form);
                    }
                    return true;
                }
                Element form = formPointer;
                formPointer = null;
                if (form == null || !inScope(form)) {
                    return true;
                }
                generateImpliedEndTags(null);
                if (current() != form) {
                    // WordPress stops rather than take the form out of the middle of the stack
                    return false;
                }
                pop();
                return true;
            }
            case "p" -> {
                Element open = topmostByName.get("p");
                if (open != null && open.index >= current().buttonScopeAt) {
                    generateImpliedEndTags("p");
                    popThrough(open);
                } else {
                    // a p is inserted and closed at once: an element with no opening tag
                    if (!firstTagSeen) {
                        firstTagIsStrayP = true;
                    }
                    firstTagSeen = true;
                    changes++;
                    strayPSought = target == null && "p".equals(targetName);
                }
                return true;
            }
            case "li" -> {
                Element open = topmostByName.get("li");
                if (open != null && open.index >= current().listScopeAt) {
                    generateImpliedEndTags("li");
                    popThrough(open);
                }
                return true;
            }
            case "dd", "dt" -> {
                Element open = topmostByName.get(name);
                if (inScope(open)) {
                    generateImpliedEndTags(name);
                    popThrough(open);
                }
                return true;
            }
            case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                int heading = current().headingAt;
                if (heading >= 0 && heading >= current().scopeAt) {
                    generateImpliedEndTags(null);
                    popThrough(stack[heading]);
                }
                return true;
            }
            case "a", "b", "big", "code", "em", "font", "i", "nobr", "s", "small", "strike", "strong", "tt", "u" -> {
                return adoptionAgency(name);
            }
            case "applet", "marquee", "object" -> {
                Element open = topmostByName.get(name);
                if (inScope(open)) {
                    generateImpliedEndTags(null);
                    popThrough(open);
                    clearFormattingToLastMarker();
                }
                return true;
            }
            case "br" -> {
                // read as a <br> start tag
                brStart = true;
                return reconstructionNotNeeded();
            }
            case "select" -> {
                Element select = topmostByName.get("select");
                if (inScope(select)) {
                    popThrough(select);
                }
                return true;
            }
            case "template" -> {
                return templateEnd();
            }
            default -> {
                // any other end tag: the nearest open element of the name, unless a special element comes first
                Element open = topmostByName.get(name);
                if (open != null && open.index >= current().specialAt) {
                    generateImpliedEndTags(name);
                    popThrough(open);
                }
                return true;
            }
        }
    }

    /**
     * The adoption agency for {@code subject}, as far as WordPress runs it: an entry whose element is no longer open is
     * dropped, an element out of scope is left alone, and the formatting element is closed with everything above it
     * when no special element is open inside it. A stray end tag and a furthest block stop the walk.
     */
    private boolean adoptionAgency(String subject) {
        Element current = current();
        if (current.name.equals(subject) && current.entry == null) {
            pop();
            return true;
        }
        Entry entry = newestEntry(subject);
        if (entry == null) {
            // a stray end tag of a formatting element: WordPress stops
            return false;
        }
        Element element = entry.element;
        if (!element.open) {
            removeEntry(entry);
            return true;
        }
        if (!inScope(element)) {
            return true;
        }
        if (current.specialAt > element.index) {
            // a furthest block: WordPress stops
            return false;
        }
        popThrough(element);
        removeEntry(entry);
        return true;
    }

    // ---- template

    private boolean templateStart() {
        insert("template");
        addMarker();
        mode = IN_TEMPLATE;
        if (templateModeCount == templateModes.length) {
            templateModes = Arrays.copyOf(templateModes, templateModeCount * 2);
        }
        templateModes[templateModeCount++] = IN_TEMPLATE;
        return true;
    }

    private boolean templateEnd() {
        if (templates == 0) {
            return true;
        }
        // "generate all implied end tags thoroughly" pops nothing that popping through the template leaves
        popThrough(topmostByName.get("template"));
        clearFormattingToLastMarker();
        templateModeCount--;
        resetInsertionMode();
        return true;
    }

    private boolean templateModeStart(String name) {
        switch (name) {
            case "base", "basefont", "bgsound", "link", "meta", "noframes", "script", "style", "title" -> {
                return true;
            }
            case "template" -> {
                return templateStart();
            }
            case "caption", "colgroup", "tbody", "tfoot", "thead" -> switchTemplateMode(IN_TABLE);
            case "col" -> switchTemplateMode(IN_COLUMN_GROUP);
            case "tr" -> switchTemplateMode(IN_TABLE_BODY);
            case "td", "th" -> switchTemplateMode(IN_ROW);
            default -> switchTemplateMode(IN_BODY);
        }
        return modeStart(name);
    }

    private boolean templateModeEnd(String name) {
        return switch (name) {
            case "template" -> templateEnd();
            case "br" -> {
                // WordPress reads </br> as a <br> start tag here too
                switchTemplateMode(IN_BODY);
                yield bodyEnd(name);
            }
            default -> true;
        };
    }

    private void switchTemplateMode(int to) {
        templateModes[templateModeCount - 1] = to;
        mode = to;
    }

    // ---- tables

    /** Text in a table: whitespace stays in the table; anything else would be moved out of it, and WordPress stops. */
    private boolean tableText() {
        Element current = current();
        if (current.ns != HTML || !tablePartHoldingText(current.name)) {
            return false;
        }
        String text = HtmlDecoder.decodeText(doc.substring(scanner.textStart, scanner.textEnd));
        return whitespaceOrNul(text, 0) || (targetPopped && leadingWhitespace(text) > 0);
    }

    /**
     * The length of the whitespace that starts {@code text} after its leading NUL characters. WordPress reads that
     * whitespace as a text of its own, so a target an ignored token closed is noticed there, before the rest stops the
     * walk.
     */
    private static int leadingWhitespace(String text) {
        int i = 0;
        while (i < text.length() && text.charAt(i) == '\u0000') {
            i++;
        }
        int start = i;
        while (i < text.length() && Ascii.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i - start;
    }

    private static boolean tablePartHoldingText(String name) {
        return switch (name) {
            case "table", "tbody", "template", "tfoot", "thead", "tr" -> true;
            default -> false;
        };
    }

    private static boolean whitespaceOrNul(String text, int from) {
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\u0000' && !Ascii.isWhitespace(c)) {
                return false;
            }
        }
        return true;
    }

    private boolean tableStart(String name) {
        switch (name) {
            case "caption" -> {
                clearStackBackTo(IN_TABLE);
                addMarker();
                insert(name);
                mode = IN_CAPTION;
                return true;
            }
            case "colgroup" -> {
                clearStackBackTo(IN_TABLE);
                insert(name);
                mode = IN_COLUMN_GROUP;
                return true;
            }
            case "col" -> {
                clearStackBackTo(IN_TABLE);
                insertImplied("colgroup");
                mode = IN_COLUMN_GROUP;
                return modeStart(name);
            }
            case "tbody", "tfoot", "thead" -> {
                clearStackBackTo(IN_TABLE);
                insert(name);
                mode = IN_TABLE_BODY;
                return true;
            }
            case "td", "th", "tr" -> {
                clearStackBackTo(IN_TABLE);
                insertImplied("tbody");
                mode = IN_TABLE_BODY;
                return modeStart(name);
            }
            case "table" -> {
                Element table = topmostByName.get("table");
                if (!inTableScope(table)) {
                    return ignore();
                }
                popThrough(table);
                resetInsertionMode();
                return modeStart(name);
            }
            case "style", "script" -> {
                return true;
            }
            case "template" -> {
                return templateStart();
            }
            case "input" -> {
                // a hidden input stays in the table; any other would be moved out of it
                return "hidden".equals(Ascii.lower(attribute("type")));
            }
            case "form" -> {
                if (templates > 0 || formPointer != null) {
                    return ignore();
                }
                formPointer = insert(name);
                pop();
                return true;
            }
            default -> {
                // moved out of the table (foster parenting): WordPress stops
                return false;
            }
        }
    }

    private boolean tableEnd(String name) {
        switch (name) {
            case "table" -> {
                Element table = topmostByName.get("table");
                if (inTableScope(table)) {
                    popThrough(table);
                    resetInsertionMode();
                }
                return true;
            }
            case "body", "caption", "col", "colgroup", "html", "tbody", "td", "tfoot", "th", "thead", "tr" -> {
                return true;
            }
            case "template" -> {
                return templateEnd();
            }
            default -> {
                // moved out of the table (foster parenting): WordPress stops
                return false;
            }
        }
    }

    private boolean captionStart(String name) {
        return switch (name) {
            case "caption", "col", "colgroup", "tbody", "td", "tfoot", "th", "thead", "tr" ->
                closeCaption() ? modeStart(name) : ignore();
            default -> bodyStart(name);
        };
    }

    private boolean captionEnd(String name) {
        return switch (name) {
            case "caption" -> {
                closeCaption();
                yield true;
            }
            case "table" -> closeCaption() ? modeEnd(name) : true;
            case "body", "col", "colgroup", "html", "tbody", "td", "tfoot", "th", "thead", "tr" -> true;
            default -> bodyEnd(name);
        };
    }

    private boolean closeCaption() {
        Element caption = topmostByName.get("caption");
        if (!inTableScope(caption)) {
            return false;
        }
        generateImpliedEndTags(null);
        popThrough(caption);
        clearFormattingToLastMarker();
        mode = IN_TABLE;
        return true;
    }

    private boolean columnGroupText() {
        String text = HtmlDecoder.decodeText(doc.substring(scanner.textStart, scanner.textEnd));
        int i = 0;
        while (i < text.length() && Ascii.isWhitespace(text.charAt(i))) {
            i++;
        }
        if (i == text.length() || (targetPopped && leadingWhitespace(text) > 0) || !closeColumnGroup()) {
            // whitespace stays; anything else is ignored when the column group is a template's
            return true;
        }
        // the rest is read as text in the table
        return whitespaceOrNul(text, i);
    }

    private boolean columnGroupStart(String name) {
        switch (name) {
            case "html" -> {
                return ignore();
            }
            case "col" -> {
                // void
                return true;
            }
            case "template" -> {
                return templateStart();
            }
            default -> {
                return closeColumnGroup() ? modeStart(name) : ignore();
            }
        }
    }

    private boolean columnGroupEnd(String name) {
        return switch (name) {
            case "colgroup" -> {
                closeColumnGroup();
                yield true;
            }
            case "col" -> true;
            case "template" -> templateEnd();
            default -> closeColumnGroup() ? modeEnd(name) : true;
        };
    }

    /** Pops the current node when it is a {@code colgroup}, back to the table; false when it is not. */
    private boolean closeColumnGroup() {
        Element current = current();
        if (current.ns != HTML || !"colgroup".equals(current.name)) {
            return false;
        }
        pop();
        mode = IN_TABLE;
        return true;
    }

    private boolean tableBodyStart(String name) {
        switch (name) {
            case "tr" -> {
                clearStackBackTo(IN_TABLE_BODY);
                insert(name);
                mode = IN_ROW;
                return true;
            }
            case "th", "td" -> {
                clearStackBackTo(IN_TABLE_BODY);
                insertImplied("tr");
                mode = IN_ROW;
                return modeStart(name);
            }
            case "caption", "col", "colgroup", "tbody", "tfoot", "thead" -> {
                return closeTableBody() ? modeStart(name) : ignore();
            }
            default -> {
                return tableStart(name);
            }
        }
    }

    private boolean tableBodyEnd(String name) {
        switch (name) {
            case "tbody", "tfoot", "thead" -> {
                if (inTableScope(topmostByName.get(name))) {
                    clearStackBackTo(IN_TABLE_BODY);
                    pop();
                    mode = IN_TABLE;
                }
                return true;
            }
            case "table" -> {
                return closeTableBody() ? modeEnd(name) : true;
            }
            case "body", "caption", "col", "colgroup", "html", "td", "th", "tr" -> {
                return true;
            }
            default -> {
                return tableEnd(name);
            }
        }
    }

    private boolean closeTableBody() {
        if (!inTableScope(topmostByName.get("tbody"))
                && !inTableScope(topmostByName.get("thead"))
                && !inTableScope(topmostByName.get("tfoot"))) {
            return false;
        }
        clearStackBackTo(IN_TABLE_BODY);
        pop();
        mode = IN_TABLE;
        return true;
    }

    private boolean rowStart(String name) {
        switch (name) {
            case "th", "td" -> {
                clearStackBackTo(IN_ROW);
                insert(name);
                mode = IN_CELL;
                addMarker();
                return true;
            }
            case "caption", "col", "colgroup", "tbody", "tfoot", "thead", "tr" -> {
                return closeRow() ? modeStart(name) : ignore();
            }
            default -> {
                return tableStart(name);
            }
        }
    }

    private boolean rowEnd(String name) {
        switch (name) {
            case "tr" -> {
                closeRow();
                return true;
            }
            case "table" -> {
                return closeRow() ? modeEnd(name) : true;
            }
            case "tbody", "tfoot", "thead" -> {
                if (!inTableScope(topmostByName.get(name))) {
                    return true;
                }
                return closeRow() ? modeEnd(name) : true;
            }
            case "body", "caption", "col", "colgroup", "html", "td", "th" -> {
                return true;
            }
            default -> {
                return tableEnd(name);
            }
        }
    }

    private boolean closeRow() {
        if (!inTableScope(topmostByName.get("tr"))) {
            return false;
        }
        clearStackBackTo(IN_ROW);
        pop();
        mode = IN_TABLE_BODY;
        return true;
    }

    private boolean cellStart(String name) {
        return switch (name) {
            case "caption", "col", "colgroup", "tbody", "td", "tfoot", "th", "thead", "tr" ->
                closeCell() ? modeStart(name) : ignore();
            default -> bodyStart(name);
        };
    }

    private boolean cellEnd(String name) {
        switch (name) {
            case "td", "th" -> {
                Element cell = topmostByName.get(name);
                if (inTableScope(cell)) {
                    generateImpliedEndTags(null);
                    popThrough(cell);
                    clearFormattingToLastMarker();
                    mode = IN_ROW;
                }
                return true;
            }
            case "body", "caption", "col", "colgroup", "html" -> {
                return true;
            }
            case "table", "tbody", "tfoot", "thead", "tr" -> {
                if (!inTableScope(topmostByName.get(name))) {
                    return true;
                }
                return closeCell() ? modeEnd(name) : true;
            }
            default -> {
                return bodyEnd(name);
            }
        }
    }

    private boolean closeCell() {
        Element td = topmostByName.get("td");
        Element th = topmostByName.get("th");
        // a table bounds table scope, so at most one cell is in it
        Element cell = inTableScope(td) ? td : th;
        if (!inTableScope(cell)) {
            return false;
        }
        generateImpliedEndTags(null);
        popThrough(cell);
        clearFormattingToLastMarker();
        mode = IN_ROW;
        return true;
    }

    /** Pops to the table ({@link #IN_TABLE}), table body ({@link #IN_TABLE_BODY}) or row ({@link #IN_ROW}) context. */
    private void clearStackBackTo(int context) {
        while (!isContext(current(), context)) {
            pop();
        }
    }

    private static boolean isContext(Element element, int context) {
        if (element.ns != HTML) {
            return false;
        }
        return switch (element.name) {
            case "html", "template" -> true;
            case "table" -> context == IN_TABLE;
            case "tbody", "tfoot", "thead" -> context == IN_TABLE_BODY;
            case "tr" -> context == IN_ROW;
            default -> false;
        };
    }

    /** "Reset the insertion mode appropriately", from the nearest mode-setting element. */
    private void resetInsertionMode() {
        Element node = stack[current().modeAt];
        mode = switch (node.name) {
            case "td", "th" -> IN_CELL;
            case "tr" -> IN_ROW;
            case "tbody", "thead", "tfoot" -> IN_TABLE_BODY;
            case "caption" -> IN_CAPTION;
            case "colgroup" -> IN_COLUMN_GROUP;
            case "table" -> IN_TABLE;
            case "template" -> templateModes[templateModeCount - 1];
            default -> IN_BODY;
        };
    }

    private boolean inTableScope(Element element) {
        return element != null && element.open && element.index >= current().tableScopeAt;
    }

    /** The decoded value of an attribute of the current opening tag; "" when absent or without a value. */
    private String attribute(String name) {
        AttributeToken attribute = scanner.attributes.get(name);
        if (attribute == null || attribute.isBoolean()) {
            return "";
        }
        return HtmlDecoder.decodeAttribute(
                doc.substring(attribute.valueStart(), attribute.valueStart() + attribute.valueLength()));
    }

    // ---- foreign content

    private boolean foreignStart(String name) {
        if (BREAKOUT.contains(name)
                || ("font".equals(name)
                        && (scanner.attributes.containsKey("color")
                                || scanner.attributes.containsKey("face")
                                || scanner.attributes.containsKey("size")))) {
            popToHtmlContent();
            return modeStart(name);
        }
        insertForeign(name, current().ns);
        return true;
    }

    private boolean foreignEnd(String name) {
        if ("br".equals(name) || "p".equals(name)) {
            popToHtmlContent();
            return modeEnd(name);
        }
        // the nearest SVG or MathML element of the name above the nearest HTML element closes; else the HTML rules
        Element open = topmostForeignByName.get(name);
        if (open != null && open.index > current().htmlAt) {
            popThrough(open);
            return true;
        }
        return modeEnd(name);
    }

    private void popToHtmlContent() {
        while (current().ns != HTML && !current().htmlIntegration && !current().mathTextIntegration) {
            pop();
        }
    }

    private void insertForeign(String name, int ns) {
        boolean htmlIntegration;
        boolean mathTextIntegration = false;
        if (ns == SVG) {
            htmlIntegration = "foreignobject".equals(name) || "desc".equals(name) || "title".equals(name);
        } else {
            mathTextIntegration = switch (name) {
                case "mi", "mo", "mn", "ms", "mtext" -> true;
                default -> false;
            };
            String encoding = "annotation-xml".equals(name) ? Ascii.lower(attribute("encoding")) : "";
            htmlIntegration = "text/html".equals(encoding) || "application/xhtml+xml".equals(encoding);
        }
        boolean special = htmlIntegration || mathTextIntegration || (ns == MATHML && "annotation-xml".equals(name));
        if (scanner.selfClosing) {
            // inserted and popped at once
            return;
        }
        Element element = push(name, ns, special ? SPECIAL | SCOPE : 0, htmlIntegration, mathTextIntegration);
        found(element, scanner.tokenStart, scanner.tokenEnd);
    }

    // ---- the stack of open elements

    private static final class Element {
        final String name;
        final int ns;
        final int kind;
        final boolean htmlIntegration;
        final boolean mathTextIntegration;
        int index;
        Element sameNameBelow;
        /** The index of the nearest element at or below this one that is special. */
        int specialAt;
        /** The same for a special element other than address, div and p. */
        int listStopAt;
        /** The same for a boundary of the default scope, list item scope and button scope. */
        int scopeAt;

        int listScopeAt;
        int buttonScopeAt;
        int tableScopeAt;
        /** The same for an element that sets the insertion mode, and for an HTML element. */
        int modeAt;

        int htmlAt;
        /** The index of the nearest heading at or below this one, or -1. */
        int headingAt;

        boolean open;
        /** Its entry in the list of active formatting elements while it is there. */
        Entry entry;

        Element(String name, int ns, int kind, boolean htmlIntegration, boolean mathTextIntegration) {
            this.name = name;
            this.ns = ns;
            this.kind = kind;
            this.htmlIntegration = htmlIntegration;
            this.mathTextIntegration = mathTextIntegration;
        }
    }

    private Element current() {
        return stack[size - 1];
    }

    private Element insert(String name) {
        Element element = push(name, HTML, KINDS.getOrDefault(name, 0), false, false);
        found(element, scanner.tokenStart, scanner.tokenEnd);
        return element;
    }

    /** An element the parser creates with no tag of its own. */
    private void insertImplied(String name) {
        found(push(name, HTML, KINDS.get(name), false, false), 0, 0);
    }

    private void found(Element element, int start, int end) {
        if (target == null && targetName.equals(element.name)) {
            target = element;
            targetDepth = element.index + 1;
            openerStart = start;
            openerEnd = end;
        }
    }

    private Element push(String name, int ns, int kind, boolean htmlIntegration, boolean mathTextIntegration) {
        Element element = new Element(name, ns, kind, htmlIntegration, mathTextIntegration);
        if (size == stack.length) {
            stack = Arrays.copyOf(stack, size * 2);
        }
        stack[size] = element;
        index(size++);
        changes++;
        Map<String, Element> byName = ns == HTML ? topmostByName : topmostForeignByName;
        element.sameNameBelow = byName.put(name, element);
        element.open = true;
        if (ns == HTML && "template".equals(name)) {
            templates++;
        }
        return element;
    }

    /** Records where the element at {@code i} is and what lies nearest below it. */
    private void index(int i) {
        Element element = stack[i];
        element.index = i;
        Element below = i == 0 ? null : stack[i - 1];
        int kind = element.kind;
        element.specialAt = (kind & SPECIAL) != 0 ? i : below.specialAt;
        element.listStopAt = (kind & SPECIAL) != 0 && (kind & NOT_LIST_STOP) == 0 ? i : below.listStopAt;
        element.scopeAt = (kind & SCOPE) != 0 ? i : below.scopeAt;
        // WordPress's list item scope is also bounded by button
        element.listScopeAt = (kind & (SCOPE | LIST_SCOPE | BUTTON_SCOPE)) != 0 ? i : below.listScopeAt;
        element.buttonScopeAt = (kind & (SCOPE | BUTTON_SCOPE)) != 0 ? i : below.buttonScopeAt;
        element.tableScopeAt = (kind & TABLE_SCOPE) != 0 ? i : below.tableScopeAt;
        element.modeAt = (kind & MODE) != 0 ? i : below.modeAt;
        element.htmlAt = element.ns == HTML ? i : below.htmlAt;
        element.headingAt = (kind & HEADING) != 0 ? i : below == null ? -1 : below.headingAt;
    }

    private void pop() {
        Element element = stack[--size];
        stack[size] = null;
        changes++;
        closed(element);
        fellBelowTarget(element);
    }

    /**
     * WordPress follows the element sought by its depth: the walk ends at the first pop that takes the stack below it.
     * That is the element's own pop, unless an {@code a} was taken out of the middle of the stack below it; then it is
     * the pop of the element as many levels above it as there were such removals.
     */
    private void fellBelowTarget(Element element) {
        if (target != null && !targetPopped && size < targetDepth) {
            targetPopped = true;
            closedBy = element;
        }
    }

    private void closed(Element element) {
        element.open = false;
        Map<String, Element> byName = element.ns == HTML ? topmostByName : topmostForeignByName;
        if (element.sameNameBelow == null) {
            byName.remove(element.name);
        } else {
            byName.put(element.name, element.sameNameBelow);
        }
        if (element.ns == HTML && "template".equals(element.name)) {
            templates--;
        }
    }

    /** Pops up to and including {@code element}, which is open. */
    private void popThrough(Element element) {
        while (size > element.index) {
            pop();
        }
    }

    /**
     * Takes an open {@code a}, the topmost of its name, out of the middle of the stack, and rebuilds the records of the
     * elements above it. The element sought keeps its depth: when it is that {@code a} or above it, the element that
     * takes its place at that depth decides where the walk ends ({@link #fellBelowTarget}).
     */
    private void removeFromStack(Element element) {
        int at = element.index;
        System.arraycopy(stack, at + 1, stack, at, size - at - 1);
        stack[--size] = null;
        changes++;
        closed(element);
        for (int i = at; i < size; i++) {
            index(i);
        }
        fellBelowTarget(element);
    }

    /** Whether {@code element} is open with no boundary of the default scope above it. */
    private boolean inScope(Element element) {
        return element != null && element.open && element.index >= current().scopeAt;
    }

    private void closePInButtonScope() {
        Element p = topmostByName.get("p");
        if (p != null && p.index >= current().buttonScopeAt) {
            generateImpliedEndTags("p");
            popThrough(p);
        }
    }

    private void generateImpliedEndTags(String except) {
        while ((current().kind & IMPLIED_END) != 0 && !current().name.equals(except)) {
            pop();
        }
    }

    // ---- the list of active formatting elements

    private static final class Entry {
        /** Null for a marker. */
        final Element element;

        final int order;
        Entry sameNameBefore;
        boolean removed;

        Entry(Element element, int order) {
            this.element = element;
            this.order = order;
        }
    }

    private void addFormatting(Element element) {
        Entry entry = new Entry(element, entries++);
        entry.sameNameBefore = newestEntryByName.put(element.name, entry);
        element.entry = entry;
        formatting.add(entry);
    }

    private void addMarker() {
        Entry marker = new Entry(null, entries++);
        formatting.add(marker);
        markers.add(marker);
    }

    /** The newest entry named {@code name} after the last marker, or null. */
    private Entry newestEntry(String name) {
        Entry entry = newestEntryByName.get(name);
        while (entry != null && entry.removed) {
            entry = entry.sameNameBefore;
        }
        if (entry == null) {
            newestEntryByName.remove(name);
            return null;
        }
        newestEntryByName.put(name, entry);
        int lastMarker = markers.isEmpty() ? -1 : markers.get(markers.size() - 1).order;
        return entry.order > lastMarker ? entry : null;
    }

    private void removeEntry(Entry entry) {
        entry.removed = true;
        entry.element.entry = null;
        dropRemovedEntries();
    }

    private void dropRemovedEntries() {
        while (!formatting.isEmpty() && formatting.get(formatting.size() - 1).removed) {
            formatting.remove(formatting.size() - 1);
        }
    }

    private void clearFormattingToLastMarker() {
        while (!formatting.isEmpty()) {
            Entry entry = formatting.remove(formatting.size() - 1);
            if (entry.element == null) {
                markers.remove(markers.size() - 1);
                break;
            }
            if (!entry.removed) {
                entry.removed = true;
                entry.element.entry = null;
            }
        }
        dropRemovedEntries();
    }

    /**
     * "Reconstruct the active formatting elements": true when there is nothing to reopen. WordPress stops when an
     * element would have to be reopened, so false stops the walk.
     */
    private boolean reconstructionNotNeeded() {
        if (formatting.isEmpty()) {
            return true;
        }
        Entry last = formatting.get(formatting.size() - 1);
        return last.element == null || last.element.open;
    }

    // ---- element kinds (HTML elements; an SVG or MathML integration point is special and bounds every scope)

    private static Map<String, Integer> kinds() {
        Map<String, Integer> kinds = new HashMap<>();
        for (String name : List.of(
                "address",
                "applet",
                "area",
                "article",
                "aside",
                "base",
                "basefont",
                "bgsound",
                "blockquote",
                "body",
                "br",
                "button",
                "caption",
                "center",
                "col",
                "colgroup",
                "dd",
                "details",
                "dir",
                "div",
                "dl",
                "dt",
                "embed",
                "fieldset",
                "figcaption",
                "figure",
                "footer",
                "form",
                "frame",
                "frameset",
                "h1",
                "h2",
                "h3",
                "h4",
                "h5",
                "h6",
                "head",
                "header",
                "hgroup",
                "hr",
                "html",
                "iframe",
                "img",
                "input",
                "keygen",
                "li",
                "link",
                "listing",
                "main",
                "marquee",
                "menu",
                "meta",
                "nav",
                "noembed",
                "noframes",
                "noscript",
                "object",
                "ol",
                "p",
                "param",
                "plaintext",
                "pre",
                "script",
                "search",
                "section",
                "select",
                "source",
                "style",
                "summary",
                "table",
                "tbody",
                "td",
                "template",
                "textarea",
                "tfoot",
                "th",
                "thead",
                "title",
                "tr",
                "track",
                "ul",
                "wbr",
                "xmp")) {
            kinds.merge(name, SPECIAL, (a, b) -> a | b);
        }
        for (String name :
                List.of("applet", "caption", "html", "table", "td", "th", "marquee", "object", "select", "template")) {
            kinds.merge(name, SCOPE, (a, b) -> a | b);
        }
        kinds.merge("ol", LIST_SCOPE, (a, b) -> a | b);
        kinds.merge("ul", LIST_SCOPE, (a, b) -> a | b);
        kinds.merge("button", BUTTON_SCOPE, (a, b) -> a | b);
        for (String name : List.of("html", "table", "template")) {
            kinds.merge(name, TABLE_SCOPE, (a, b) -> a | b);
        }
        for (String name : List.of(
                "html", "table", "template", "caption", "colgroup", "tbody", "thead", "tfoot", "tr", "td", "th")) {
            kinds.merge(name, MODE, (a, b) -> a | b);
        }
        for (String name : List.of("h1", "h2", "h3", "h4", "h5", "h6")) {
            kinds.merge(name, HEADING, (a, b) -> a | b);
        }
        for (String name : List.of("dd", "dt", "li", "optgroup", "option", "p", "rb", "rp", "rt", "rtc")) {
            kinds.merge(name, IMPLIED_END, (a, b) -> a | b);
        }
        for (String name : List.of("address", "div", "p")) {
            kinds.merge(name, NOT_LIST_STOP, (a, b) -> a | b);
        }
        return Map.copyOf(kinds);
    }
}
