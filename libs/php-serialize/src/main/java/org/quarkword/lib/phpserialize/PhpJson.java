package org.quarkword.lib.phpserialize;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson.Flag;
import org.quarkword.lib.phpjson.PhpJsonText;

/**
 * Minimal compact JSON writer for {@link PhpValue} trees. Strings and floats are written by the shared PHP JSON
 * library's Jackson-free {@link PhpJsonText}, as {@code json_encode} writes them with slashes, Unicode and line
 * terminators unescaped; NaN and the infinities, on which {@code json_encode} fails, are written as {@code null}.
 */
final class PhpJson {

    /** The flags every string is written with: {@code /} and characters outside ASCII as they are. */
    private static final Set<Flag> FLAGS =
            EnumSet.of(Flag.UNESCAPED_SLASHES, Flag.UNESCAPED_UNICODE, Flag.UNESCAPED_LINE_TERMINATORS);

    private PhpJson() {}

    /** Resolves back-references first ({@link PhpReferences}), then writes. */
    static String write(PhpValue value, long maxExpandedBytes) {
        StringBuilder sb = new StringBuilder();
        append(sb, PhpReferences.resolve(value, maxExpandedBytes));
        return sb.toString();
    }

    private static void append(StringBuilder sb, PhpValue value) {
        switch (value) {
            case PhpNull n -> sb.append("null");
            case PhpBool b -> sb.append(b.value());
            case PhpInt i -> sb.append(i.value());
            case PhpFloat f -> appendDouble(sb, f.value());
            case PhpString s -> appendString(sb, s.text());
            case PhpArray a -> {
                if (a.isList()) {
                    appendList(sb, a);
                } else {
                    appendObject(sb, a);
                }
            }
            case PhpObject o -> appendProperties(sb, PhpConversions.visibleProperties(o.properties()));
            case PhpCustomObject c -> appendString(sb, new String(c.payload(), StandardCharsets.UTF_8));
            case PhpReference r -> sb.append("null");
            case PhpEnum e -> appendString(sb, e.className() + ":" + e.caseName());
        }
    }

    private static void appendList(StringBuilder sb, PhpArray array) {
        sb.append('[');
        boolean first = true;
        for (PhpValue v : array.entries().values()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            append(sb, v);
        }
        sb.append(']');
    }

    private static void appendObject(StringBuilder sb, PhpArray array) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<PhpArray.Key, PhpValue> e : array.entries().entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            appendString(sb, PhpConversions.keyToString(e.getKey()));
            sb.append(':');
            append(sb, e.getValue());
        }
        sb.append('}');
    }

    private static void appendProperties(StringBuilder sb, Map<String, PhpValue> properties) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, PhpValue> e : properties.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            appendString(sb, e.getKey());
            sb.append(':');
            append(sb, e.getValue());
        }
        sb.append('}');
    }

    private static void appendDouble(StringBuilder sb, double d) {
        if (!PhpJsonText.appendFloat(sb, d)) {
            sb.append("null");
        }
    }

    private static void appendString(StringBuilder sb, String s) {
        PhpJsonText.appendString(sb, s, FLAGS);
    }
}
