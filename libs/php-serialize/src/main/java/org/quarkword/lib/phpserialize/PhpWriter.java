package org.quarkword.lib.phpserialize;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * Writes a {@link PhpValue} tree in PHP {@code serialize()} format. Nested arrays and objects are written with an
 * explicit stack of open containers rather than by recursion, so the depth a value may have is bounded by memory,
 * not by the calling thread's stack; every value and key is visited once.
 */
final class PhpWriter {

    /** An array or object whose entries are being written; {@code propertyNames} is true for an object. */
    private record Open(Iterator<Map.Entry<PhpArray.Key, PhpValue>> remaining, boolean propertyNames) {}

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final Deque<Open> open = new ArrayDeque<>();

    private PhpWriter() {}

    static byte[] write(PhpValue value) {
        PhpWriter w = new PhpWriter();
        w.writeTree(value);
        return w.out.toByteArray();
    }

    /** Writes {@code root}: a value's own text, then the entries of each container opened, innermost first. */
    private void writeTree(PhpValue root) {
        PhpValue next = root;
        while (next != null) {
            writeValue(next);
            next = nextEntry();
        }
    }

    /**
     * Writes the key of the next entry of the innermost open container and returns its value, closing containers
     * whose entries are all written; null once the whole tree is written.
     */
    private PhpValue nextEntry() {
        while (!open.isEmpty()) {
            Open container = open.peek();
            if (container.remaining().hasNext()) {
                Map.Entry<PhpArray.Key, PhpValue> e = container.remaining().next();
                writeKey(e.getKey(), container.propertyNames());
                return e.getValue();
            }
            open.pop();
            ascii("}");
        }
        return null;
    }

    /** Writes the value's own text; an array or object writes its header and is left open for {@link #nextEntry()}. */
    private void writeValue(PhpValue value) {
        switch (value) {
            case PhpNull n -> ascii("N;");
            case PhpBool b -> ascii(b.value() ? "b:1;" : "b:0;");
            case PhpInt i -> ascii("i:" + i.value() + ";");
            case PhpFloat f -> ascii("d:" + formatFloat(f) + ";");
            case PhpString s -> {
                ascii("s:");
                lengthPrefixed(s.bytes());
                ascii(";");
            }
            case PhpArray a -> {
                ascii("a:");
                openEntries(a, false);
            }
            case PhpObject o -> {
                ascii("O:");
                lengthPrefixed(o.className().getBytes(StandardCharsets.UTF_8));
                ascii(":");
                openEntries(o.properties(), true);
            }
            case PhpCustomObject c -> {
                byte[] payload = c.payload();
                ascii("C:");
                lengthPrefixed(c.className().getBytes(StandardCharsets.UTF_8));
                ascii(":" + payload.length + ":{");
                out.writeBytes(payload);
                ascii("}");
            }
            case PhpReference r -> ascii((r.kind() == PhpReference.Kind.OBJECT ? "r:" : "R:") + r.index() + ";");
            case PhpEnum e -> {
                ascii("E:");
                lengthPrefixed((e.className() + ":" + e.caseName()).getBytes(StandardCharsets.UTF_8));
                ascii(";");
            }
        }
    }

    /** Writes {@code COUNT:{} and leaves the container open; its entries and the closing brace follow. */
    private void openEntries(PhpArray array, boolean propertyNames) {
        ascii(array.size() + ":{");
        open.push(new Open(array.entries().entrySet().iterator(), propertyNames));
    }

    /** PHP stores property names as strings, so an integer name is written as text. */
    private void writeKey(PhpArray.Key key, boolean propertyNames) {
        switch (key) {
            case PhpArray.Key.Int k -> {
                if (propertyNames) {
                    ascii("s:");
                    lengthPrefixed(Long.toString(k.value()).getBytes(StandardCharsets.US_ASCII));
                    ascii(";");
                } else {
                    ascii("i:" + k.value() + ";");
                }
            }
            case PhpArray.Key.Str k -> {
                ascii("s:");
                lengthPrefixed(k.value().bytes());
                ascii(";");
            }
        }
    }

    /** Writes {@code LEN:"BYTES"}. */
    private void lengthPrefixed(byte[] bytes) {
        ascii(bytes.length + ":\"");
        out.writeBytes(bytes);
        ascii("\"");
    }

    private void ascii(String s) {
        out.writeBytes(s.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * The text PHP's serialize() writes for the value. A parsed lexeme is not reused: PHP normalizes {@code +1.5},
     * {@code 1.50}, {@code 1e3} and {@code .5} the same way, and the lexemes PHP itself writes come back unchanged.
     */
    static String formatFloat(PhpFloat f) {
        return PhpFloatFormat.shortest(f.value());
    }
}
