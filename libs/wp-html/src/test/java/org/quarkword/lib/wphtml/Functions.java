package org.quarkword.lib.wphtml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.quarkword.lib.wpkses.Kses;

/** QuarkWord's answer for a case, in the JSON shape the php driver returns for the same {@code fn}. */
final class Functions {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Functions() {}

    static JsonNode ours(String fn, JsonNode in, JsonNode args) {
        return switch (fn) {
            // Task 1
            case "is_void" -> isVoid(in);
            case "script" -> script(in);
            default -> throw new IllegalArgumentException("unknown fn " + fn);
        };
    }

    /** Every {@code fn} that {@link #ours} dispatches; each task adds its own. */
    static final Set<String> FNS = Set.of(
            // Task 1
            "is_void", "script");

    /** WP_HTML_Processor::is_void over a list of names. */
    private static JsonNode isVoid(JsonNode in) {
        ArrayNode out = NODES.arrayNode();
        in.forEach(name -> out.add(HtmlElements.isVoid(name.asText())));
        return out;
    }

    /** {"html", "ops", "uri_attributes_add"?}: the results of the ops, in order, on one processor. */
    private static JsonNode script(JsonNode in) {
        HtmlTagProcessor p = new HtmlTagProcessor(in.get("html").asText(), kses(in.get("uri_attributes_add")));
        ArrayNode out = NODES.arrayNode();
        for (JsonNode op : in.get("ops")) {
            out.add(op(p, op));
        }
        return out;
    }

    /** Kses.wordPress(), or a Kses whose URI attributes are WordPress's plus {@code additions}. */
    private static Kses kses(JsonNode additions) {
        if (additions == null || additions.isNull()) {
            return Kses.wordPress();
        }
        List<String> uri = new ArrayList<>(Kses.wordPress().uriAttributes());
        additions.forEach(name -> uri.add(name.asText()));
        return Kses.builder().uriAttributes(uri).build();
    }

    /** One op, [name, args...], on the processor; its result in WordPress's JSON shape. */
    private static JsonNode op(HtmlTagProcessor p, JsonNode op) {
        String name = op.get(0).asText();
        return switch (name) {
            // Task 1
            case "html" -> NODES.textNode(p.getUpdatedHtml());
            case "string" -> NODES.textNode(p.toString());
            default -> throw new IllegalArgumentException("unknown op " + name);
        };
    }
}
