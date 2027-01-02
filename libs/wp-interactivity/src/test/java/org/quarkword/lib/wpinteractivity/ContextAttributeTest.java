package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.quarkword.lib.wpinteractivity.StoreTest.NODES;
import static org.quarkword.lib.wpinteractivity.StoreTest.obj;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** WordPress's {@code wp_interactivity_data_wp_context}; expected bytes from its runs. */
class ContextAttributeTest {

    private static String of(JsonNode context) {
        return ContextAttribute.of(context, Optional.empty());
    }

    private static String of(JsonNode context, String namespace) {
        return ContextAttribute.of(context, Optional.of(namespace));
    }

    @Test
    void ia40Bytes() {
        // WordPress's answers
        ObjectNode context = NODES.objectNode();
        context.put("s", "</script><!-- 'q' \"d\" & \u00e9 / \u2028");
        context.put("n", 1.0);
        context.putArray("l").add(1).add(2);
        assertThat(of(context))
                .isEqualTo(
                        "data-wp-context='{\"s\":\"\\u003C\\/script\\u003E\\u003C!-- \\u0027q\\u0027 \\u0022d\\u0022 "
                                + "\\u0026 \\u00e9 \\/ \\u2028\",\"n\":1,\"l\":[1,2]}'");
        assertThat(of(obj("{\"x\":1}"), "my/ns")).isEqualTo("data-wp-context='my/ns::{\"x\":1}'");
        assertThat(of(NODES.arrayNode())).isEqualTo("data-wp-context='{}'");
        assertThat(of(NODES.arrayNode().add("a").add("b"))).isEqualTo("data-wp-context='[\"a\",\"b\"]'");
        // namespaces, derived values, empty arrays, keys and floats
        assertThat(of(obj("{}"))).isEqualTo("data-wp-context='{}'");
        assertThat(of(NODES.arrayNode().add(1).add(2), "my/ns")).isEqualTo("data-wp-context='my/ns::[1,2]'");
        assertThat(of(NODES.arrayNode(), "my/ns")).isEqualTo("data-wp-context='my/ns::{}'");
        assertThat(of(obj("{\"x\":1}"), "0")).isEqualTo("data-wp-context='{\"x\":1}'");
        assertThat(of(obj("{\"x\":1}"), "")).isEqualTo("data-wp-context='{\"x\":1}'");
        assertThat(of(obj("{\"x\":1}"), "a'b\"<c>&")).isEqualTo("data-wp-context='a'b\"<c>&::{\"x\":1}'");
        ObjectNode derived = NODES.objectNode();
        derived.set("f", DerivedState.value(c -> NODES.numberNode(1)));
        assertThat(of(derived)).isEqualTo("data-wp-context='{\"f\":{}}'");
        assertThat(of(obj("{\"a\":[],\"b\":[[]]}"))).isEqualTo("data-wp-context='{\"a\":[],\"b\":[[]]}'");
        assertThat(of(obj("{\"1\":\"a\",\"0\":\"b\"}"))).isEqualTo("data-wp-context='{\"1\":\"a\",\"0\":\"b\"}'");
        assertThat(of(NODES.arrayNode().add(1.0).add(1e25).add(0.1).add(-0.0)))
                .isEqualTo("data-wp-context='[1,1.0e+25,0.1,-0]'");
    }

    @Test
    void ia40EncodeFailureGivesEmptyQuotes() {
        // 512 nested lists encode, 513 and INF leave the JSON out
        String encoded = of(StoreTest.lists(512));
        assertThat(encoded).hasSize(1045);
        assertThat(StoreTest.sha256(encoded))
                .isEqualTo("ebac35b2c79769874c9d04c39033a5e0622a48f6a8dc948ce14a5b4e175e3255");
        assertThat(of(StoreTest.lists(511))).hasSize(1043);
        assertThat(of(StoreTest.lists(513))).isEqualTo("data-wp-context=''");
        ObjectNode inf = (ObjectNode) NODES.objectNode().put("a", Double.POSITIVE_INFINITY);
        assertThat(of(inf)).isEqualTo("data-wp-context=''");
        // the namespace stays when the JSON is left out
        assertThat(of(inf, "my/ns")).isEqualTo("data-wp-context='my/ns::'");
        // far deeper than the encoder goes: no overflow
        JsonNode deep = StoreTest.lists(200_000);
        assertThat(HostileInputTest.bounded("200,000 nested lists", 400_000, 20, () -> of(deep)))
                .isEqualTo("data-wp-context=''");
    }

    @Test
    void onlyPhpArraysAreContexts() {
        // WordPress's signature takes an array: a string context stops it with a TypeError
        assertThatThrownBy(() -> of(NODES.textNode("x"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> of(NODES.nullNode())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContextAttribute.of(null, Optional.empty())).hasMessage("context");
        assertThatThrownBy(() -> ContextAttribute.of(obj("{}"), null)).hasMessage("namespace");
    }
}
