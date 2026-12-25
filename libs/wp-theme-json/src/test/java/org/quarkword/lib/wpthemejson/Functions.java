package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The library's side of each driver function: {@link #ours} answers a parity case as the driver answers it, and
 * {@link #comparable} brings both answers to one text (PHP's array shapes, key order kept).
 */
final class Functions {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Functions() {}

    /** The library's answer to {@code fn} with the arguments {@code in}. */
    static JsonNode ours(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        return switch (fn) {
            case "migrate" -> ThemeJsonSchema.migrate(in.path("data"), origin(in));
            case "construct" ->
                in.has("data")
                        ? environment.create(in.get("data"), origin(in)).rawData()
                        : environment.empty().rawData();
            case "meta" ->
                environment
                        .metadata(in.path("block").asText())
                        .map(Functions::metadata)
                        .orElse(NODES.nullNode());
            case "decode" -> decoded(PhpArrays.decode(in.path("text").textValue()));
            case "php_string" -> phpString(in.path("value"));
            case "php_round" ->
                typed(NODES.numberNode(PhpText.round(
                        in.path("value").doubleValue(), in.path("places").intValue())));
            default -> construction(fn, in, environment);
        };
    }

    // construction

    /** The decode warning WordPress raises for a theme file, with the file path written as {@code <path>}. */
    static final String FILE_WARNING =
            "wp_trigger_error(wp_json_file_decode): Error when decoding a JSON file at path <path>: ";

    private static JsonNode construction(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        return switch (fn) {
            case "spacing" ->
                in.has("scale")
                        ? SpacingSizes.compute(
                                in.get("scale"),
                                environment.sanitizeTitle(),
                                environment.limits(),
                                new java.util.ArrayList<>())
                        : SpacingSizes.merge(in.path("base"), in.path("incoming"));
            case "viewport_queries" -> {
                ObjectNode out = NODES.objectNode();
                Viewports.mediaQueries(in.path("viewport")).forEach(out::put);
                yield out;
            }
            case "decode_file" -> {
                ThemeJsonFiles.Decoded decoded =
                        ThemeJsonFiles.decode(in.path("text").textValue());
                ObjectNode out = NODES.objectNode();
                out.set("data", environment.create(decoded.data(), Origin.THEME).rawData());
                ArrayNode warnings = out.putArray("warnings");
                decoded.warnings().forEach(w -> warnings.add(FILE_WARNING + w));
                yield out;
            }
            default -> merging(fn, in, environment);
        };
    }

    // merge

    private static JsonNode merging(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        if (!fn.equals("merge")) {
            throw new IllegalArgumentException("no library function for " + fn);
        }
        ThemeJson result = environment.empty();
        ArrayNode steps = NODES.arrayNode();
        for (JsonNode doc : in.path("docs")) {
            Origin origin = doc.has("origin") ? Origin.of(doc.get("origin").asText()) : Origin.THEME;
            result = result.merge(environment.create(doc.get("data"), origin));
            ObjectNode step = steps.addObject();
            step.set("raw", result.rawData());
            step.set("settings", result.settings());
            step.set("data", result.data());
        }
        return steps;
    }

    private static Origin origin(ObjectNode in) {
        return in.has("origin") ? Origin.of(in.get("origin").asText()) : Origin.THEME;
    }

    /** One answer as a comparable text: {@link PhpArrays#canonical} written out, key order kept. */
    static String comparable(JsonNode value) {
        try {
            return OracleJson.MAPPER.writeValueAsString(PhpArrays.canonical(value));
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The block metadata as WordPress's array holds it, in WordPress's key order. */
    static JsonNode metadata(BlockMetadata m) {
        ObjectNode out = NODES.objectNode();
        out.put("selector", m.selector());
        ObjectNode selectors = out.putObject("selectors");
        m.selectors().forEach(selectors::set);
        ObjectNode elements = out.putObject("elements");
        m.elements().forEach(elements::put);
        if (m.duotone() != null) {
            out.put("duotone", m.duotone());
        }
        if (!m.styleVariations().isEmpty()) {
            ObjectNode variations = out.putObject("styleVariations");
            m.styleVariations().forEach(variations::put);
        }
        if (m.states() != null) {
            out.set("states", m.states());
        }
        return out;
    }

    private static JsonNode decoded(PhpArrays.Decoded decoded) {
        ObjectNode out = NODES.objectNode();
        out.set("value", decoded.value().map(Functions::typed).orElse(NODES.nullNode()));
        out.put("error", decoded.error().orElse("No error"));
        return out;
    }

    private static JsonNode phpString(JsonNode value) {
        ObjectNode out = NODES.objectNode();
        out.put("string", PhpArrays.toPhpString(value));
        out.put(
                "json",
                value.isFloatingPointNumber() ? PhpText.json(value.doubleValue()) : PhpArrays.toPhpString(value));
        return out;
    }

    /**
     * A decoded value in the driver's typed form: {@code ["a", [[key, value]...]]} with keys {@code ["i", n]} or
     * {@code ["s", text]}, {@code ["i", digits]}, {@code ["f", IEEE 754 bits in hex]}, {@code ["s", text]},
     * {@code ["b", flag]}, {@code ["n"]}.
     */
    static JsonNode typed(JsonNode v) {
        ArrayNode out = NODES.arrayNode();
        if (v.isObject() || v.isArray()) {
            out.add("a");
            ArrayNode entries = out.addArray();
            if (v.isArray()) {
                for (int i = 0; i < v.size(); i++) {
                    entries.addArray()
                            .add(NODES.arrayNode().add("i").add(Integer.toString(i)))
                            .add(typed(v.get(i)));
                }
            } else {
                for (Iterator<Map.Entry<String, JsonNode>> it = v.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    ArrayNode key = NODES.arrayNode()
                            .add(isIntegerKey(e.getKey()) ? "i" : "s")
                            .add(e.getKey());
                    entries.addArray().add(key).add(typed(e.getValue()));
                }
            }
        } else if (v.isIntegralNumber() && v.canConvertToLong()) {
            out.add("i").add(Long.toString(v.longValue()));
        } else if (v.isNumber()) {
            out.add("f").add(String.format(Locale.ROOT, "%016x", Double.doubleToRawLongBits(v.doubleValue())));
        } else if (v.isTextual()) {
            out.add("s").add(v.textValue());
        } else if (v.isBoolean()) {
            out.add("b").add(v.booleanValue());
        } else {
            out.add("n");
        }
        return out;
    }

    /** PHP turns a key that is a canonical decimal integer within 64 bits into an integer key. */
    static boolean isIntegerKey(String key) {
        if (key.isEmpty() || key.equals("-0") || key.equals("-")) {
            return false;
        }
        int start = key.charAt(0) == '-' ? 1 : 0;
        if (start == key.length() || (key.charAt(start) == '0' && key.length() > start + 1)) {
            return false;
        }
        for (int i = start; i < key.length(); i++) {
            if (key.charAt(i) < '0' || key.charAt(i) > '9') {
                return false;
            }
        }
        try {
            Long.parseLong(key);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
