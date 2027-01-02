package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.phpjson.PhpJson;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The store's merge (WordPress's {@code array_replace_recursive}), its namespaces and its copies. Expected bytes are
 * WordPress's, from runs of its {@code wp_interactivity_state} and {@code wp_interactivity_config}.
 */
class StoreTest {

    static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** A closure returning "F", as the runs' state held one. */
    static final JsonNode F = DerivedState.value(context -> NODES.textNode("F"));

    static Interactivity api() {
        return new Interactivity(InteractivityOptions.defaults(() -> "http://example.org/"));
    }

    static ObjectNode obj(String json) {
        try {
            return (ObjectNode) OracleJson.MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /** A value written as WordPress's module data writes it (a closure as {@code {}}). */
    static String json(JsonNode value) {
        return PhpJson.encode(PhpMerge.forOutput(value), ClientData.FLAGS).orElse("<fails>");
    }

    static String data(Interactivity api) {
        return api.clientDataJson().orElse("<nothing>");
    }

    @Test
    void ia42NestedMapsMergePerKey() {
        Interactivity api = api();
        ObjectNode first = obj("{\"a\":{\"b\":1,\"c\":2},\"l\":[1,2,3],\"s\":\"scalar\",\"arr\":{\"x\":1},"
                + "\"cl\":0,\"toCl\":{\"y\":1},\"n\":\"v\",\"m\":{\"k\":1}}");
        // a placeholder keeps the key's place; the closure replaces it
        first.set("cl", F);
        api.state("qw", first);
        ObjectNode second = obj("{\"a\":{\"c\":3},\"l\":[9],\"s\":{\"now\":\"array\"},\"arr\":\"now-scalar\","
                + "\"cl\":{\"z\":1},\"toCl\":0,\"n\":null,\"m\":{}}");
        second.set("toCl", F);
        ObjectNode merged = api.state("qw", second);
        // WordPress's answers: the merged namespace and the client data
        assertThat(json(merged))
                .isEqualTo("{\"a\":{\"b\":1,\"c\":3},\"l\":[9,2,3],\"s\":{\"now\":\"array\"},\"arr\":\"now-scalar\","
                        + "\"cl\":{\"z\":1},\"toCl\":{},\"n\":null,\"m\":{\"k\":1}}");
        assertThat(data(api))
                .isEqualTo("{\"state\":{\"qw\":{\"a\":{\"b\":1,\"c\":3},\"l\":[9,2,3],\"s\":{\"now\":\"array\"},"
                        + "\"arr\":\"now-scalar\",\"cl\":{\"z\":1},\"toCl\":{},\"n\":null,\"m\":{\"k\":1}}}}");
        // new keys go last, the keys already there keep their place
        assertThat(json(mergeOf("{\"a\":1,\"b\":2}", "{\"c\":3,\"a\":9}"))).isEqualTo("{\"a\":9,\"b\":2,\"c\":3}");
        assertThat(json(mergeOf(
                        "{\"a\":{\"b\":{\"c\":[1,2],\"d\":1}}}", "{\"a\":{\"b\":{\"c\":{\"1\":\"y\"},\"e\":2}}}")))
                .isEqualTo("{\"a\":{\"b\":{\"c\":[1,\"y\"],\"d\":1,\"e\":2}}}");
        // config merges as state does
        Interactivity config = api();
        assertThat(json(config.config("qw", obj("{\"a\":{\"b\":1},\"l\":[1,2]}"))))
                .isEqualTo("{\"a\":{\"b\":1},\"l\":[1,2]}");
        assertThat(json(config.config("qw", obj("{\"a\":{\"c\":2},\"l\":[9]}"))))
                .isEqualTo("{\"a\":{\"b\":1,\"c\":2},\"l\":[9,2]}");
        assertThat(data(config)).isEqualTo("{\"config\":{\"qw\":{\"a\":{\"b\":1,\"c\":2},\"l\":[9,2]}}}");
    }

    @Test
    void ia42ListsMergeByIndex() {
        // WordPress's answers
        assertThat(json(mergeOf("{\"l\":[1,2,3]}", "{\"l\":[9]}"))).isEqualTo("{\"l\":[9,2,3]}");
        assertThat(json(mergeOf("{\"l\":[1,2]}", "{\"l\":[7,8,9]}"))).isEqualTo("{\"l\":[7,8,9]}");
        assertThat(json(mergeOf("{\"l\":[1,2,3]}", "{\"l\":{\"5\":\"x\"}}")))
                .isEqualTo("{\"l\":{\"0\":1,\"1\":2,\"2\":3,\"5\":\"x\"}}");
        assertThat(json(mergeOf("{\"l\":[1,2]}", "{\"l\":{\"a\":1}}"))).isEqualTo("{\"l\":{\"0\":1,\"1\":2,\"a\":1}}");
        assertThat(json(mergeOf("{\"m\":{\"a\":1}}", "{\"m\":[\"z\"]}"))).isEqualTo("{\"m\":{\"a\":1,\"0\":\"z\"}}");
        // the parity tier's list-by-next-index, -negative and -leading-zero: the next index appends, others key
        assertThat(json(mergeOf("{\"l\":[1,2]}", "{\"l\":{\"2\":\"x\",\"0\":\"y\"}}")))
                .isEqualTo("{\"l\":[\"y\",2,\"x\"]}");
        assertThat(json(mergeOf("{\"l\":[1]}", "{\"l\":{\"-1\":\"x\"}}"))).isEqualTo("{\"l\":{\"0\":1,\"-1\":\"x\"}}");
        assertThat(json(mergeOf("{\"l\":[1,2]}", "{\"l\":{\"01\":\"x\"}}")))
                .isEqualTo("{\"l\":{\"0\":1,\"1\":2,\"01\":\"x\"}}");
        // a list inside a list merges by index too
        assertThat(json(mergeOf("{\"l\":[[1,2],[3]]}", "{\"l\":[[9],{\"1\":4}]}")))
                .isEqualTo("{\"l\":[[9,2],[3,4]]}");
    }

    @Test
    void ia42DerivedValueReplacesAndIsReplaced() {
        // a closure is a leaf that replaces and is replaced, never merged
        ObjectNode withList = obj("{\"d\":[1,2]}");
        assertThat(json(mergeOf(derived("d"), withList))).isEqualTo("{\"d\":[1,2]}");
        assertThat(json(mergeOf(obj("{\"l\":[1,2]}"), derived("l")))).isEqualTo("{\"l\":{}}");
        assertThat(json(mergeOf(derived("d"), obj("{\"d\":5}")))).isEqualTo("{\"d\":5}");
        assertThat(json(mergeOf(derived("d"), obj("{\"d\":[]}")))).isEqualTo("{\"d\":[]}");
        assertThat(json(mergeOf(derived("d"), obj("{\"d\":null}")))).isEqualTo("{\"d\":null}");
        ObjectNode inList = obj("{}");
        inList.putArray("l").add(F).add(1);
        assertThat(json(mergeOf(inList, obj("{\"l\":{\"1\":2}}")))).isEqualTo("{\"l\":[{},2]}");
        ObjectNode slot = obj("{}");
        slot.putArray("l").add(1).add(F);
        assertThat(json(mergeOf(slot, obj("{\"l\":{\"1\":{\"x\":1}}}")))).isEqualTo("{\"l\":[1,{\"x\":1}]}");
        ObjectNode nested = obj("{\"n\":{}}");
        ((ObjectNode) nested.get("n")).set("inner", F);
        assertThat(json(mergeOf(nested, obj("{\"n\":{\"inner\":{\"deep\":1}}}"))))
                .isEqualTo("{\"n\":{\"inner\":{\"deep\":1}}}");
        // the store holds the function itself, not a copy of it
        Interactivity api = api();
        api.state("qw", derived("d"));
        assertThat(api.stateValue("qw", "d").flatMap(DerivedState::of))
                .containsSame(DerivedState.of(F).orElseThrow());
    }

    @Test
    void ia42NullReplacesEmptyMergesNothing() {
        // WordPress's answers
        assertThat(json(mergeOf("{\"n\":\"v\"}", "{\"n\":null}"))).isEqualTo("{\"n\":null}");
        assertThat(json(mergeOf("{\"m\":{\"k\":1}}", "{\"m\":{}}"))).isEqualTo("{\"m\":{\"k\":1}}");
        assertThat(json(mergeOf("{\"m\":{\"k\":1}}", "{\"m\":[]}"))).isEqualTo("{\"m\":{\"k\":1}}");
        assertThat(json(mergeOf("{\"s\":\"x\"}", "{\"s\":[]}"))).isEqualTo("{\"s\":[]}");
        // an empty namespace alone prints nothing, an empty member prints
        Interactivity empty = api();
        assertThat(json(empty.state("qw", obj("{}")))).isEqualTo("[]");
        assertThat(empty.clientDataJson()).isEmpty();
        Interactivity member = api();
        member.state("qw", obj("{\"a\":[]}"));
        assertThat(data(member)).isEqualTo("{\"state\":{\"qw\":{\"a\":[]}}}");
    }

    @Test
    void ia5EmptyNamespaceNotices() {
        // "" and "0" are refused for state (data or not), never for config
        Interactivity api = api();
        assertThat(json(api.state("", obj("{}")))).isEqualTo("[]");
        assertThat(json(api.state("", obj("{\"a\":1}")))).isEqualTo("[]");
        assertThat(json(api.config("", obj("{}")))).isEqualTo("[]");
        assertThat(json(api.config("", obj("{\"a\":1}")))).isEqualTo("{\"a\":1}");
        assertThat(json(api.state("0", obj("{\"a\":1}")))).isEqualTo("[]");
        assertThat(json(api.config("0", obj("{\"b\":1}")))).isEqualTo("{\"b\":1}");
        assertThat(json(api.state(" ", obj("{\"c\":1}")))).isEqualTo("{\"c\":1}");
        api.state("0", obj("{}"));
        api.mergeState("", obj("{\"x\":1}"));
        assertThat(data(api)).isEqualTo("{\"config\":{\"\":{\"a\":1},\"0\":{\"b\":1}},\"state\":{\" \":{\"c\":1}}}");
        String function = "WP_Interactivity_API::state";
        assertThat(api.notices())
                .containsExactly(
                        new Notice(function, "The namespace should be a non-empty string."),
                        new Notice(function, "The namespace is required when state data is passed."),
                        new Notice(function, "The namespace is required when state data is passed."),
                        new Notice(function, "The namespace should be a non-empty string."),
                        new Notice(function, "The namespace is required when state data is passed."));
        assertThat(api.stateValue("")).isEmpty();
        assertThat(api.stateValue("0")).isEmpty();
    }

    @Test
    void ia43ListShapeOnGeneratedKeys() {
        // keys 0..n-1 in order print as a list, at the top of a namespace and below it
        String[][] shapes = {
            {"{\"0\":\"a\",\"1\":\"b\",\"2\":\"c\"}", "[\"a\",\"b\",\"c\"]"},
            {"{\"1\":\"b\",\"0\":\"a\"}", "{\"1\":\"b\",\"0\":\"a\"}"},
            {"{\"0\":\"a\",\"2\":\"c\"}", "{\"0\":\"a\",\"2\":\"c\"}"},
            {"{\"-1\":\"a\"}", "{\"-1\":\"a\"}"},
            {"{\"01\":\"a\"}", "{\"01\":\"a\"}"}
        };
        for (String[] shape : shapes) {
            Interactivity top = api();
            top.state("qw", obj(shape[0]));
            assertThat(data(top)).as("top %s", shape[0]).isEqualTo("{\"state\":{\"qw\":" + shape[1] + "}}");
            Interactivity below = api();
            below.state("qw", obj("{\"k\":" + shape[0] + "}"));
            assertThat(data(below)).as("below %s", shape[0]).isEqualTo("{\"state\":{\"qw\":{\"k\":" + shape[1] + "}}}");
        }
        // a config namespace "0" makes the config a list; a state namespace "1" alone does not
        Interactivity namespaces = api();
        namespaces.config("0", obj("{\"c\":1}"));
        namespaces.state("00", obj("{\"a\":1}"));
        namespaces.state("1", obj("{\"b\":2}"));
        assertThat(data(namespaces)).isEqualTo("{\"config\":[{\"c\":1}],\"state\":{\"00\":{\"a\":1},\"1\":{\"b\":2}}}");
        assertThat(namespaces.clientData().orElseThrow().get("config").isArray())
                .isTrue();
        // generated orders of the keys 0..n-1: only the ascending one is a list
        for (int n = 1; n <= 6; n++) {
            for (List<Integer> order : permutations(n)) {
                ObjectNode keys = NODES.objectNode();
                StringBuilder expected = new StringBuilder();
                boolean ascending = true;
                for (int i = 0; i < order.size(); i++) {
                    keys.put(Integer.toString(order.get(i)), order.get(i));
                    ascending &= order.get(i) == i;
                }
                for (int i = 0; i < order.size(); i++) {
                    expected.append(i == 0 ? "" : ",");
                    expected.append(ascending ? "" : "\"" + order.get(i) + "\":")
                            .append(order.get(i));
                }
                String printed = ascending ? "[" + expected + "]" : "{" + expected + "}";
                Interactivity api = api();
                api.state("qw", obj("{}").set("k", keys));
                assertThat(data(api)).as("order %s", order).isEqualTo("{\"state\":{\"qw\":{\"k\":" + printed + "}}}");
            }
        }
    }

    @Test
    void deepValuesDoNotOverflow() {
        // 100,000 nested objects built in code merge, copy and print within the bound
        int depth = 100_000;
        ObjectNode deep = NODES.objectNode();
        ObjectNode inner = deep;
        for (int i = 0; i < depth; i++) {
            inner = inner.putObject("a");
        }
        inner.put("leaf", 1);
        ObjectNode again = NODES.objectNode();
        inner = again;
        for (int i = 0; i < depth; i++) {
            inner = inner.putObject("a");
        }
        inner.put("other", 2);
        Interactivity api = api();
        long chars = 10L * depth;
        HostileInputTest.bounded("100,000 nested objects", chars, chars, () -> {
            api.mergeState("qw", deep);
            api.state("qw", again);
            api.config("qw", deep);
            return api.clientDataJson();
        });
        // more than 512 nested arrays: json_encode fails and WordPress prints an empty body
        assertThat(api.clientDataJson()).contains("");
        String[] path = new String[depth];
        java.util.Arrays.fill(path, "a");
        JsonNode bottom = api.stateValue("qw", path).orElseThrow();
        assertThat(bottom.get("leaf").intValue()).isEqualTo(1);
        assertThat(bottom.get("other").intValue()).isEqualTo(2);
        // under a namespace key 509 nested lists print, 510 do not (the data adds three arrays)
        Interactivity printed = api();
        printed.state("qw", obj("{}").set("a", lists(509)));
        assertThat(printed.clientDataJson().orElseThrow())
                .hasSize(1044)
                .satisfies(body -> assertThat(sha256(body))
                        .isEqualTo("698ac2c0a7912553891a70cd97d8baefdc7478befd3637ebda0abe39a63dc9e8"));
        Interactivity failed = api();
        failed.state("qw", obj("{}").set("a", lists(510)));
        assertThat(failed.clientDataJson()).contains("");
        assertThat(failed.clientData()).isPresent();
    }

    @Test
    void mergeIsInPlaceAndCopiesItsInput() {
        Interactivity api = api();
        ObjectNode data = obj("{\"a\":{\"b\":1},\"l\":[1]}");
        api.mergeState("qw", data);
        api.mergeConfig("qw", data);
        // the caller's node is copied in, the answers are copies out
        ((ObjectNode) data.get("a")).put("b", 99);
        ObjectNode answer = api.state("qw", obj("{}"));
        answer.put("x", 1);
        assertThat(data(api))
                .isEqualTo("{\"config\":{\"qw\":{\"a\":{\"b\":1},\"l\":[1]}},"
                        + "\"state\":{\"qw\":{\"a\":{\"b\":1},\"l\":[1]}}}");
        // a list merged in place: the top of the namespace becomes a list of PHP keys
        ArrayNode list = NODES.arrayNode().add(1).add(2);
        Interactivity top = api();
        top.mergeState("qw", list);
        top.mergeState("qw", obj("{\"2\":3}"));
        assertThat(data(top)).isEqualTo("{\"state\":{\"qw\":[1,2,3]}}");
        assertThatThrownBy(() -> top.mergeState("qw", NODES.textNode("x")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void stateValueReadsPhpKeys() {
        Interactivity api = api();
        ObjectNode state = obj("{\"list\":[\"x\",\"y\"],\"num\":{\"0\":\"zero-key\"},\"n\":null,\"s\":\"str\"}");
        state.set("d", F);
        api.state("qw", state);
        assertThat(api.stateValue("qw", "list", "1")).contains(NODES.textNode("y"));
        assertThat(api.stateValue("qw", "list", "01")).isEmpty();
        assertThat(api.stateValue("qw", "list", "-1")).isEmpty();
        assertThat(api.stateValue("qw", "num", "0")).contains(NODES.textNode("zero-key"));
        assertThat(api.stateValue("qw", "n")).contains(NODES.nullNode());
        assertThat(api.stateValue("qw", "s", "0")).isEmpty();
        assertThat(api.stateValue("qw", "d", "x")).isEmpty();
        assertThat(api.stateValue("qw", "missing")).isEmpty();
        assertThat(api.stateValue("other")).isEmpty();
        assertThat(json(api.stateValue("qw").orElseThrow()))
                .isEqualTo("{\"list\":[\"x\",\"y\"],\"num\":[\"zero-key\"],\"n\":null,\"s\":\"str\",\"d\":{}}");
        // a copy: changing it changes nothing
        ((ArrayNode) api.stateValue("qw", "list").orElseThrow()).add("z");
        assertThat(api.stateValue("qw", "list", "2")).isEmpty();
    }

    @Test
    void nonPhpValuesAreRefused() {
        Interactivity api = api();
        ObjectNode binary = obj("{\"ok\":1}");
        binary.put("b", new byte[] {1});
        assertThatThrownBy(() -> api.state("qw", binary)).isInstanceOf(IllegalArgumentException.class);
        ObjectNode pojo = obj("{\"ok\":1}");
        pojo.putPOJO("p", new Object());
        assertThatThrownBy(() -> api.config("qw", pojo)).isInstanceOf(IllegalArgumentException.class);
        assertThat(api.clientData()).isEmpty();
        ObjectNode empty = obj("{}");
        empty.set("o", PhpJson.emptyObject());
        api.state("qw", empty);
        assertThat(data(api)).isEqualTo("{\"state\":{\"qw\":{\"o\":{}}}}");
    }

    @Test
    void nullArgumentsThrow() {
        Interactivity api = api();
        ObjectNode data = obj("{}");
        assertThatThrownBy(() -> new Interactivity(null)).hasMessage("options");
        assertThatThrownBy(() -> api.state(null, data)).hasMessage("namespace");
        assertThatThrownBy(() -> api.state("qw", null)).hasMessage("data");
        assertThatThrownBy(() -> api.config(null, data)).hasMessage("namespace");
        assertThatThrownBy(() -> api.config("qw", null)).hasMessage("data");
        assertThatThrownBy(() -> api.mergeState(null, data)).hasMessage("namespace");
        assertThatThrownBy(() -> api.mergeState("qw", null)).hasMessage("node");
        assertThatThrownBy(() -> api.mergeConfig(null, data)).hasMessage("namespace");
        assertThatThrownBy(() -> api.mergeConfig("qw", null)).hasMessage("node");
        assertThatThrownBy(() -> api.stateValue(null)).hasMessage("namespace");
        assertThatThrownBy(() -> api.stateValue("qw", (String[]) null)).hasMessage("path");
        assertThatThrownBy(() -> api.stateValue("qw", "a", null)).hasMessage("path");
        assertThatThrownBy(() -> DerivedState.value(null)).hasMessage("function");
        assertThatThrownBy(() -> DerivedState.of(null)).hasMessage("node");
        assertThatThrownBy(() -> new Notice(null, "m")).hasMessage("function");
        assertThatThrownBy(() -> new Notice("f", null)).hasMessage("message");
        assertThatThrownBy(() -> InteractivityOptions.defaults(null)).hasMessage("selfLink");
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void optionsCheckTheirRanges() {
        InteractivityOptions defaults = InteractivityOptions.defaults(() -> "");
        assertThat(defaults.maxEachItems()).isEqualTo(10_000);
        assertThat(defaults.maxEachNesting()).isEqualTo(64);
        assertThat(defaults.maxEachChars()).isEqualTo(8L * 1024 * 1024);
        InteractivityOptions unlimited = InteractivityOptions.unlimited(() -> "");
        assertThat(unlimited.maxEachItems()).isZero();
        assertThat(unlimited.maxEachChars()).isZero();
        assertThat(unlimited.maxEachNesting()).isEqualTo(512);
        assertThatThrownBy(() -> new InteractivityOptions(() -> "", -1, 64, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InteractivityOptions(() -> "", 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InteractivityOptions(() -> "", 0, 513, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InteractivityOptions(() -> "", 0, 1, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new InteractivityOptions(() -> "", 0, 1, 0).maxEachNesting()).isEqualTo(1);
    }

    // ---- helpers

    private static ObjectNode mergeOf(String first, String second) {
        return mergeOf(obj(first), obj(second));
    }

    private static ObjectNode mergeOf(ObjectNode first, ObjectNode second) {
        Interactivity api = api();
        api.state("qw", first);
        ObjectNode merged = api.state("qw", second);
        assertThat(api.stateValue("qw").map(StoreTest::json)).isEqualTo(Optional.of(json(merged)));
        return merged;
    }

    private static ObjectNode derived(String key) {
        ObjectNode node = NODES.objectNode();
        node.set(key, F);
        return node;
    }

    static String sha256(String text) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(java.security.MessageDigest.getInstance("SHA-256")
                            .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static JsonNode lists(int depth) {
        JsonNode value = NODES.textNode("x");
        for (int i = 0; i < depth; i++) {
            value = NODES.arrayNode().add(value);
        }
        return value;
    }

    private static List<List<Integer>> permutations(int n) {
        List<List<Integer>> out = new java.util.ArrayList<>();
        permute(new java.util.ArrayList<>(), n, out);
        return out;
    }

    private static void permute(List<Integer> prefix, int n, List<List<Integer>> out) {
        if (prefix.size() == n) {
            out.add(List.copyOf(prefix));
            return;
        }
        for (int i = 0; i < n; i++) {
            if (!prefix.contains(i)) {
                prefix.add(i);
                permute(prefix, n, out);
                prefix.remove(prefix.size() - 1);
            }
        }
    }
}
