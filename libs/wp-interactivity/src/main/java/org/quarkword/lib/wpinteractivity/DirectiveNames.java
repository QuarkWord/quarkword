package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Optional;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * The grammar of directive names and values, as WordPress reads them: {@code data-wp-<prefix>--<suffix>---<id>} and
 * {@code <namespace>::<JSON or reference>}. Hand-written scanners, no regular expressions.
 */
final class DirectiveNames {

    /** The attribute name prefix of every directive. */
    static final String PREFIX = "data-wp-";

    private DirectiveNames() {}

    /** The parts of a directive name: the prefix, then the suffix and unique id, each null when empty. */
    record Name(String prefix, String suffix, String uniqueId) {}

    /**
     * WordPress's {@code parse_directive_name}: {@code name} (an attribute name in lower case that starts with
     * {@code data-wp-}) split into its parts, or null when it is no directive name. The part after
     * {@code data-wp-} may hold only ASCII letters, digits, {@code -} and {@code _} and must not start with
     * {@code -}. The prefix runs to the first {@code --}; from there exactly three hyphens start a unique id,
     * otherwise two start a suffix, inside which the first {@code ---} starts a unique id unless a fourth hyphen
     * follows it. An empty suffix or id is null; {@code "0"} is kept.
     */
    static Name parse(String name) {
        String rest = name.substring(PREFIX.length());
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            boolean allowed =
                    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!allowed) {
                return null;
            }
        }
        if (rest.startsWith("-")) {
            return null;
        }
        int split = rest.indexOf("--");
        if (split < 0) {
            return new Name(rest, null, null);
        }
        String prefix = rest.substring(0, split);
        String remaining = rest.substring(split);
        if (remaining.startsWith("---") && (remaining.length() == 3 || remaining.charAt(3) != '-')) {
            return new Name(prefix, null, emptyToNull(remaining.substring(3)));
        }
        remaining = remaining.substring(2);
        int id = remaining.indexOf("---");
        if (id >= 0 && (id + 3 == remaining.length() || remaining.charAt(id + 3) != '-')) {
            return new Name(prefix, emptyToNull(remaining.substring(0, id)), emptyToNull(remaining.substring(id + 3)));
        }
        return new Name(prefix, emptyToNull(remaining), null);
    }

    private static String emptyToNull(String part) {
        return part.isEmpty() ? null : part;
    }

    /** A directive value's namespace and value, as {@link #value} reads them. */
    record Value(String namespace, JsonNode value) {}

    /**
     * WordPress's {@code extract_directive_value}: an empty, {@code "0"} or boolean ({@code written} null) value gives
     * {@code defaultNamespace} and a null value. A value that starts with ASCII letters, digits, {@code _}, {@code -}
     * or {@code /}, then {@code ::} and at least one character other than LF, names its namespace before the
     * {@code ::}. The rest is then read as JSON ({@code json_decode($text, true)}); when it decodes to something other
     * than {@code null}, or is exactly {@code null}, the decoded value is the value, else the text is.
     */
    static Value value(String written, String defaultNamespace) {
        if (written == null || written.isEmpty() || written.equals("0")) {
            return new Value(defaultNamespace, JsonNodeFactory.instance.nullNode());
        }
        String namespace = defaultNamespace;
        String rest = written;
        int run = 0;
        while (run < written.length() && isNamespaceChar(written.charAt(run))) {
            run++;
        }
        if (run > 0 && written.startsWith("::", run) && run + 2 < written.length() && written.charAt(run + 2) != '\n') {
            namespace = written.substring(0, run);
            rest = written.substring(run + 2);
        }
        Optional<JsonNode> decoded = PhpJson.decode(rest).value();
        if (decoded.isPresent() && (!decoded.get().isNull() || rest.equals("null"))) {
            return new Value(namespace, decoded.get());
        }
        return new Value(namespace, TextNode.valueOf(rest));
    }

    /** Whether {@code c} may be in a namespace before {@code ::}: PCRE's {@code [\w\-_/]} without Unicode. */
    static boolean isNamespaceChar(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_'
                || c == '-'
                || c == '/';
    }

    /**
     * WordPress's {@code kebab_to_camel_case} as {@code data-wp-each} names its item: ASCII lower case, trailing
     * hyphens removed, and each hyphen followed by a letter dropped with the letter upper-cased ({@code my-item} gives
     * {@code myItem}); other hyphens stay ({@code a--b} gives {@code a-B}, {@code a-1b} stays).
     */
    static String kebabToCamelCase(String text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '-') {
            end--;
        }
        StringBuilder out = new StringBuilder(end);
        for (int i = 0; i < end; i++) {
            char c = lower(text.charAt(i));
            char next = i + 1 < end ? lower(text.charAt(i + 1)) : 0;
            if (c == '-' && next >= 'a' && next <= 'z') {
                out.append((char) (next - 'a' + 'A'));
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static char lower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }
}
