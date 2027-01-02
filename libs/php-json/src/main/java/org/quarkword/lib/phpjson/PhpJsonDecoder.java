package org.quarkword.lib.phpjson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/** {@code json_decode($text, true)} with PHP's scanner and parser rules, without recursion. */
final class PhpJsonDecoder {

    private static final int MAX_CONTAINERS = PhpJson.DEPTH - 1;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    static final String SYNTAX_ERROR = "Syntax error";
    static final String STATE_MISMATCH = "State mismatch (invalid or malformed JSON)";
    static final String DEPTH_ERROR = "Maximum stack depth exceeded";
    static final String CONTROL_CHARACTER_ERROR = "Control character error, possibly incorrectly encoded";
    static final String SURROGATE_ERROR = "Single unpaired UTF-16 surrogate in unicode escape";

    private enum Kind {
        BEGIN_OBJECT,
        END_OBJECT,
        BEGIN_ARRAY,
        END_ARRAY,
        COLON,
        COMMA,
        VALUE,
        STRING,
        END,
        ERROR
    }

    private final String text;
    private int pos;
    private Kind kind;
    private JsonNode value;
    private String error;

    PhpJsonDecoder(String text) {
        this.text = text;
    }

    PhpJson.Decoded decode() {
        JsonNode result = parse();
        if (result == null) {
            return new PhpJson.Decoded(Optional.empty(), Optional.of(error));
        }
        return new PhpJson.Decoded(Optional.of(result), Optional.empty());
    }

    /** The containers being filled; an object's pending key is kept beside it. */
    private static final class Open {
        final JsonNode node;
        String key;

        Open(JsonNode node) {
            this.node = node;
        }
    }

    private JsonNode parse() {
        Deque<Open> open = new ArrayDeque<>();
        JsonNode root = null;
        next();
        while (true) {
            // here a value is expected (at the start, after '[', ',' in a list, or ':' in an object)
            JsonNode v;
            switch (kind) {
                case VALUE, STRING -> v = value;
                case BEGIN_ARRAY, BEGIN_OBJECT -> {
                    if (open.size() >= MAX_CONTAINERS) {
                        return fail(DEPTH_ERROR);
                    }
                    boolean object = kind == Kind.BEGIN_OBJECT;
                    Open o = new Open(object ? NODES.objectNode() : NODES.arrayNode());
                    open.push(o);
                    next();
                    if (kind == (object ? Kind.END_OBJECT : Kind.END_ARRAY)) {
                        open.pop();
                        v = o.node;
                        break;
                    }
                    if (kind == (object ? Kind.END_ARRAY : Kind.END_OBJECT)) {
                        // the other closing bracket where this container may end
                        return fail(STATE_MISMATCH);
                    }
                    if (object) {
                        if (!readKey(o)) {
                            return null;
                        }
                    }
                    continue;
                }
                default -> {
                    return unexpected();
                }
            }
            // a complete value v: put it in place, then close containers as long as they end
            while (true) {
                if (open.isEmpty()) {
                    root = v;
                    next();
                    return kind == Kind.END ? root : unexpected();
                }
                Open o = open.peek();
                if (o.node.isObject()) {
                    ((ObjectNode) o.node).set(o.key, v);
                } else {
                    ((ArrayNode) o.node).add(v);
                }
                next();
                if (kind == Kind.COMMA) {
                    next();
                    if (o.node.isObject() && !readKey(o)) {
                        return null;
                    }
                    break;
                }
                if (kind == (o.node.isObject() ? Kind.END_OBJECT : Kind.END_ARRAY)) {
                    open.pop();
                    v = o.node;
                    continue;
                }
                if (kind == (o.node.isObject() ? Kind.END_ARRAY : Kind.END_OBJECT)) {
                    return fail(STATE_MISMATCH);
                }
                return unexpected();
            }
        }
    }

    /** At a key token: reads the key and the colon, leaving the value's first token current. */
    private boolean readKey(Open o) {
        if (kind != Kind.STRING) {
            unexpected();
            return false;
        }
        o.key = value.textValue();
        next();
        if (kind != Kind.COLON) {
            unexpected();
            return false;
        }
        next();
        return true;
    }

    private JsonNode unexpected() {
        return fail(kind == Kind.ERROR ? error : SYNTAX_ERROR);
    }

    private JsonNode fail(String message) {
        error = message;
        return null;
    }

