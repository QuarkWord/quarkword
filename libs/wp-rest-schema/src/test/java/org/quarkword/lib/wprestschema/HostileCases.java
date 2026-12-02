package org.quarkword.lib.wprestschema;

import java.util.ArrayList;
import java.util.List;

/**
 * Large and deep inputs, shared by {@link HostileInputTest} (bounded time and allocation, exact answers) and the
 * parity tier (programmatic cases, too large for the case file, compared with WordPress).
 */
final class HostileCases {

    /** One hostile case: a value and a schema as JSON texts. */
    record Hostile(String id, String value, String schema) {}

    static final int DEPTH = 500;

    private HostileCases() {}

    static List<Hostile> all() {
        List<Hostile> cases = new ArrayList<>();
        String megabyte = "a".repeat(1_000_000);
        cases.add(new Hostile(
                "big-string-hex",
                "\"#" + megabyte + "\"",
                "{\"type\":\"string\",\"minLength\":1,\"maxLength\":2000000,\"format\":\"hex-color\"}"));
        cases.add(new Hostile(
                "big-string-too-long", "\"" + megabyte + "\"", "{\"type\":\"string\",\"maxLength\":999999}"));
        cases.add(new Hostile(
                "big-string-enum",
                "\"" + megabyte + "\"",
                "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"" + megabyte + "\"]}"));
        cases.add(new Hostile(
                "big-integer-string",
                "\"1" + "0".repeat(1_000_000) + "\"",
                "{\"type\":\"integer\",\"minimum\":5,\"enum\":[9223372036854775807]}"));
        cases.add(new Hostile(
                "big-number-string",
                "\"1" + "0".repeat(1_000_000) + ".5\"",
                "{\"type\":\"number\",\"maximum\":\"1" + "0".repeat(1_000_000) + "\"}"));
        cases.add(new Hostile(
                "big-list-unique",
                list(100_000, false),
                "{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"uniqueItems\":true}"));
        cases.add(new Hostile(
                "big-list-duplicate",
                list(100_000, true),
                "{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"uniqueItems\":true}"));
        cases.add(new Hostile(
                "big-scalar-list",
                "\"" + "a,".repeat(300_000) + "\"",
                "{\"type\":\"array\",\"items\":{\"type\":\"string\",\"maxLength\":1},\"uniqueItems\":true}"));
        cases.add(new Hostile(
                "big-object",
                object(100_000),
                "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"string\"},\"maxProperties\":100000}"));
        cases.add(new Hostile("big-enum", "100000", "{\"type\":\"integer\",\"enum\":" + list(100_000, false) + "}"));
        cases.add(new Hostile("deep-valid", nested(DEPTH, "1"), nestedItems(DEPTH, "{\"type\":\"integer\"}")));
        cases.add(new Hostile("deep-invalid", nested(DEPTH, "\"x\""), nestedItems(DEPTH, "{\"type\":\"integer\"}")));
        cases.add(new Hostile("deep-objects", nestedObjects(DEPTH, "true"), nestedProperties(DEPTH)));
        cases.add(new Hostile("wide-any-of", "\"x\"", anyOf(1_000)));
        cases.add(new Hostile("deep-any-of-enum", "\"x\"", nestedAnyOf(8)));
        return cases;
    }

    /** [0,1,...,n-1], or with its last item a copy of the first. */
    static String list(int n, boolean duplicate) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            out.append(i > 0 ? "," : "").append(duplicate && i == n - 1 ? 0 : i);
        }
        return out.append(']').toString();
    }

    static String object(int n) {
        StringBuilder out = new StringBuilder("{");
        for (int i = 0; i < n; i++) {
            out.append(i > 0 ? "," : "").append("\"k").append(i).append("\":\"v\"");
        }
        return out.append('}').toString();
    }

    static String nested(int depth, String leaf) {
        return "[".repeat(depth) + leaf + "]".repeat(depth);
    }

    static String nestedItems(int depth, String leaf) {
        return "{\"type\":\"array\",\"items\":".repeat(depth) + leaf + "}".repeat(depth);
    }

    static String nestedObjects(int depth, String leaf) {
        return "{\"a\":".repeat(depth) + leaf + "}".repeat(depth);
    }

    static String nestedProperties(int depth) {
        return "{\"type\":\"object\",\"properties\":{\"a\":".repeat(depth) + "{\"type\":\"integer\"}"
                + "}}".repeat(depth);
    }

    static String anyOf(int n) {
        StringBuilder out = new StringBuilder("{\"anyOf\":[");
        for (int i = 0; i < n; i++) {
            out.append(i > 0 ? "," : "").append("{\"title\":\"T").append(i).append("\",\"type\":\"integer\"}");
        }
        return out.append("]}").toString();
    }

    /**
     * anyOf nested {@code depth} times, each level with an enum: WordPress validates the value again to sanitise it for
     * every level's enum, as this library does, so the work doubles with each level (schemas this deep are not met).
     */
    static String nestedAnyOf(int depth) {
        String schema = "{\"type\":\"string\",\"enum\":[\"x\"]}";
        for (int i = 0; i < depth; i++) {
            schema = "{\"anyOf\":[{\"type\":\"integer\"}," + schema + "],\"enum\":[\"x\"]}";
        }
        return schema;
    }
}
