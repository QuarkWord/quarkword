package org.quarkword.lib.wprestschema;

import java.util.List;
import java.util.random.RandomGenerator;
import org.quarkword.testing.gen.Gen;

/**
 * Generated value and schema pairs for the parity tier, as JSON texts (so that {@code 1e400}, {@code -0.0} and
 * integers beyond 64 bits reach php as written): values drawn from scalars that sit on the validator's edges (numeric
 * and boolean strings, format examples, big and negative-zero numbers) and small lists and maps of them; schemas with
 * a random set of keywords, nested through {@code items}, {@code properties}, {@code additionalProperties},
 * {@code anyOf} and {@code oneOf} up to two levels.
 */
final class SchemaCases {

    /** One generated pair. */
    record Pair(String value, String schema) {}

    /**
     * Scalars added for the sanitizing family: strings that cast to the same integer, float or boolean as others
     * (so sanitized lists can hold duplicates the raw ones do not), and text the format sanitizers change.
     */
    private static final List<String> SANITIZING_SCALARS = List.of(
            "\"01\"",
            "\"1.0\"",
            "\" 1\"",
            "\"1abc\"",
            "\"0.0\"",
            "\"false\"",
            "\"#FFF\"",
            "\"a\\tb\"",
            "\" a  b \"",
            "\"<b>x</b>\"",
            "\"javascript:x\"",
            "\"//x.y\"",
            "\"a\\nb\"",
            "-7.5",
            "1.5");

    private static final List<String> SCALARS = List.of(
            "null",
            "true",
            "false",
            "0",
            "1",
            "-1",
            "7",
            "2.5",
            "-0.0",
            "0.0",
            "1.0",
            "1e400",
            "-1e400",
            "1e20",
            "18446744073709551617",
            "9223372036854775807",
            "9223372036854775808",
            "0.1",
            "3",
            "10",
            "\"\"",
            "\"0\"",
            "\"1\"",
            "\"7\"",
            "\" 7\"",
            "\"7 \"",
            "\"7.0\"",
            "\"1e2\"",
            "\"-3\"",
            "\"+3\"",
            "\".5\"",
            "\"0x1A\"",
            "\"abc\"",
            "\"a\"",
            "\"ab\"",
            "\"true\"",
            "\"FALSE\"",
            "\"yes\"",
            "\"a,b\"",
            "\"a b  c\"",
            "\"#fff\"",
            "\"#ffffff\"",
            "\"#fff\\n\"",
            "\"#ggg\"",
            "\"1.2.3.4\"",
            "\"::1\"",
            "\"1::\"",
            "\"256.1.1.1\"",
            "\"a@b.co\"",
            "\"a@b\"",
            "\"a\\n@b.co\"",
            "\"2020-01-01T00:00:00Z\"",
            "\"2020-01-01T00:00:00\"",
            "\"2020-13-01T00:00:00\"",
            "\"12345678-1234-1234-1234-123456789abc\"",
            "\"12345678-1234\"",
            "\"http://x.y/a b\"",
            "\" 7 \"",
            "\"a<b>c\"",
            "\"\\u00e9\\u00e9\"",
            "\"\\ud83d\\ude00\"",
            "\"Infinity\"");

    private static final List<String> TYPES =
            List.of("string", "integer", "number", "boolean", "null", "array", "object", "bogus");

    private static final List<String> FORMATS =
            List.of("hex-color", "date-time", "email", "ip", "uuid", "uri", "text-field", "textarea-field", "bogus");

    private static final List<String> BOUNDS = List.of(
            "0", "1", "2", "3", "5", "7", "-1", "1.5", "2.5", "\"2\"", "\"5\"", "true", "false", "null", "1e20",
            "\"abc\"", "0.5", "0.1");

    private static final List<String> KEYS = List.of("a", "b", "0", "1", "01", "x");

    private SchemaCases() {}

    static Gen<Pair> pairs() {
        return random -> new Pair(value(random, 2, false), schema(random, 2, false));
    }

    /**
     * Pairs for the sanitizing family: the same shapes nested one level deeper, with {@code default}, the format
     * {@code true}, {@code uniqueItems} and {@code anyOf}/{@code oneOf} more often, and the extra scalars.
     */
    static Gen<Pair> sanitizingPairs() {
        return random -> new Pair(value(random, 3, true), schema(random, 3, true));
    }

    private static <T> T pick(RandomGenerator random, List<T> items) {
        return items.get(random.nextInt(items.size()));
    }

