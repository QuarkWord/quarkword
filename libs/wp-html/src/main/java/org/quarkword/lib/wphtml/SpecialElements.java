package org.quarkword.lib.wphtml;

/**
 * The elements whose content is not markup: SCRIPT (script data), TEXTAREA and TITLE (RCDATA, decoded when read as
 * text) and IFRAME, NOEMBED, NOFRAMES, STYLE and XMP (RAWTEXT). The tag processor reads each of them, opener through
 * closer, as one token; this class finds the closer. Each search is one forward pass.
 */
final class SpecialElements {

    /** Not a special element. */
    static final int NONE = 0;
    /** TEXTAREA or TITLE. */
    static final int RCDATA = 1;
    /** IFRAME, NOEMBED, NOFRAMES, STYLE or XMP. */
    static final int RAWTEXT = 2;
    /** SCRIPT. */
    static final int SCRIPT = 3;

    private static final String[] RCDATA_NAMES = {"textarea", "title"};
    private static final String[] RAWTEXT_NAMES = {"iframe", "noembed", "noframes", "style", "xmp"};

    private static final int UNESCAPED = 0;
    private static final int ESCAPED = 1;
    private static final int DOUBLE_ESCAPED = 2;

    private SpecialElements() {}

    /** The kind of the element whose name is {@code doc[nameStart, nameStart + nameLength)}, ASCII case-insensitive. */
    static int kindOf(String doc, int nameStart, int nameLength) {
        if (nameLength == 6 && Ascii.regionMatchesIgnoreCase(doc, nameStart, "script")) {
            return SCRIPT;
        }
        for (String name : RCDATA_NAMES) {
            if (nameLength == name.length() && Ascii.regionMatchesIgnoreCase(doc, nameStart, name)) {
                return RCDATA;
            }
        }
        for (String name : RAWTEXT_NAMES) {
            if (nameLength == name.length() && Ascii.regionMatchesIgnoreCase(doc, nameStart, name)) {
                return RAWTEXT;
            }
        }
        return NONE;
    }

    /**
     * Finds the closer of an RCDATA or RAWTEXT element whose content starts at {@code from}. Returns {@code false}
     * when there is none (the element is incomplete); otherwise sets the scanner's closer start and token end.
     */
    static boolean findTextCloser(Scanner scanner, int from, int nameStart, int nameLength) {
        String doc = scanner.doc;
        int len = doc.length();
        int i = from;
        while (true) {
            int j = doc.indexOf("</", i);
            if (j < 0) {
                return false;
            }
            int at = j + 2;
            if (at + nameLength >= len) {
                return false;
            }
            int m = 0;
            while (m < nameLength && Ascii.toLower(doc.charAt(at + m)) == Ascii.toLower(doc.charAt(nameStart + m))) {
                m++;
            }
            if (m < nameLength) {
                // resume at the character that did not match: it may start the next "</"
                i = at + m;
                continue;
            }
            int after = at + nameLength;
            if (!isDelimiter(doc.charAt(after))) {
                i = after;
                continue;
            }
            return closeAt(scanner, j, after);
        }
    }

    /**
     * Finds the closer of a SCRIPT element whose content starts at {@code from}, tracking the unescaped, escaped and
     * double-escaped states of script data. Returns {@code false} when there is none.
     */
    static boolean findScriptCloser(Scanner scanner, int from) {
        String doc = scanner.doc;
        int len = doc.length();
        int state = UNESCAPED;
        int i = from;
        while (i < len) {
            char c = doc.charAt(i);
            if (c == '-') {
                if (i + 2 < len && doc.charAt(i + 1) == '-' && doc.charAt(i + 2) == '>') {
                    state = UNESCAPED;
                    i += 3;
                } else {
                    i++;
                }
                continue;
            }
            if (c != '<') {
                i++;
                continue;
            }
            if (doc.startsWith("<!--", i)) {
                if (state == UNESCAPED) {
                    state = ESCAPED;
                    // stay on the dashes: "<!-->" and "<!--->" end the escape at once
                    i += 2;
                } else {
                    i++;
                }
                continue;
            }
            if (i + 8 < len && Ascii.regionMatchesIgnoreCase(doc, i, "</script") && isDelimiter(doc.charAt(i + 8))) {
                if (state == DOUBLE_ESCAPED) {
                    state = ESCAPED;
                    i += 8;
                    continue;
                }
                // WordPress reads the attributes from the last letter of the name on, so "</script =x>" holds an
                // attribute "t" with the value "x"
                int gt = scanner.skipAttributes(i + 7, true);
                if (gt >= 0) {
                    scanner.closerStart = i;
                    scanner.tokenEnd = gt + 1;
                    return true;
                }
                if (gt == Scanner.RUNS_OUT) {
                    return false;
                }
                // an attribute name ran to the end: WordPress reads this as no closer and scans on
                i += 8;
                continue;
            }
            if (i + 7 < len && Ascii.regionMatchesIgnoreCase(doc, i, "<script") && isDelimiter(doc.charAt(i + 7))) {
                if (state == ESCAPED) {
                    state = DOUBLE_ESCAPED;
                }
                i += 7;
                continue;
            }
            i++;
        }
        return false;
    }

    /** Reads the closer that starts at {@code closerStart}, whose attributes start at {@code attributesAt}. */
    private static boolean closeAt(Scanner scanner, int closerStart, int attributesAt) {
        int gt = scanner.skipAttributes(attributesAt);
        if (gt < 0) {
            return false;
        }
        scanner.closerStart = closerStart;
        scanner.tokenEnd = gt + 1;
        return true;
    }

    private static boolean isDelimiter(char c) {
        return Ascii.isWhitespace(c) || c == '/' || c == '>';
    }
}
