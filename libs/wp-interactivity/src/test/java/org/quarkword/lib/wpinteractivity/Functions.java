package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;
import org.quarkword.lib.phpjson.PhpNumbers;

/**
 * The library's side of each parity function of {@code src/test/php/interactivity-driver.php}: a case in, an answer
 * with the driver's aspects ({@code out}, {@code returns}, {@code data}, {@code dataJson}, {@code notices}) out.
 */
final class Functions {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final Set<PhpJson.Flag> QUOTE =
            EnumSet.of(PhpJson.Flag.UNESCAPED_SLASHES, PhpJson.Flag.UNESCAPED_UNICODE);

    /** The site's home URL in the driver's boot. */
    static final String HOME = "http://example.org";

    private Functions() {}

    /** The answer to one case, with the aspects the driver prints. */
    static ObjectNode ours(JsonNode c) {
        String uri = c.path("uri").asText("/");
        boolean https = c.path("https").asBoolean(false);
        Interactivity api = new Interactivity(InteractivityOptions.unlimited(() -> SelfLink.of(HOME, uri, https)));
        ObjectNode answer = NODES.objectNode();
        answer.putNull("out");
        ArrayNode returns = answer.putArray("returns");
        for (JsonNode step : c.path("steps")) {
            String kind = step.get(0).asText();
            String ns = step.get(1).asText();
            JsonNode value = live(step.get(2), ns);
            switch (kind) {
                case "state" -> returns.add(shape(api.state(ns, object(value))));
                case "config" -> returns.add(shape(api.config(ns, object(value))));
                case "mergeState" -> api.mergeState(ns, value);
                case "mergeConfig" -> api.mergeConfig(ns, value);
                default -> throw new IllegalArgumentException("unknown step " + kind);
            }
        }
        switch (c.path("fn").asText()) {
            case "merge" -> {}
            case "context_attr" -> {
                Optional<String> ns =
                        c.has("namespace") ? Optional.of(c.get("namespace").asText()) : Optional.empty();
                answer.put("out", ContextAttribute.of(live(c.get("context"), ""), ns));
            }
            case "self_link" -> answer.put("out", SelfLink.of(c.path("home").asText(HOME), uri, https));
            case "process" -> {
                if (c.has("htmls")) {
                    ArrayNode outs = answer.putArray("out");
                    for (JsonNode html : c.get("htmls")) {
                        outs.add(api.processDirectives(html.asText()));
                    }
                } else {
                    answer.put("out", api.processDirectives(c.get("html").asText()));
                }
            }
            default ->
                throw new IllegalArgumentException("unknown fn " + c.path("fn").asText());
        }
        Optional<ObjectNode> data = api.clientData();
        answer.put("data", data.map(Functions::shape).orElse(null));
        answer.put("dataJson", api.clientDataJson().orElse(null));
        ArrayNode notices = answer.putArray("notices");
        for (Notice notice : api.notices()) {
            notices.addArray().add(notice.function()).add(notice.message());
        }
        return answer;
    }

    /**
     * For the processing tests: an instance with WordPress's limits whose namespace {@code qw} holds {@code stateJson}
     * (a JSON object, {@code {"qw:derived": recipe}} values as derived values, see {@link #derived}); none when null.
     */
    static Interactivity processing(String stateJson) {
        Interactivity api = new Interactivity(InteractivityOptions.unlimited(() -> HOME + "/"));
        if (stateJson != null) {
            api.state("qw", object(live(json(stateJson), "qw")));
        }
        return api;
    }

    /** The JSON text read as {@code json_decode($text, true)} reads it. */
    static JsonNode json(String text) {
        return PhpJson.decode(text).value().orElseThrow();
    }

    /** The markup inside {@code <div data-wp-interactive="qw">}. */
    static String wrap(String inner) {
        return "<div data-wp-interactive=\"qw\">" + inner + "</div>";
    }

    /** {@code n} nested contexts, the outer one {@code {"top":"T"}}, two texts at the bottom. */
    static String deepContexts(int n) {
        return wrap("<div data-wp-context='{\"top\":\"T\"}'>"
                + "<div data-wp-context='{\"d\":1}'>".repeat(n - 1)
                + "<p data-wp-text=\"context.top\">.</p><p data-wp-text=\"context.d\">.</p>"
                + "</div>".repeat(n));
    }

    /** One paragraph binding {@code n} attributes {@code a0}, {@code a1}... to {@code state.s}. */
    static String manySuffixes(int n) {
        StringBuilder p = new StringBuilder("<p");
        for (int i = 0; i < n; i++) {
            p.append(" data-wp-bind--a").append(i).append("=\"state.s\"");
        }
        return wrap(p.append(">x</p>").toString());
    }

    /** {@code n} nested divs with a text at the bottom. */
    static String deepDivs(int n) {
        return wrap("<div>".repeat(n) + "<p data-wp-text=\"state.x\">p</p>" + "</div>".repeat(n));
    }

    /** {@code n} nested JSON objects {@code {"a":...}} around {@code "x"}. */
    static String deepJson(int n) {
        return "{\"a\":".repeat(n - 1) + "{\"a\":\"x\"}" + "}".repeat(n - 1);
    }

