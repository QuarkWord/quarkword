package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.StoreTest.NODES;
import static org.quarkword.lib.wpinteractivity.StoreTest.api;
import static org.quarkword.lib.wpinteractivity.StoreTest.data;
import static org.quarkword.lib.wpinteractivity.StoreTest.obj;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * The client data WordPress's {@code filter_script_module_interactivity_data} gives and its module data body. Expected
 * bytes are WordPress's, from runs of the filter and {@code wp_json_encode} with the module data flags.
 */
class ClientDataTest {

    private static JsonNode derived(int value) {
        return DerivedState.value(context -> NODES.numberNode(value));
    }

    @Test
    void ia43ConfigFirstThenStateThenDerived() {
        Interactivity api = api();
        api.state("z/last", obj("{\"k\":1}"));
        api.config("c/one", obj("{\"x\":true}"));
        api.state("core/tabs", obj("{\"0\":[\"a\"],\"1\":[\"b\",\"c\"]}"));
        api.state("rev", obj("{\"1\":\"one\",\"0\":\"zero\"}"));
        api.state("empty", obj("{}"));
        api.config("emptyc", obj("{}"));
        ObjectNode first = NODES.objectNode();
        first.set("d", derived(1));
        first.set("e", derived(2));
        api.state("a/first", first);
        api.config("a/first", obj("{\"y\":[]}"));
        // state.d evaluated twice by the walk is listed once; e, never evaluated, is not listed
        assertThat(api.processDirectives("<div data-wp-interactive=\"a/first\"><i data-wp-text=\"state.d\">.</i>"
                        + "<i data-wp-text=\"state.d\">.</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"a/first\"><i data-wp-text=\"state.d\">1</i>"
                        + "<i data-wp-text=\"state.d\">1</i></div>");
        // WordPress's answer
        assertThat(data(api))
                .isEqualTo("{\"config\":{\"c/one\":{\"x\":true},\"a/first\":{\"y\":[]}},\"state\":{\"z/last\":"
                        + "{\"k\":1},\"core/tabs\":[[\"a\"],[\"b\",\"c\"]],\"rev\":{\"1\":\"one\",\"0\":\"zero\"},"
                        + "\"a/first\":{\"d\":{},\"e\":{}}},\"derivedStateClosures\":{\"a/first\":[\"state.d\"]}}");
        ObjectNode tree = api.clientData().orElseThrow();
        assertThat(tree.fieldNames()).toIterable().containsExactly("config", "state", "derivedStateClosures");
        assertThat(tree.at("/state/core~1tabs").isArray()).isTrue();
        assertThat(PhpJson.isEmptyObject(tree.at("/state/a~1first/d"))).isTrue();
        // a derived value never evaluated prints {} and is not listed
        Interactivity never = api();
        ObjectNode state = NODES.objectNode();
        state.set("d", derived(1));
        state.put("x", 1);
        never.state("qw", state);
        assertThat(data(never)).isEqualTo("{\"state\":{\"qw\":{\"d\":{},\"x\":1}}}");
        // derived values below lists and maps, and in config
        Interactivity below = api();
        ObjectNode values = NODES.objectNode();
        values.putArray("l").add(derived(1)).add(1);
        values.putObject("m").putObject("in").set("f", derived(1));
        values.set("only", derived(1));
        below.state("qw", values);
        ObjectNode config = NODES.objectNode();
        config.set("cf", derived(1));
        below.config("qw", config);
        assertThat(data(below))
                .isEqualTo("{\"config\":{\"qw\":{\"cf\":{}}},\"state\":{\"qw\":{\"l\":[{},1],\"m\":{\"in\":{\"f\":{}}},"
                        + "\"only\":{}}}}");
    }

    @Test
    void ia43EmptyNamespacesDropped() {
        // namespaces in first-creation order, an empty one dropped until it is filled
        Interactivity order = api();
        order.state("b", obj("{\"x\":1}"));
        order.state("a", obj("{\"x\":2}"));
        order.state("b", obj("{\"y\":3}"));
        order.config("z", obj("{\"c\":1}"));
        order.config("a", obj("{\"c\":2}"));
        assertThat(data(order))
                .isEqualTo("{\"config\":{\"z\":{\"c\":1},\"a\":{\"c\":2}},\"state\":{\"b\":{\"x\":1,\"y\":3},"
                        + "\"a\":{\"x\":2}}}");
        Interactivity filled = api();
        filled.state("e", obj("{}"));
        filled.state("f", obj("{\"x\":1}"));
        filled.state("e", obj("{\"y\":1}"));
        assertThat(data(filled)).isEqualTo("{\"state\":{\"e\":{\"y\":1},\"f\":{\"x\":1}}}");
        Interactivity after = api();
        after.state("qw", obj("{\"a\":1}"));
        after.config("qw", obj("{\"c\":1}"));
        assertThat(data(after)).isEqualTo("{\"config\":{\"qw\":{\"c\":1}},\"state\":{\"qw\":{\"a\":1}}}");
    }

    @Test
    void ia43NothingWhenAllEmpty() {
        // empty stores print nothing
        Interactivity api = api();
        assertThat(api.clientData()).isEmpty();
        assertThat(api.clientDataJson()).isEmpty();
        api.state("qw", obj("{}"));
        api.config("qw", obj("{}"));
        assertThat(api.clientData()).isEmpty();
        assertThat(api.clientDataJson()).isEmpty();
    }

    @Test
    void ia45ModuleDataBytes() {
        // only < and > escaped; &, ', /, non-ASCII and U+2028/2029 raw; " as \"; 1.0 as 1; [] for empty
        Interactivity api = api();
        ObjectNode state = NODES.objectNode();
        state.put("s", "</script><script>alert(1)</script> <!-- & ' \" \u00e9 / \u2028\u2029 \ud83d\ude00");
        state.put("n", 1.0);
        state.putArray("list").add("a");
        state.putObject("obj");
        api.state("qw", state);
        api.config("qw", obj("{\"c\":\"</script>\"}"));
        assertThat(api.clientDataJson())
                .contains("{\"config\":{\"qw\":{\"c\":\"\\u003C/script\\u003E\"}},\"state\":{\"qw\":{\"s\":"
                        + "\"\\u003C/script\\u003E\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E \\u003C!-- & ' "
                        + "\\\" \u00e9 / \u2028\u2029 \ud83d\ude00\",\"n\":1,\"list\":[\"a\"],\"obj\":[]}}}");
        // the numbers WordPress writes
        Interactivity numbers = api();
        numbers.state(
                "qw",
                obj("{\"a\":0,\"b\":-1,\"c\":1.5,\"d\":0.30000000000000004,\"e\":1e25,\"f\":-0.0,"
                        + "\"g\":9223372036854775807,\"j\":1e-7,\"k\":true,\"m\":null}"));
        assertThat(data(numbers))
                .isEqualTo("{\"state\":{\"qw\":{\"a\":0,\"b\":-1,\"c\":1.5,\"d\":0.30000000000000004,\"e\":1.0e+25,"
                        + "\"f\":-0,\"g\":9223372036854775807,\"j\":1.0e-7,\"k\":true,\"m\":null}}}");
    }

    @Test
    void ia46InfEmptiesTheWholeBody() {
        // INF in one namespace empties the body; config and every other namespace are lost with it
        Interactivity api = api();
        ObjectNode state = NODES.objectNode();
        state.put("scale", Double.POSITIVE_INFINITY);
        state.put("ok", 1);
        api.state("qw", state);
        api.config("qw", obj("{\"c\":1}"));
        api.state("other", obj("{\"fine\":true}"));
        assertThat(api.clientDataJson()).contains("");
        assertThat(api.clientData()).isPresent();
        // infinities in config or below a list, and NaN, fail the same way
        Interactivity config = api();
        config.state("a", obj("{\"ok\":1}"));
        config.config("b", (ObjectNode) NODES.objectNode().put("scale", Double.POSITIVE_INFINITY));
        assertThat(config.clientDataJson()).contains("");
        Interactivity list = api();
        list.state("a", obj("{\"ok\":1}"));
        ObjectNode negative = NODES.objectNode();
        negative.putArray("l").add(1).add(Double.NEGATIVE_INFINITY);
        list.state("b", negative);
        assertThat(list.clientDataJson()).contains("");
        Interactivity nan = api();
        nan.state("a", (ObjectNode) NODES.objectNode().put("n", Double.NaN));
        assertThat(nan.clientDataJson()).contains("");
    }

    @Test
    void ib29HostileUrlStaysInside() {
        // the router url of the request /?q=</script><x>"'&a=%3C%2Fscript%3E<U+2028>
        Interactivity api = api();
        String url = SelfLink.of("http://example.org", "/?q=</script><x>\"'&a=%3C%2Fscript%3E\u2028", false);
        api.state("core/router", (ObjectNode) NODES.objectNode().put("url", url));
        assertThat(api.clientDataJson())
                .contains("{\"state\":{\"core/router\":{\"url\":\"http://example.org/?q=\\u003C/script\\u003E"
                        + "\\u003Cx\\u003E\\\"'&a=%3C%2Fscript%3E\u2028\"}}}");
    }

    @Test
    void hostileStateStaysInsideTheElement() {
        List<String> hostile = List.of(
                "</script><!--",
                "</SCRIPT >",
                "<script>alert(1)</script>",
                "<!-- -->",
                "\"",
                "'",
                "&",
                "&lt;/script&gt;",
                "\u2028\u2029",
                "javascript:alert(1)",
                "onclick",
                "onload=\"x()\"",
                "]]></script>",
                "\\u003C/script\\u003E",
                "</scr" + "ipt>".repeat(3),
                "x".repeat(1 << 20) + "</script>");
        Interactivity api = api();
        ObjectNode state = NODES.objectNode();
        ObjectNode config = NODES.objectNode();
        for (int i = 0; i < hostile.size(); i++) {
            String text = hostile.get(i);
            state.put("v" + i, text);
            state.put(text.length() > 100 ? "long" + i : text, "k" + i);
            state.putObject("n" + i).putArray(text.length() > 100 ? "l" : text).add(text);
            config.put("c" + i, text);
            config.put(text.length() > 100 ? "longc" + i : text + "c", text);
        }
        api.state("qw", state);
        api.state("</script><script>", state);
        api.config("qw", config);
        String body = api.clientDataJson().orElseThrow();
        assertThat(body).hasSizeGreaterThan(1 << 21);
        String lower = body.toLowerCase(Locale.ROOT);
        assertThat(lower).doesNotContain("</script").doesNotContain("<script").doesNotContain("<!--");
        assertThat(body).doesNotContain("<").doesNotContain(">");
        // every string comes back whole when the body is read as JSON
        assertThat(PhpJson.decode(body)
                        .value()
                        .orElseThrow()
                        .at("/config/qw/c0")
                        .asText())
                .isEqualTo("</script><!--");
    }

    @Test
    void loneSurrogatesAreWrittenAsTheirEscapes() {
        // WordPress's encoder writes "?" for invalid UTF-8; a Java string cannot hold invalid UTF-8, and a lone
        // surrogate in one is written as its escape (a difference the README lists)
        Interactivity api = api();
        api.state("qw", (ObjectNode) NODES.objectNode().put("s", "ok\ud800").put("k", "a\udc00b"));
        assertThat(api.clientDataJson()).contains("{\"state\":{\"qw\":{\"s\":\"ok\\ud800\",\"k\":\"a\\udc00b\"}}}");
    }
}