    private void next() {
        int n = text.length();
        while (pos < n) {
            char c = text.charAt(pos);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                break;
            }
            pos++;
        }
        if (pos >= n) {
            kind = Kind.END;
            return;
        }
        char c = text.charAt(pos);
        switch (c) {
            case '{' -> single(Kind.BEGIN_OBJECT);
            case '}' -> single(Kind.END_OBJECT);
            case '[' -> single(Kind.BEGIN_ARRAY);
            case ']' -> single(Kind.END_ARRAY);
            case ':' -> single(Kind.COLON);
            case ',' -> single(Kind.COMMA);
            case '"' -> string();
            case 't' -> literal("true", NODES.booleanNode(true));
            case 'f' -> literal("false", NODES.booleanNode(false));
            case 'n' -> literal("null", NODES.nullNode());
            default -> {
                if (c < 0x20) {
                    // a control character other than the white space skipped above
                    error(CONTROL_CHARACTER_ERROR);
                } else if (c == '-' || (c >= '0' && c <= '9')) {
                    number();
                } else {
                    error(SYNTAX_ERROR);
                }
            }
        }
    }

    private void single(Kind k) {
        pos++;
        kind = k;
    }

    private void error(String message) {
        kind = Kind.ERROR;
        error = message;
    }

    private void literal(String word, JsonNode node) {
        if (text.startsWith(word, pos)) {
            pos += word.length();
            kind = Kind.VALUE;
            value = node;
        } else {
            error(SYNTAX_ERROR);
        }
    }

    private void number() {
        int n = text.length();
        int start = pos;
        int i = pos;
        if (text.charAt(i) == '-') {
            i++;
        }
        if (i >= n || text.charAt(i) < '0' || text.charAt(i) > '9') {
            error(SYNTAX_ERROR);
            return;
        }
        if (text.charAt(i) == '0') {
            i++;
        } else {
            while (i < n && isDigit(text.charAt(i))) {
                i++;
            }
        }
        boolean integer = true;
        if (i + 1 < n && text.charAt(i) == '.' && isDigit(text.charAt(i + 1))) {
            integer = false;
            i += 2;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
            }
        }
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            if (j < n && isDigit(text.charAt(j))) {
                integer = false;
                i = j;
                while (i < n && isDigit(text.charAt(i))) {
                    i++;
                }
            }
        }
        String literal = text.substring(start, i);
        pos = i;
        kind = Kind.VALUE;
        if (integer) {
            Long parsed = parseLong(literal);
            if (parsed != null) {
                value = NODES.numberNode(parsed.longValue());
                return;
            }
        }
        value = NODES.numberNode(Double.parseDouble(literal));
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** The integer, or null when it does not fit in 64 bits. */
    private static Long parseLong(String literal) {
        int digits = literal.startsWith("-") ? literal.length() - 1 : literal.length();
        if (digits > 19) {
            return null;
        }
        try {
            return Long.parseLong(literal);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void string() {
        int n = text.length();
        StringBuilder out = new StringBuilder();
        int i = pos + 1;
        int runStart = i;
        while (true) {
            if (i >= n) {
                // PHP's scanner meets the string's end of text as a control character
                error(CONTROL_CHARACTER_ERROR);
                return;
            }
            char c = text.charAt(i);
            if (c == '"') {
                out.append(text, runStart, i);
                pos = i + 1;
                kind = Kind.STRING;
                value = NODES.textNode(out.toString());
                return;
            }
            if (c < 0x20) {
                error(CONTROL_CHARACTER_ERROR);
                return;
            }
            if (c != '\\') {
                i++;
                continue;
            }
            out.append(text, runStart, i);
            if (i + 1 >= n) {
                error(SYNTAX_ERROR);
                return;
            }
            char e = text.charAt(i + 1);
            switch (e) {
                case '"', '\\', '/' -> {
                    out.append(e);
                    i += 2;
                }
                case 'b' -> {
                    out.append('\b');
                    i += 2;
                }
                case 'f' -> {
                    out.append('\f');
                    i += 2;
                }
                case 'n' -> {
                    out.append('\n');
                    i += 2;
                }
                case 'r' -> {
                    out.append('\r');
                    i += 2;
                }
                case 't' -> {
                    out.append('\t');
                    i += 2;
                }
                case 'u' -> {
                    int unit = hex4(i + 2);
                    if (unit < 0) {
                        error(SYNTAX_ERROR);
                        return;
                    }
                    if (Character.isHighSurrogate((char) unit)) {
                        int low = text.startsWith("\\u", i + 6) ? hex4(i + 8) : -1;
                        if (low < 0 || !Character.isLowSurrogate((char) low)) {
                            error(SURROGATE_ERROR);
                            return;
                        }
                        out.append((char) unit).append((char) low);
                        i += 12;
                    } else if (Character.isLowSurrogate((char) unit)) {
                        error(SURROGATE_ERROR);
                        return;
                    } else {
                        out.append((char) unit);
                        i += 6;
                    }
                }
                default -> {
                    error(SYNTAX_ERROR);
                    return;
                }
            }
            runStart = i;
        }
    }

    /** The four hex digits at {@code at} as a number, or -1. */
    private int hex4(int at) {
        if (at + 4 > text.length()) {
            return -1;
        }
        int v = 0;
        for (int k = at; k < at + 4; k++) {
            char c = text.charAt(k);
            int d;
            if (c >= '0' && c <= '9') {
                d = c - '0';
            } else if (c >= 'a' && c <= 'f') {
                d = c - 'a' + 10;
            } else if (c >= 'A' && c <= 'F') {
                d = c - 'A' + 10;
            } else {
                return -1;
            }
            v = v * 16 + d;
        }
        return v;
    }
}