    /** The messages of the instance's notices, in order. */
    static java.util.List<String> messages(Interactivity api) {
        return api.notices().stream().map(Notice::message).toList();
    }

    /** A PHP array value as the object node {@link Interactivity#state} takes: a list's indexes become keys. */
    static ObjectNode object(JsonNode array) {
        if (array instanceof ObjectNode object) {
            return object;
        }
        ObjectNode keyed = NODES.objectNode();
        for (int i = 0; i < array.size(); i++) {
            keyed.set(Integer.toString(i), array.get(i));
        }
        return keyed;
    }

    /**
     * The value with every {@code {"qw:derived": recipe}} replaced by its {@link DerivedState}, as the driver
     * replaces it by a closure; {@code ns} is the namespace of the step that holds it.
     */
    static JsonNode live(JsonNode value, String ns) {
        if (value.isObject() && value.size() == 1 && value.path("qw:derived").isTextual()) {
            return DerivedState.value(derived(value.get("qw:derived").asText(), ns));
        }
        if (value.isArray()) {
            ArrayNode out = NODES.arrayNode();
            value.forEach(v -> out.add(live(v, ns)));
            return out;
        }
        if (value.isObject()) {
            ObjectNode out = NODES.objectNode();
            value.properties().forEach(e -> out.set(e.getKey(), live(e.getValue(), ns)));
            return out;
        }
        return value;
    }

    /** The function a recipe stands for (see the driver). */
    static DerivedState derived(String recipe, String ns) {
        int colon = recipe.indexOf(':');
        String kind = colon < 0 ? recipe : recipe.substring(0, colon);
        String arg = colon < 0 ? "" : recipe.substring(colon + 1);
        return switch (kind) {
            case "const" -> {
                JsonNode value = decoded(arg);
                yield context -> value;
            }
            case "throw" ->
                context -> {
                    throw new Exception("derived state that throws");
                };
            case "context" -> context -> orNull(PhpMerge.get(context.context(), arg));
            case "state" -> context -> orNull(PhpMerge.get(context.state(), arg));
            case "write" -> {
                int split = arg.indexOf(':');
                String key = split < 0 ? arg : arg.substring(0, split);
                JsonNode value = decoded(split < 0 ? "" : arg.substring(split + 1));
                yield context -> {
                    ObjectNode data = NODES.objectNode();
                    data.set(key, value);
                    context.state(ns, data);
                    return NODES.textNode("written");
                };
            }
            case "count" -> {
                int[] calls = {0};
                yield context -> NODES.numberNode(++calls[0]);
            }
            case "element" ->
                context -> context.element()
                        .<JsonNode>map(attributes -> NODES.textNode(String.join(",", attributes.keySet())))
                        .orElse(NODES.nullNode());
            default -> throw new IllegalArgumentException("unknown recipe " + recipe);
        };
    }

    private static JsonNode decoded(String json) {
        return PhpJson.decode(json).value().orElse(NODES.nullNode());
    }

    private static JsonNode orNull(JsonNode value) {
        return value == null ? NODES.nullNode() : value;
    }

    /** A value as the driver's {@code qwi_shape} writes the PHP value it stands for. */
    static String shape(JsonNode value) {
        StringBuilder out = new StringBuilder();
        shape(value, out);
        return out.toString();
    }

    private static void shape(JsonNode value, StringBuilder out) {
        if (DerivedState.of(value).isPresent() || PhpJson.isEmptyObject(value)) {
            out.append("{closure}");
        } else if (value.isArray() || value.isObject()) {
            out.append('[');
            boolean first = true;
            for (Iterator<Map.Entry<String, JsonNode>> it = PhpMerge.entries(value); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                if (!first) {
                    out.append(',');
                }
                first = false;
                out.append(intKey(e.getKey()) ? e.getKey() : quote(e.getKey())).append("=>");
                shape(e.getValue(), out);
            }
            out.append(']');
        } else if (value.isTextual()) {
            out.append(quote(value.textValue()));
        } else if (value.isIntegralNumber() && value.canConvertToLong()) {
            out.append("i:").append(value.longValue());
        } else if (value.isNumber()) {
            double d = value.doubleValue();
            out.append("d:")
                    .append(
                            Double.isNaN(d)
                                    ? "NAN"
                                    : Double.isInfinite(d) ? (d > 0 ? "INF" : "-INF") : PhpNumbers.jsonFloat(d));
        } else if (value.isBoolean()) {
            out.append(value.booleanValue());
        } else if (value.isNull()) {
            out.append("null");
        } else {
            out.append('{').append(value.getNodeType()).append('}');
        }
    }

    private static String quote(String text) {
        return PhpJson.encode(NODES.textNode(text), QUOTE).orElseThrow();
    }

    /** Whether PHP turns the string key into an integer key: a canonical decimal within 64 bits. */
    static boolean intKey(String key) {
        int start = key.startsWith("-") ? 1 : 0;
        if (key.length() == start || key.length() - start > 19) {
            return false;
        }
        if (key.charAt(start) == '0' && (key.length() > start + 1 || start == 1)) {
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
