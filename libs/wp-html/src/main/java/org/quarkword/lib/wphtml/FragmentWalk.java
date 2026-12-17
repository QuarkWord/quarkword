package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The part of the HTML standard's tree building ("in body", in a fragment whose context is {@code body}) that tells
 * where one element ends, as WordPress's HTML processor reads it: the first opening tag with a given name, then the
 * token that takes that element off the stack of open elements.
 *
 * <p>The walk keeps the stack of open elements, the form element pointer and the list of active formatting elements.
 * Three outcomes come from it:
 *
 * <ul>
 *   <li>{@link Outcome#CLOSED}: an end tag of the element's own name took it off the stack;
 *   <li>{@link Outcome#IMPLIED}: something else did (a start tag, an ancestor's or another element's end tag, or the
 *       end of the input, an unfinished last token included);
 *   <li>{@link Outcome#STOPPED}: the walk met markup that WordPress's processor does not support, or markup this walk
 *       does not model, before the element was found or before it was closed. A token is one step: when a step stops,
 *       an element it closed on the way does not count.
 * </ul>
 *
 * <p>Markup WordPress stops on: {@code plaintext}; a formatting element that has to be reopened after it was closed
 * implicitly; a stray end tag of a formatting element; an end tag of a formatting element that has a special element
 * open inside it; a {@code </form>} whose form is not the current node.
 *
 * <p>Markup not modelled (the walk stops): tables and their parts, {@code select}, {@code option}, {@code optgroup},
 * {@code template}, foreign content ({@code svg}, {@code math}), {@code nobr}, and the end tag of a formatting element
 * that is no longer open or is out of scope. Their end tags are modelled where no such element can be open.
 *
 * <p>Every step costs constant time apart from the elements it pops: each open element records the nearest special
 * element, scope boundary and heading below it, and both the stack and the formatting list index their elements by
 * name, so no step scans the stack. The walk is linear in the input.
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
     * <p>That {@code p} has no opening tag. When it is the element sought, WordPress treats the HTML's start as its
     * opening tag: the outcome is {@link Outcome#CLOSED} with {@code openerStart} and {@code openerEnd} 0 and
     * {@code closerStart} at the {@code </p>}.
     */
    record Result(Outcome outcome, int openerStart, int openerEnd, int closerStart, boolean firstTagIsStrayP) {}

    private static final Result STOPPED = new Result(Outcome.STOPPED, -1, -1, -1, false);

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

    private static final Map<String, Integer> KINDS = kinds();

    /** The start tags ignored in body: no element. */
    private static final Set<String> IGNORED = Set.of("html", "body", "frameset", "frame", "head");

    private final String doc;
    private final String targetName;
    private final Scanner scanner;

    private Element[] stack = new Element[16];
    private int size;
    /** The topmost open element of each name; each element links to the next one of its name below it. */
    private final Map<String, Element> topmostByName = new HashMap<>();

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
    private boolean targetPopped;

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
        return new FragmentWalk(html, Ascii.lower(tagName).replace('\u0000', '\uFFFD')).walk();
    }

    private Result walk() {
        push("html");
        int at = 0;
        while (scanner.scan(at) == Scanner.FOUND) {
            at = scanner.tokenEnd;
            if (!step()) {
                return STOPPED;
            }
            if (strayPSought) {
                return new Result(Outcome.CLOSED, 0, 0, scanner.tokenStart, firstTagIsStrayP);
            }
            if (targetPopped) {
                boolean own = scanner.type == TokenType.TAG && scanner.closer && targetName.equals(tagName());
                return own
                        ? new Result(Outcome.CLOSED, openerStart, openerEnd, scanner.tokenStart, firstTagIsStrayP)
                        : new Result(Outcome.IMPLIED, openerStart, openerEnd, -1, firstTagIsStrayP);
            }
        }
        // the end of the input, or a last token that runs past it: every open element is closed implicitly
        return target == null
                ? new Result(Outcome.NOT_FOUND, -1, -1, -1, firstTagIsStrayP)
                : new Result(Outcome.IMPLIED, openerStart, openerEnd, -1, firstTagIsStrayP);
    }

    /** One token; false when the walk stops. */
    private boolean step() {
        return switch (scanner.type) {
            case TEXT -> text();
            case TAG -> tag();
            // comments, doctypes, processing instructions and the other bogus comments change no element
            default -> true;
        };
    }

    private boolean text() {
        for (int i = scanner.textStart; i < scanner.textEnd; i++) {
            if (doc.charAt(i) != '\u0000') {
                return reconstructionNotNeeded();
            }
        }
        // a text of NUL characters only is dropped
        return true;
    }

    private boolean tag() {
        String name = tagName();
        if (scanner.closer && !"br".equals(name)) {
            return endTag(name);
        }
        if (!IGNORED.contains(name)) {
            firstTagSeen = true;
        }
        boolean ok = scanner.closer ? reconstructionNotNeeded() : startTag(name);
        // a void or raw-text element of the name is found but never left open: WordPress keeps the HTML; an ignored
        // start tag is not an element, and the search goes on
        return ok && (target != null || !targetName.equals(name) || IGNORED.contains(name));
    }

    private String tagName() {
        return Ascii.lower(doc.substring(scanner.nameStart, scanner.nameStart + scanner.nameLength))
                .replace('\u0000', '\uFFFD');
    }

    // ---- start tags

    private boolean startTag(String name) {
        if (scanner.special != SpecialElements.NONE) {
            return rawTextElement(name);
        }
        switch (name) {
            case "html", "body", "frameset", "frame", "head" -> {
                // ignored in body: no element
                return true;
            }
            case "base", "basefont", "bgsound", "link", "meta", "param", "source", "track" -> {
                return true;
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
                if (formPointer == null) {
                    closePInButtonScope();
                    formPointer = insert(name);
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
                if (newestEntry("a") != null && !adoptionAgency("a")) {
                    return false;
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
            case "applet", "marquee", "object" -> {
                if (!reconstructionNotNeeded()) {
                    return false;
                }
                insert(name);
                addMarker();
                return true;
            }
            case "area", "br", "embed", "img", "image", "keygen", "wbr", "input" -> {
                // void: inserted and popped at once
                return reconstructionNotNeeded();
            }
            case "hr" -> {
                closePInButtonScope();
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
            case "table",
                    "caption",
                    "col",
                    "colgroup",
                    "tbody",
                    "td",
                    "tfoot",
                    "th",
                    "thead",
                    "tr",
                    "select",
                    "option",
                    "optgroup",
                    "template",
                    "svg",
                    "math",
                    "nobr" -> {
                return false;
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

    // ---- end tags

    private boolean endTag(String name) {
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
            case "a", "b", "big", "code", "em", "font", "i", "s", "small", "strike", "strong", "tt", "u" -> {
                return adoptionAgency(name);
            }
            case "nobr" -> {
                return false;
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
     * The adoption agency for {@code subject}, as far as WordPress runs it: the formatting element is closed with
     * everything above it when no special element is open inside it. Every other case stops the walk.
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
        if (!element.open || !inScope(element)) {
            return false;
        }
        if (current.specialAt > element.index) {
            // a furthest block: WordPress stops
            return false;
        }
        popThrough(element);
        removeEntry(entry);
        return true;
    }

    // ---- the stack of open elements

    private static final class Element {
        final String name;
        final int kind;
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
        /** The index of the nearest heading at or below this one, or -1. */
        int headingAt;

        boolean open;
        /** Its entry in the list of active formatting elements while it is there. */
        Entry entry;

        Element(String name, int kind) {
            this.name = name;
            this.kind = kind;
        }
    }

    private Element current() {
        return stack[size - 1];
    }

    private Element insert(String name) {
        Element element = push(name);
        if (target == null && targetName.equals(name)) {
            target = element;
            openerStart = scanner.tokenStart;
            openerEnd = scanner.tokenEnd;
        }
        return element;
    }

    private Element push(String name) {
        Element element = new Element(name, KINDS.getOrDefault(name, 0));
        int i = size;
        element.index = i;
        Element below = i == 0 ? null : stack[i - 1];
        int kind = element.kind;
        element.specialAt = (kind & SPECIAL) != 0 ? i : below.specialAt;
        element.listStopAt = (kind & SPECIAL) != 0 && (kind & NOT_LIST_STOP) == 0 ? i : below.listStopAt;
        element.scopeAt = (kind & SCOPE) != 0 ? i : below.scopeAt;
        element.listScopeAt = (kind & (SCOPE | LIST_SCOPE)) != 0 ? i : below.listScopeAt;
        element.buttonScopeAt = (kind & (SCOPE | BUTTON_SCOPE)) != 0 ? i : below.buttonScopeAt;
        element.headingAt = (kind & HEADING) != 0 ? i : below == null ? -1 : below.headingAt;
        element.sameNameBelow = topmostByName.put(name, element);
        element.open = true;
        if (size == stack.length) {
            stack = Arrays.copyOf(stack, size * 2);
        }
        stack[size++] = element;
        return element;
    }

    private void pop() {
        Element element = stack[--size];
        stack[size] = null;
        element.open = false;
        if (element.sameNameBelow == null) {
            topmostByName.remove(element.name);
        } else {
            topmostByName.put(element.name, element.sameNameBelow);
        }
        if (element == target) {
            targetPopped = true;
        }
    }

    /** Pops up to and including {@code element}, which is open. */
    private void popThrough(Element element) {
        while (size > element.index) {
            pop();
        }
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

    // ---- element kinds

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
        for (String name : List.of("applet", "caption", "html", "table", "td", "th", "marquee", "object", "template")) {
            kinds.merge(name, SCOPE, (a, b) -> a | b);
        }
        kinds.merge("ol", LIST_SCOPE, (a, b) -> a | b);
        kinds.merge("ul", LIST_SCOPE, (a, b) -> a | b);
        kinds.merge("button", BUTTON_SCOPE, (a, b) -> a | b);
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
