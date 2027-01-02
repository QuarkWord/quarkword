package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads one token of a document at a given offset, as WordPress's tag processor does. Every syntax character it looks
 * at is ASCII, so scanning UTF-16 code units gives WordPress's byte-level result. A scan is one forward pass over the
 * token. The fields describe the last token read; they are reset by every {@link #scan}.
 */
final class Scanner {

    /** {@link #scan} found a token. */
    static final int FOUND = 0;
    /** {@link #scan} was called at the end of the document. */
    static final int END = 1;
    /** The token at the offset runs past the end of the document. */
    static final int INCOMPLETE = 2;

    final Text doc;
    /**
     * Whether tokens are read as foreign content (inside SVG or MathML, outside an integration point): no element's
     * content is raw text there, and {@code <![CDATA[} opens a CDATA section that ends at {@code ]]>}. The tag
     * processor never sets it; the walk of {@link FragmentWalk} sets it before each token.
     */
    boolean foreignContent;

    TokenType type;
    CommentType commentType;
    int tokenStart;
    int tokenEnd;
    /** The tag name, or the target of a processing instruction or of a comment that looks like one. */
    int nameStart;

    int nameLength;
    /** The raw text of a non-tag token. */
    int textStart;

    int textEnd;
    boolean closer;
    boolean selfClosing;
    /** One of the {@link SpecialElements} kinds, for an opener. */
    int special;
    /** Where the opener of a special element ends and its closer starts. */
    int openerEnd;

    int closerStart;
    /** First occurrences, keyed by comparable name, in source order; openers only. */
    Map<String, AttributeToken> attributes = Map.of();
    /** The spans of later attributes whose comparable name was already seen; openers only. */
    List<HtmlSpan> duplicates = List.of();
    /** The comparable name of each of {@link #duplicates}, at the same index. */
    List<String> duplicateNames = List.of();

    private boolean recording;
    /** Attribute name starts from which reading a tag's attributes ends with a name running to the end. */
    private BitSet namesRunningOut;
    /** The name starts of the current remembering reading. */
    private int[] path = new int[8];

    private int pathSize;

    Scanner(Text doc) {
        this.doc = doc;
    }

    Scanner(String doc) {
        this(Text.of(doc));
    }

    /** Reads the token at {@code at}: {@link #FOUND}, {@link #END} or {@link #INCOMPLETE}. */
    int scan(int at) {
        reset(at);
        int len = doc.length();
        if (at >= len) {
            return END;
        }
        int k = nextTokenStart(at);
        if (k < 0) {
            if (doc.charAt(at) == '<' && at + 1 == len) {
                return INCOMPLETE;
            }
            return text(at, len);
        }
        if (k > at) {
            return text(at, k);
        }
        return markup(at) ? FOUND : INCOMPLETE;
    }

    /** Forgets the last token; the scanner then describes no token at {@code at}. */
    void reset(int at) {
        type = null;
        commentType = null;
        tokenStart = at;
        tokenEnd = at;
        nameStart = 0;
        nameLength = 0;
        textStart = 0;
        textEnd = 0;
        closer = false;
        selfClosing = false;
        special = SpecialElements.NONE;
        openerEnd = 0;
        closerStart = 0;
        attributes = Map.of();
        duplicates = List.of();
        duplicateNames = List.of();
        recording = false;
    }

    /** {@link #nextTokenStart}: no token starts before the end of the document. */
    private static final int NO_TOKEN_START = -1;

    /** The first {@code <} at or after {@code from} that starts a token: one followed by {@code !/?} or a letter. */
    private int nextTokenStart(int from) {
        int len = doc.length();
        int i = from;
        while (true) {
            int j = doc.indexOf('<', i);
            if (j < 0 || j + 1 >= len) {
                return NO_TOKEN_START;
            }
            char c = doc.charAt(j + 1);
            if (c == '!' || c == '/' || c == '?' || Ascii.isLetter(c)) {
                return j;
            }
            i = j + 1;
        }
    }

    private int text(int start, int end) {
        type = TokenType.TEXT;
        tokenEnd = end;
        textStart = start;
        textEnd = end;
        return FOUND;
    }

    /** The token at {@code k}, which is a token-starting {@code <}; false when it is incomplete. */
    private boolean markup(int k) {
        char c = doc.charAt(k + 1);
        return switch (c) {
            case '!' -> bang(k);
            case '/' -> slash(k);
            case '?' -> question(k);
            default -> tag(k, k + 1, false);
        };
    }

    private boolean bang(int k) {
        int len = doc.length();
        if (foreignContent && doc.startsWith("<![CDATA[", k)) {
            int close = doc.indexOf("]]>", k + 9);
            if (close < 0) {
                return false;
            }
            type = TokenType.CDATA_SECTION;
            tokenEnd = close + 3;
            textStart = k + 9;
            textEnd = close;
            return true;
        }
        if (doc.startsWith("<!--", k)) {
            int p = k + 4;
            int q = p;
            while (q < len && doc.charAt(q) == '-') {
                q++;
            }
            if (q >= len) {
                return false;
            }
            if (doc.charAt(q) == '>') {
                int dashes = q - p;
                if (dashes <= 1) {
                    comment(k, q + 1, CommentType.ABRUPTLY_CLOSED_COMMENT, p, p);
                } else {
                    comment(k, q + 1, CommentType.HTML_COMMENT, p, q - 2);
                }
                return true;
            }
            for (int i = p; i + 2 < len; i++) {
                if (doc.charAt(i) != '-' || doc.charAt(i + 1) != '-') {
                    continue;
                }
                char after = doc.charAt(i + 2);
                if (after == '>') {
                    comment(k, i + 3, CommentType.HTML_COMMENT, p, i);
                    return true;
                }
                if (after == '!' && i + 3 < len && doc.charAt(i + 3) == '>') {
                    comment(k, i + 4, CommentType.HTML_COMMENT, p, i);
                    return true;
                }
            }
            return false;
        }
        if (Ascii.regionMatchesIgnoreCase(doc, k + 2, "doctype")) {
            int gt = doc.indexOf('>', k + 9);
            if (gt < 0) {
                return false;
            }
            type = TokenType.DOCTYPE;
            tokenEnd = gt + 1;
            textStart = k + 9;
            textEnd = gt;
            return true;
        }
        int gt = doc.indexOf('>', k + 2);
        if (gt < 0) {
            return false;
        }
        if (gt + 1 - k >= 10
                && doc.startsWith("<![CDATA[", k)
                && doc.charAt(gt - 1) == ']'
                && doc.charAt(gt - 2) == ']') {
            comment(k, gt + 1, CommentType.CDATA_LOOKALIKE, k + 9, gt - 2);
        } else {
            comment(k, gt + 1, CommentType.INVALID_HTML, k + 2, gt);
        }
        return true;
    }

    private void comment(int k, int end, CommentType kind, int start, int stop) {
        type = TokenType.COMMENT;
        commentType = kind;
        tokenEnd = end;
        textStart = start;
        textEnd = stop;
    }

    private boolean slash(int k) {
        int len = doc.length();
        if (k + 2 >= len) {
            return false;
        }
        char c = doc.charAt(k + 2);
        if (c == '>') {
            type = TokenType.PRESUMPTUOUS_TAG;
            tokenEnd = k + 3;
            textStart = k + 2;
            textEnd = k + 2;
            return true;
        }
        if (Ascii.isLetter(c)) {
            return tag(k, k + 2, true);
        }
        int gt = doc.indexOf('>', k + 2);
        if (gt < 0) {
            return false;
        }
        type = TokenType.FUNKY_COMMENT;
        tokenEnd = gt + 1;
        textStart = k + 2;
        textEnd = gt;
        return true;
    }

    private boolean question(int k) {
        int gt = doc.indexOf('>', k + 2);
        if (gt < 0) {
            return false;
        }
        tokenEnd = gt + 1;
        int t = k + 2;
        if (t < gt && (Ascii.isLetter(doc.charAt(t)) || doc.charAt(t) == '_')) {
            int te = t + 1;
            while (te < gt && isTargetChar(doc.charAt(te))) {
                te++;
            }
            char after = doc.charAt(te);
            int targetLength = te - t;
            boolean xml = (targetLength == 3 && Ascii.regionMatchesIgnoreCase(doc, t, "xml"))
                    || (targetLength == 14 && Ascii.regionMatchesIgnoreCase(doc, t, "xml-stylesheet"));
            if ((Ascii.isWhitespace(after) || after == '?' || after == '>') && !xml) {
                type = TokenType.PROCESSING_INSTRUCTION;
                nameStart = t;
                nameLength = targetLength;
                int data = te;
                while (data < gt && Ascii.isWhitespace(doc.charAt(data))) {
                    data++;
                }
                int stop = gt;
                if (stop > data && doc.charAt(stop - 1) == '?') {
                    stop--;
                }
                textStart = data;
                textEnd = stop;
                return true;
            }
        }
        if (gt + 1 - k >= 5 && doc.charAt(gt - 1) == '?' && t < gt) {
            char first = doc.charAt(t);
            if (Ascii.isLetter(first) || first == ':' || first == '_') {
                int te = t + 1;
                while (te < gt - 1 && isLookalikeTargetChar(doc.charAt(te))) {
                    te++;
                }
                comment(k, gt + 1, CommentType.PI_NODE_LOOKALIKE, te, gt - 1);
                nameStart = t;
                nameLength = te - t;
                return true;
            }
        }
        comment(k, gt + 1, CommentType.INVALID_HTML, k + 2, gt);
        return true;
    }

    private static boolean isTargetChar(char c) {
        return Ascii.isLetter(c) || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }

    private static boolean isLookalikeTargetChar(char c) {
        return isTargetChar(c) || c == ':' || c == '.';
    }

    /** A tag at {@code k} whose name starts at {@code name}; for an opener of a special element, the whole element. */
    private boolean tag(int k, int name, boolean isCloser) {
        int len = doc.length();
        int e = name;
        while (e < len && !isNameEnd(doc.charAt(e))) {
            e++;
        }
        if (e >= len) {
            return false;
        }
        nameStart = name;
        nameLength = e - name;
        closer = isCloser;
        recording = !isCloser;
        if (recording) {
            attributes = new LinkedHashMap<>();
        }
        int gt = skipAttributes(e);
        recording = false;
        if (gt < 0) {
            return false;
        }
        type = TokenType.TAG;
        tokenEnd = gt + 1;
        if (isCloser || foreignContent) {
            return true;
        }
        int kind = SpecialElements.kindOf(doc, nameStart, nameLength);
        if (kind == SpecialElements.NONE) {
            return true;
        }
        openerEnd = gt + 1;
        // the closer search reads attributes without recording them; keep the opener's
        Map<String, AttributeToken> openerAttributes = attributes;
        List<HtmlSpan> openerDuplicates = duplicates;
        List<String> openerDuplicateNames = duplicateNames;
        boolean openerSelfClosing = selfClosing;
        boolean found = kind == SpecialElements.SCRIPT
                ? SpecialElements.findScriptCloser(this, openerEnd)
                : SpecialElements.findTextCloser(this, openerEnd, nameStart, nameLength);
        attributes = openerAttributes;
        duplicates = openerDuplicates;
        duplicateNames = openerDuplicateNames;
        selfClosing = openerSelfClosing;
        if (!found) {
            type = null;
            return false;
        }
        special = kind;
        return true;
    }

    private static boolean isNameEnd(char c) {
        return Ascii.isWhitespace(c) || c == '/' || c == '>';
    }

    /** {@link #skipAttributes(int, boolean)}: the tag runs past the end of the document. */
    static final int RUNS_OUT = -1;
    /** {@link #skipAttributes(int, boolean)}: an attribute name runs to the end of the document. */
    static final int NAME_RUNS_OUT = -2;

    /** {@link #skipAttributes(int, boolean)} without remembering names; any failure gives a negative result. */
    int skipAttributes(int at) {
        return skipAttributes(at, false);
    }

    /**
     * Reads the attributes of a tag from {@code at}, just after its name, up to the {@code >} that ends it, and sets
     * the self-closing flag. Records the attributes when reading an opener. Returns the offset of that {@code >},
     * {@link #NAME_RUNS_OUT} when the last attribute name runs to the end of the document, or {@link #RUNS_OUT} when
     * the tag runs out in any other way. With {@code rememberNames}, the attribute name starts of a reading that
     * gives {@link #NAME_RUNS_OUT} are remembered for the whole document, and a later reading that reaches one of
     * them gives {@link #NAME_RUNS_OUT} at once: reading from a given name start always ends the same way. This keeps
     * repeated closer searches over the same attributes linear.
     */
    int skipAttributes(int at, boolean rememberNames) {
        int len = doc.length();
        int i = at;
        pathSize = 0;
        selfClosing = false;
        while (true) {
            int skipped = i;
            while (i < len && (Ascii.isWhitespace(doc.charAt(i)) || doc.charAt(i) == '/')) {
                i++;
            }
            if (i >= len) {
                return RUNS_OUT;
            }
            if (doc.charAt(i) == '>') {
                selfClosing = i > skipped && doc.charAt(i - 1) == '/';
                return i;
            }
            int ns = i;
            if (rememberNames) {
                if (namesRunningOut != null && namesRunningOut.get(ns)) {
                    return nameRunsOut();
                }
                if (pathSize == path.length) {
                    path = Arrays.copyOf(path, pathSize * 2);
                }
                path[pathSize++] = ns;
            }
            if (doc.charAt(i) == '=') {
                i++;
            }
            while (i < len && !isAttributeNameEnd(doc.charAt(i))) {
                i++;
            }
            if (i >= len) {
                return rememberNames ? nameRunsOut() : NAME_RUNS_OUT;
            }
            int ne = i;
            while (i < len && Ascii.isWhitespace(doc.charAt(i))) {
                i++;
            }
            if (i >= len) {
                return RUNS_OUT;
            }
            if (doc.charAt(i) != '=') {
                record(ns, ne, ne, 0, ne, true);
                continue;
            }
            i++;
            while (i < len && Ascii.isWhitespace(doc.charAt(i))) {
                i++;
            }
            if (i >= len) {
                return RUNS_OUT;
            }
            char q = doc.charAt(i);
            if (q == '"' || q == '\'') {
                int vs = i + 1;
                int qe = doc.indexOf(q, vs);
                if (qe < 0 || qe + 1 >= len) {
                    return RUNS_OUT;
                }
                record(ns, ne, vs, qe - vs, qe + 1, false);
                i = qe + 1;
            } else {
                int vs = i;
                while (i < len && !Ascii.isWhitespace(doc.charAt(i)) && doc.charAt(i) != '>') {
                    i++;
                }
                if (i >= len) {
                    return RUNS_OUT;
                }
                record(ns, ne, vs, i - vs, i, false);
            }
        }
    }

    private static boolean isAttributeNameEnd(char c) {
        return c == '=' || c == '/' || c == '>' || Ascii.isWhitespace(c);
    }

    private void record(int nameStart, int nameEnd, int valueStart, int valueLength, int end, boolean isBoolean) {
        if (!recording) {
            return;
        }
        String name = doc.substring(nameStart, nameEnd);
        String comparable = comparableName(name);
        if (attributes.containsKey(comparable)) {
            if (duplicates.isEmpty()) {
                duplicates = new ArrayList<>();
                duplicateNames = new ArrayList<>();
            }
            duplicates.add(new HtmlSpan(nameStart, end - nameStart));
            duplicateNames.add(comparable);
            return;
        }
        attributes.put(
                comparable,
                new AttributeToken(name, comparable, valueStart, valueLength, nameStart, end - nameStart, isBoolean));
    }

    /** Remembers the name starts of the reading that just ran out at a name. */
    private int nameRunsOut() {
        if (namesRunningOut == null) {
            namesRunningOut = new BitSet();
        }
        for (int j = 0; j < pathSize; j++) {
            namesRunningOut.set(path[j]);
        }
        pathSize = 0;
        return NAME_RUNS_OUT;
    }

    /** {@code name} with NUL as U+FFFD, then ASCII-lowercased. */
    static String comparableName(String name) {
        return Ascii.lower(name.replace('\u0000', '\uFFFD'));
    }
}