    private static String value(RandomGenerator random, int depth, boolean sanitizing) {
        int kind = random.nextInt(10);
        if (depth == 0 || kind < 6) {
            return sanitizing && random.nextInt(4) == 0 ? pick(random, SANITIZING_SCALARS) : pick(random, SCALARS);
        }
        int size = random.nextInt(4);
        StringBuilder out = new StringBuilder();
        if (kind < 8) {
            out.append('[');
            for (int i = 0; i < size; i++) {
                out.append(i > 0 ? "," : "").append(value(random, depth - 1, sanitizing));
            }
            return out.append(']').toString();
        }
        out.append('{');
        for (int i = 0; i < size; i++) {
            out.append(i > 0 ? "," : "")
                    .append('"')
                    .append(KEYS.get((i + random.nextInt(KEYS.size())) % KEYS.size()))
                    .append("\":")
                    .append(value(random, depth - 1, sanitizing));
        }
        return out.append('}').toString();
    }

    private static String type(RandomGenerator random) {
        if (random.nextInt(5) == 0) {
            return "[\"" + pick(random, TYPES) + "\",\"" + pick(random, TYPES) + "\"]";
        }
        return "\"" + pick(random, TYPES) + "\"";
    }

    private static String schema(RandomGenerator random, int depth, boolean sanitizing) {
        StringBuilder out = new StringBuilder("{");
        int keywords = 0;
        if (random.nextInt(10) < 8) {
            keywords = add(out, keywords, "type", type(random));
        }
        if (random.nextInt(6) == 0) {
            StringBuilder values = new StringBuilder("[");
            int size = random.nextInt(4);
            for (int i = 0; i < size; i++) {
                values.append(i > 0 ? "," : "").append(value(random, 1, sanitizing));
            }
            keywords = add(out, keywords, "enum", values.append(']').toString());
        }
        if (random.nextInt(4) == 0) {
            String format = sanitizing && random.nextInt(10) == 0 ? "true" : "\"" + pick(random, FORMATS) + "\"";
            keywords = add(out, keywords, "format", format);
        }
        if (sanitizing && random.nextInt(6) == 0) {
            keywords = add(out, keywords, "default", value(random, 1, true));
        }
        for (String bound : List.of(
                "minLength",
                "maxLength",
                "minimum",
                "maximum",
                "minItems",
                "maxItems",
                "minProperties",
                "maxProperties",
                "multipleOf")) {
            if (random.nextInt(12) == 0) {
                keywords = add(out, keywords, bound, pick(random, BOUNDS));
            }
        }
        for (String flag : List.of("exclusiveMinimum", "exclusiveMaximum", "uniqueItems")) {
            if (random.nextInt(sanitizing && flag.equals("uniqueItems") ? 4 : 10) == 0) {
                keywords = add(out, keywords, flag, pick(random, List.of("true", "false", "1", "\"0\"")));
            }
        }
        if (depth > 0 && random.nextInt(6) == 0) {
            keywords = add(out, keywords, "items", schema(random, depth - 1, sanitizing));
        }
        if (depth > 0 && random.nextInt(6) == 0) {
            StringBuilder properties = new StringBuilder("{");
            int size = 1 + random.nextInt(2);
            for (int i = 0; i < size; i++) {
                properties
                        .append(i > 0 ? "," : "")
                        .append('"')
                        .append(KEYS.get(i))
                        .append("\":")
                        .append(schema(random, depth - 1, sanitizing));
            }
            keywords = add(out, keywords, "properties", properties.append('}').toString());
        }
        if (random.nextInt(10) == 0) {
            keywords = add(out, keywords, "required", pick(random, List.of("[\"a\"]", "[\"b\",\"0\"]", "[]", "true")));
        }
        if (depth > 0 && random.nextInt(8) == 0) {
            keywords = add(
                    out,
                    keywords,
                    "additionalProperties",
                    random.nextBoolean()
                            ? pick(random, List.of("false", "true"))
                            : schema(random, depth - 1, sanitizing));
        }
        if (depth > 0 && random.nextInt(sanitizing ? 4 : 7) == 0) {
            String combining = random.nextBoolean() ? "anyOf" : "oneOf";
            StringBuilder subs = new StringBuilder("[");
            int size = 1 + random.nextInt(3);
            boolean titled = random.nextBoolean();
            for (int i = 0; i < size; i++) {
                String sub = schema(random, depth - 1, sanitizing);
                if (titled) {
                    sub = sub.equals("{}")
                            ? "{\"title\":\"T" + i + "\"}"
                            : "{\"title\":\"T" + i + "\"," + sub.substring(1);
                }
                subs.append(i > 0 ? "," : "").append(sub);
            }
            keywords = add(out, keywords, combining, subs.append(']').toString());
        }
        return out.append('}').toString();
    }

    private static int add(StringBuilder out, int keywords, String name, String json) {
        out.append(keywords > 0 ? "," : "")
                .append('"')
                .append(name)
                .append("\":")
                .append(json);
        return keywords + 1;
    }
}
