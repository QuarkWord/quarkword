package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.messages;
import static org.quarkword.lib.wpinteractivity.Functions.processing;
import static org.quarkword.lib.wpinteractivity.Functions.wrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How a directive's reference is read: the store, negation, paths, {@code length}, derived values. */
class EvaluationTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    void ia21FirstSegmentMustBeStateOrContext() {
        Interactivity api = processing("{\"x\":\"X\"}");
        assertThat(api.processDirectives(wrap("<i data-wp-text=\"foo.x\">1</i><i data-wp-text=\"state.x\">2</i>")))
                .isEqualTo(wrap("<i data-wp-text=\"foo.x\"></i><i data-wp-text=\"state.x\">X</i>"));
        // no namespace anywhere: emptied, with WordPress's notice
        Interactivity none = processing("{\"x\":\"X\"}");
        assertThat(none.processDirectives("<p data-wp-text=\"state.x\">keep</p><p title=\"t\" data-"
                        + "wp-bind--title=\"state.x\">b</p>"))
                .isEqualTo("<p data-wp-text=\"state.x\"></p><p  data-wp-bind--title=" + "\"state.x\">b</p>");
        assertThat(messages(none))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                                + "\",\"suffix\":null,\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                                + "\",\"suffix\":\"title\",\"unique_id\":null}");
    }

    @Test
    void ia22PhpTruthiness() {
        // !"0" and ![] are true in PHP
        assertThat(processing("{\"t\":true,\"zero\":0,\"e\":\"\",\"s0\":\"0\",\"ea\":[]"
                                + ",\"f\":false,\"n\":null,\"zf\":0.0}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind--data-t="
                                + "\"!state.t\" data-wp-bind--data-m=\"!state.missing\" dat"
                                + "a-wp-bind--data-z=\"!state.zero\" data-wp-bind--data-e="
                                + "\"!state.e\" data-wp-bind--data-s0=\"!state.s0\" data-wp"
                                + "-bind--data-ea=\"!state.ea\" data-wp-bind--data-f=\"!sta"
                                + "te.f\" data-wp-bind--data-n=\"!state.n\" data-wp-bind--d"
                                + "ata-zf=\"!state.zf\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-e=\"true\" data-"
                        + "ea=\"true\" data-f=\"true\" data-m=\"true\" data-n=\"tru"
                        + "e\" data-s0=\"true\" data-t=\"false\" data-z=\"true\" da"
                        + "ta-zf=\"true\" data-wp-bind--data-t=\"!state.t\" data-wp"
                        + "-bind--data-m=\"!state.missing\" data-wp-bind--data-z=\""
                        + "!state.zero\" data-wp-bind--data-e=\"!state.e\" data-wp-"
                        + "bind--data-s0=\"!state.s0\" data-wp-bind--data-ea=\"!sta"
                        + "te.ea\" data-wp-bind--data-f=\"!state.f\" data-wp-bind--"
                        + "data-n=\"!state.n\" data-wp-bind--data-zf=\"!state.zf\">" + "x</p></div>");
    }

    @Test
    void ia23Paths() {
        Interactivity api = processing("{\"a\":{\"b\":{\"c\":\"ABC\"}},\"list\":[\"x\",\"y\",\"z"
                + "\"],\"str\":\"h\u00E9llo\",\"map\":{\"k\":1},\"withlen\""
                + ":{\"length\":\"own\"},\"nul\":null,\"obj\":{\"p\":\"objP"
                + "\",\"q\":{\"r\":\"objQR\"}},\"num\":{\"0\":\"zero-key\"}" + ",\"emptylist\":[]}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "a.b.c\">1</i><i data-wp-text=\"state.list.1\">2</i><i da"
                        + "ta-wp-text=\"state.list.length\">3</i><i data-wp-text=\""
                        + "state.str.length\">4</i><i data-wp-text=\"state.map.leng"
                        + "th\">5</i><i data-wp-text=\"state.withlen.length\">6</i>"
                        + "<i data-wp-text=\"state.list.length.foo\">7</i><i data-w"
                        + "p-text=\"state.a..b\">8</i><i data-wp-text=\"state.\">9<"
                        + "/i><i data-wp-text=\"state\">10</i><i data-wp-text=\"foo"
                        + ".x\">11</i><i data-wp-text=\"state.nul\">12</i><i data-w"
                        + "p-text=\"state.obj.p\">13</i><i data-wp-text=\"state.obj"
                        + ".q.r\">14</i><i data-wp-text=\"state.num.0\">15</i><i da"
                        + "ta-wp-text=\"state.list.-1\">16</i><i data-wp-text=\"sta"
                        + "te.list.01\">17</i><i data-wp-text=\"state.emptylist.len"
                        + "gth\">18</i><i data-wp-text=\"state.str.0\">19</i><i dat"
                        + "a-wp-text=\"context\">20</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "a.b.c\">ABC</i><i data-wp-text=\"state.list.1\">y</i><i "
                        + "data-wp-text=\"state.list.length\">3</i><i data-wp-text="
                        + "\"state.str.length\">6</i><i data-wp-text=\"state.map.le"
                        + "ngth\"></i><i data-wp-text=\"state.withlen.length\">own<"
                        + "/i><i data-wp-text=\"state.list.length.foo\">3</i><i dat"
                        + "a-wp-text=\"state.a..b\"></i><i data-wp-text=\"state.\">"
                        + "</i><i data-wp-text=\"state\"></i><i data-wp-text=\"foo."
                        + "x\"></i><i data-wp-text=\"state.nul\"></i><i data-wp-tex"
                        + "t=\"state.obj.p\">objP</i><i data-wp-text=\"state.obj.q."
                        + "r\">objQR</i><i data-wp-text=\"state.num.0\">zero-key</i"
                        + "><i data-wp-text=\"state.list.-1\"></i><i data-wp-text="
                        + "\"state.list.01\"></i><i data-wp-text=\"state.emptylist."
                        + "length\">0</i><i data-wp-text=\"state.str.0\"></i><i dat"
                        + "a-wp-text=\"context\"></i></div>");
        assertThat(api.notices()).isEmpty();
        Interactivity list = processing(null);
        list.state("qw", (ObjectNode) Functions.json("{\"0\":\"a\",\"1\":\"b\"}"));
        assertThat(list.processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "length\">1</i><i data-wp-text=\"state.1\">2</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "length\">2</i><i data-wp-text=\"state.1\">b</i></div>");
    }

    @Test
    void ia24LengthStopsTheWalk() {
        // a list's count and a string's UTF-8 byte length end the path; "length" of a map is a key
        assertThat(processing("{\"n\":5,\"l\":[1,2],\"m\":{\"a\":1},\"s\":\"h\u00E9\","
                                + "\"e\":[],\"u\":\"\uD83D\uDE00\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                                + "n.length\">1</i><i data-wp-text=\"!state.l.length\">2</i"
                                + "><i data-wp-text=\"state.m.length\">3</i><i data-wp-text"
                                + "=\"state.s.length.x\">4</i><i data-wp-bind--data-x=\"!st"
                                + "ate.e.length\">5</i><i data-wp-text=\"state.u.length\">6"
                                + "</i><i data-wp-text=\"length\">7</i><i data-wp-text=\"st"
                                + "ate.length\">8</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "n.length\"></i><i data-wp-text=\"!state.l.length\"></i><"
                        + "i data-wp-text=\"state.m.length\"></i><i data-wp-text=\""
                        + "state.s.length.x\">3</i><i data-x=\"true\" data-wp-bind-"
                        + "-data-x=\"!state.e.length\">5</i><i data-wp-text=\"state"
                        + ".u.length\">4</i><i data-wp-text=\"length\"></i><i data-"
                        + "wp-text=\"state.length\"></i></div>");
        assertThat(processing(null)
                        .processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                                + "\"l\":{\"0\":\"a\",\"2\":\"c\"}}'><div data-wp-context='"
                                + "{\"l\":[\"x\",\"y\",\"z\",\"w\"]}'><i data-wp-text=\"con"
                                + "text.l.0\">.</i><i data-wp-text=\"context.l.1\">.</i><i "
                                + "data-wp-text=\"context.l.2\">.</i><i data-wp-text=\"cont"
                                + "ext.l.length\">.</i></div><div data-wp-context='[1,2]'><"
                                + "i data-wp-text=\"context.1\">.</i><i data-wp-text=\"cont"
                                + "ext.length\">.</i></div><div data-wp-context='{\"l\":\"s"
                                + "\"}'><i data-wp-text=\"context.l\">.</i></div><div data-"
                                + "wp-context='0::{\"z\":1}' data-wp-context--0='{\"z\":2}'"
                                + "><i data-wp-text=\"0::context.z\">.</i><i data-wp-text="
                                + "\"context.z\">.</i></div><div data-wp-context><i data-wp"
                                + "-text=\"context.l.2\">.</i></div></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"l\":{\"0\":\"a\",\"2\":\"c\"}}'><div data-wp-context='"
                        + "{\"l\":[\"x\",\"y\",\"z\",\"w\"]}'><i data-wp-text=\"con"
                        + "text.l.0\">x</i><i data-wp-text=\"context.l.1\">y</i><i "
                        + "data-wp-text=\"context.l.2\">z</i><i data-wp-text=\"cont"
                        + "ext.l.length\"></i></div><div data-wp-context='[1,2]'><i"
                        + " data-wp-text=\"context.1\">2</i><i data-wp-text=\"conte"
                        + "xt.length\"></i></div><div data-wp-context='{\"l\":\"s\""
                        + "}'><i data-wp-text=\"context.l\">s</i></div><div data-wp"
                        + "-context='0::{\"z\":1}' data-wp-context--0='{\"z\":2}'><"
                        + "i data-wp-text=\"0::context.z\"></i><i data-wp-text=\"co"
                        + "ntext.z\"></i></div><div data-wp-context><i data-wp-text"
                        + "=\"context.l.2\">c</i></div></div></div>");
    }

    @Test
    void ia25DerivedStateCalledWithItsNamespace() {
        Interactivity api = processing("{\"d\":{\"qw:derived\":\"state:plain\"},\"plain\":\"P\","
                + "\"c\":{\"qw:derived\":\"context:k\"},\"n\":{\"inner\":{"
                + "\"qw:derived\":\"const:{\\\"deep\\\":\\\"DEEP\\\"}\"}},"
                + "\"b\":{\"qw:derived\":\"const:false\"},\"boom\":{\"qw:de"
                + "rived\":\"throw\"},\"el\":{\"qw:derived\":\"element\"},"
                + "\"unused\":{\"qw:derived\":\"const:\\\"never\\\"\"}}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "d\">1</i><i data-wp-context='{\"k\":\"K\"}' data-wp-text"
                        + "=\"state.c\">2</i><i data-wp-text=\"state.n.inner.deep\""
                        + ">3</i><i data-wp-text=\"state.d\">4</i><i data-wp-bind--"
                        + "hidden=\"!state.b\">5</i><i data-wp-text=\"state.boom\">"
                        + "6</i><i id=\"e\" data-wp-text=\"state.el\">7</i><i data-"
                        + "wp-text=\"state.c\">8</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "d\">P</i><i data-wp-context='{\"k\":\"K\"}' data-wp-text"
                        + "=\"state.c\">K</i><i data-wp-text=\"state.n.inner.deep\""
                        + ">DEEP</i><i data-wp-text=\"state.d\">P</i><i hidden data"
                        + "-wp-bind--hidden=\"!state.b\">5</i><i data-wp-text=\"sta"
                        + "te.boom\"></i><i id=\"e\" data-wp-text=\"state.el\">id,d"
                        + "ata-wp-text</i><i data-wp-text=\"state.c\"></i></div>");
        assertThat(api.notices())
                .containsExactly(new Notice(
                        "WP_Interactivity_API::evaluate",
                        "Uncaught error executing a derived state callback with p"
                                + "ath \"state.boom\" and namespace \"qw\"."));
        // listed once each, up to the derived segment, negated and bound references too; the throwing one is not
        assertThat(api.clientDataJson())
                .contains("{\"state\":{\"qw\":{\"d\":{},\"plain\":\"P\",\"c\":{},\""
                        + "n\":{\"inner\":{}},\"b\":{},\"boom\":{},\"el\":{},\"unus"
                        + "ed\":{}}},\"derivedStateClosures\":{\"qw\":[\"state.d\","
                        + "\"state.c\",\"state.n.inner\",\"state.b\",\"state.el\"]}" + "}");

        Interactivity writes = processing(null);
        writes.state("qw", (ObjectNode)
                Functions.live(Functions.json("{\"w\":{\"qw:derived\":\"write:later:\\\"written\\\"\"}}"), "qw"));
        writes.state("o", (ObjectNode)
                Functions.live(Functions.json("{\"c\":{\"qw:derived\":\"state:x\"},\"x\":\"o-sees\"}"), "o"));
        assertThat(writes.processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "later\">1</i><i data-wp-text=\"state.w\">2</i><i data-wp"
                        + "-text=\"state.later\">3</i><i data-wp-text=\"o::state.c" + "\">4</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=\"state."
                        + "later\"></i><i data-wp-text=\"state.w\">written</i><i da"
                        + "ta-wp-text=\"state.later\">written</i><i data-wp-text=\"" + "o::state.c\">o-sees</i></div>");
        assertThat(writes.clientDataJson())
                .contains("{\"state\":{\"qw\":{\"w\":{},\"later\":\"written\"},\"o"
                        + "\":{\"c\":{},\"x\":\"o-sees\"}},\"derivedStateClosures\""
                        + ":{\"qw\":[\"state.w\"],\"o\":[\"state.c\"]}}");

        Interactivity throwing = processing("{\"boom\":{\"qw:derived\":\"throw\"}}");
        assertThat(throwing.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind--data-a="
                        + "\"!state.boom\" data-wp-bind--data-b=\"state.boom.x\">x<"
                        + "/p><p data-wp-text=\"state.boom\">y</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-bind--data-a="
                        + "\"!state.boom\" data-wp-bind--data-b=\"state.boom.x\">x<"
                        + "/p><p data-wp-text=\"state.boom\"></p></div>");
        assertThat(messages(throwing))
                .containsExactly(
                        "Uncaught error executing a derived state callback with p"
                                + "ath \"state.boom\" and namespace \"qw\".",
                        "Uncaught error executing a derived state callback with p"
                                + "ath \"state.boom.x\" and namespace \"qw\".",
                        "Uncaught error executing a derived state callback with p"
                                + "ath \"state.boom\" and namespace \"qw\".");
        assertThat(throwing.clientDataJson()).contains("{\"state\":{\"qw\":{\"boom\":{}}}}");

        Interactivity values = processing("{\"d\":{\"qw:derived\":\"const:[1]\"},\"e\":{\"qw:derive"
                + "d\":\"const:[]\"},\"inf\":{\"qw:derived\":\"const:1e400"
                + "\"},\"cnt\":{\"qw:derived\":\"count\"}}");
        assertThat(values.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "d\">1</p><p data-wp-bind--title=\"state.d\">2</p><p data"
                        + "-wp-class--k=\"state.d\" data-wp-style--color=\"state.e"
                        + "\">3</p><p data-wp-text=\"state.inf\">4</p><p data-wp-te"
                        + "xt=\"state.cnt\">5</p><p data-wp-text=\"state.cnt\">6</p" + "></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "d\"></p><p data-wp-bind--title=\"state.d\">2</p><p class"
                        + "=\"k\" data-wp-class--k=\"state.d\" data-wp-style--color"
                        + "=\"state.e\">3</p><p data-wp-text=\"state.inf\">INF</p><"
                        + "p data-wp-text=\"state.cnt\">1</p><p data-wp-text=\"stat" + "e.cnt\">2</p></div>");
        assertThat(messages(values))
                .containsExactly("Attempted to bind a non-scalar value to the \"title\" at"
                        + "tribute. Ensure the state/context property or the derive"
                        + "d state closure resolves to a string, number, or boolean" + ".");

        Interactivity other = processing(null);
        other.state("qw", (ObjectNode) Functions.live(
                Functions.json(
                        "{\"d\":{\"qw:derived\":\"state:x\"},\"x\":\"QX\",\"c\":{" + "\"qw:derived\":\"context:k\"}}"),
                "qw"));
        other.state("o", (ObjectNode) Functions.json("{\"x\":\"OX\"}"));
        assertThat(other.processDirectives("<div data-wp-interactive=\"o\"><p data-wp-text=\"qw::sta"
                        + "te.d\">x</p><p data-wp-context='qw::{\"k\":\"K\"}' data-"
                        + "wp-text=\"qw::state.c\">y</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"o\"><p data-wp-text=\"qw::sta"
                        + "te.d\">QX</p><p data-wp-context='qw::{\"k\":\"K\"}' data"
                        + "-wp-text=\"qw::state.c\">K</p></div>");
    }

    @Test
    void ib9DerivedPathKeepsTheStatePrefix() {
        Interactivity api = processing(null);
        api.state("core/accordion", (ObjectNode)
                Functions.live(Functions.json("{\"isOpen\":{\"qw:derived\":\"context:isOpen\"}}"), "core/accordion"));
        assertThat(api.processDirectives("<div data-wp-interactive=\"core/accordion\" data-wp-cont"
                        + "ext='{\"isOpen\":true}'><button data-wp-bind--aria-expan"
                        + "ded=\"state.isOpen\">t</button><div data-wp-class--is-op"
                        + "en=\"state.isOpen\">p</div></div>"))
                .isEqualTo("<div data-wp-interactive=\"core/accordion\" data-wp-cont"
                        + "ext='{\"isOpen\":true}'><button aria-expanded=\"true\" d"
                        + "ata-wp-bind--aria-expanded=\"state.isOpen\">t</button><d"
                        + "iv class=\"is-open\" data-wp-class--is-open=\"state.isOp" + "en\">p</div></div>");
        assertThat(api.clientDataJson())
                .contains("{\"state\":{\"core/accordion\":{\"isOpen\":{}}},\"derive"
                        + "dStateClosures\":{\"core/accordion\":[\"state.isOpen\"]}" + "}");
    }

    @Test
    void ia26ElementInsideClosures() {
        Interactivity api = processing("{\"el\":{\"qw:derived\":\"element\"}}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><i id=\"a\" Title=\"T\" "
                        + "hidden data-wp-bind--title=\"state.el\" data-wp-text=\"s"
                        + "tate.el\">x</i><br class=\"c\" data-wp-bind--data-x=\"st" + "ate.el\"></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i id=\"a\" title=\"id,t"
                        + "itle,hidden,data-wp-bind--title,data-wp-text\" hidden da"
                        + "ta-wp-bind--title=\"state.el\" data-wp-text=\"state.el\""
                        + ">id,title,hidden,data-wp-bind--title,data-wp-text</i><br"
                        + " data-x=\"class,data-wp-bind--data-x\" class=\"c\" data-"
                        + "wp-bind--data-x=\"state.el\"></div>");
        List<Map<String, JsonNode>> seen = new ArrayList<>();
        ObjectNode state = NODES.objectNode();
        state.set("el", DerivedState.value(context -> {
            seen.add(context.element().orElseThrow());
            return NODES.textNode(context.namespace());
        }));
        Interactivity direct = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        direct.state("qw", state);
        assertThat(direct.processDirectives(wrap("<i id=\"a\" hidden data-wp-text=\"state.el\">x</i>")))
                .isEqualTo(wrap("<i id=\"a\" hidden data-wp-text=\"state.el\">qw</i>"));
        assertThat(seen).hasSize(1);
        assertThat(seen.get(0))
                .containsExactly(
                        Map.entry("id", TextNode.valueOf("a")),
                        Map.entry("hidden", BooleanNode.TRUE),
                        Map.entry("data-wp-text", TextNode.valueOf("state.el")));
    }

    @Test
    void ia11NonStringReferences() {
        // 123 and true look up the keys "123" and "1" of the store, where only state and context live
        assertThat(processing("{\"123\":\"num-key\",\"1\":\"one\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"123\">" + "x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"123\">" + "</p></div>");
        assertThat(processing("{\"1\":\"one\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"true\"" + ">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"true\"" + "></p></div>");
    }

    @Test
    void d1ArrayValuesReadAsMissing() {
        // WordPress stops the whole render with a TypeError on each of these (a PHP fatal error)
        Interactivity api = processing("{\"a\":[\"red\"],\"x\":\"X\"}");
        assertThat(api.processDirectives(wrap("<p data-wp-text=\"[0]\">x</p>")))
                .isEqualTo(wrap("<p data-wp-text=\"[0]\"></p>"));
        assertThat(api.processDirectives(wrap("<p data-wp-text='{\"a\":1}'>x</p>")))
                .isEqualTo(wrap("<p data-wp-text='{\"a\":1}'></p>"));
        assertThat(api.processDirectives(wrap("<p title=\"t\" data-wp-bind--title=\"[1]\">x</p>")))
                .isEqualTo(wrap("<p  data-wp-bind--title=\"[1]\">x</p>"));
        assertThat(api.processDirectives(wrap("<p class=\"k\" data-wp-class--k='{\"a\":1}'>x</p>")))
                .isEqualTo(wrap("<p  data-wp-class--k='{\"a\":1}'>x</p>"));
        assertThat(api.processDirectives(wrap("<p style=\"color:blue\" data-wp-style--color=\"[1]\">x</p>")))
                .isEqualTo(wrap("<p  data-wp-style--color=\"[1]\">x</p>"));
        // a style value that is an array counts as false, as "" does in WordPress
        assertThat(api.processDirectives(wrap("<p style=\"margin:0\" data-wp-style--color=\"state.a\">x</p>")))
                .isEqualTo(wrap("<p style=\"margin:0;\" data-wp-style--color=\"state.a\">x</p>"));
        assertThat(api.processDirectives(wrap(
                        "<div data-wp-context='{\"c\":[\"red\"]}'><p data-wp-style--color=\"context.c\">x</p></div>")))
                .isEqualTo(wrap(
                        "<div data-wp-context='{\"c\":[\"red\"]}'><p data-wp-style--color=\"context.c\">x</p></div>"));
        assertThat(api.notices())
                .containsExactly(
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "[0] decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "{\"a\":1} decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "[1] decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "{\"a\":1} decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "[1] decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "state.a decodes to a JSON array or object; it is read as missing."),
                        new Notice(
                                "WP_Interactivity_API::evaluate",
                                "context.c decodes to a JSON array or object; it is read as missing."));
        // the same elements with a missing or empty value: WordPress's bytes, which the values above reproduce
        Interactivity missing = processing(null);
        assertThat(missing.processDirectives(wrap("<p title=\"t\" data-wp-bind--title=\"state.missing\">x</p>")))
                .isEqualTo(wrap("<p  data-wp-bind--title=\"state.missing\">x</p>"));
        for (int i = 0; i < 3; i++) {
            assertThat(missing.processDirectives(styles()[i])).isEqualTo(stylesOut()[i]);
        }
        // a namespace that is a non-empty array: WordPress stops with a TypeError; here it is missing, with a notice
        Interactivity namespace = processing("{\"x\":\"X\"}");
        assertThat(namespace.processDirectives(wrap(
                        "<div data-wp-interactive='{\"namespace\":[\"a\"]}'><p data-wp-text=\"state.x\">x</p></div>")))
                .isEqualTo(wrap(
                        "<div data-wp-interactive='{\"namespace\":[\"a\"]}'><p data-wp-text=\"state.x\">X</p></div>"));
        assertThat(namespace.notices())
                .containsExactly(new Notice(
                        "WP_Interactivity_API::data_wp_interactive_processor",
                        "{\"namespace\":[\"a\"]} names a namespace that i"
                                + "s a JSON array or object; it is read as missing."));
    }

    private static String[] styles() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p data-wp-style--color=\"context.c\">x</p>" + "</div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p style=\"margin:0\" data-wp-style--color=" + "\"context.c\">x</p></div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p style=\"color:blue\" data-wp-style--colo" + "r=\"context.c\">x</p></div></div>"
        };
    }

    private static String[] stylesOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p data-wp-style--color=\"context.c\">x</p>" + "</div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p style=\"margin:0;\" data-wp-style--color" + "=\"context.c\">x</p></div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                    + "\"c\":\"\"}'><p  data-wp-style--color=\"context.c\">x</p" + "></div></div>"
        };
    }

    @Test
    void selfReferencingDerivedStateIsNull() {
        // WordPress recurses until PHP runs out of memory; the value reached again reads as null, with a notice
        Interactivity api = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        ObjectNode state = NODES.objectNode();
        state.set(
                "x",
                DerivedState.value(context ->
                        NODES.textNode("[" + api.processDirectives("<b data-wp-text=\"qw::state.x\">o</b>") + "]")));
        api.state("qw", state);
        assertThat(api.processDirectives(wrap("<p data-wp-text=\"state.x\">p</p>")))
                .isEqualTo(wrap(
                        "<p data-wp-text=\"state.x\">[&lt;b data-wp-text=&quot;qw::state.x&quot;&gt;&lt;/b&gt;]</p>"));
        assertThat(api.notices())
                .containsExactly(new Notice(
                        "WP_Interactivity_API::evaluate",
                        "The derived state callback with path \"state.x\""
                                + " and namespace \"qw\" was reached again while it"
                                + " was evaluated; it is read as null."));
        assertThat(api.clientDataJson())
                .contains("{\"state\":{\"qw\":{\"x\":{}}},\"derivedStateClosures\":{\"qw\":[\"state.x\"]}}");

        // a chain of different derived values processing markup in turn stops after 16 calls one inside another
        Interactivity chain = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        ObjectNode links = NODES.objectNode();
        for (int i = 0; i < 40; i++) {
            String next = "<i data-wp-text=\"qw::state.s" + (i + 1) + "\">" + i + "</i>";
            links.set("s" + i, DerivedState.value(context -> NODES.textNode(chain.processDirectives(next))));
        }
        chain.state("qw", links);
        String out = chain.processDirectives(wrap("<p data-wp-text=\"state.s0\">p</p>"));
        assertThat(out)
                .startsWith("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state.s0\">&lt;i data-wp-text=&quot;"
                        + "qw::state.s1&quot;&gt;&lt;i");
        assertThat(out).contains("qw::state.s16&quot;&gt;15&lt;/i&gt;");
        assertThat(chain.notices())
                .containsExactly(new Notice(
                        "WP_Interactivity_API::process_directives",
                        "Directive processing was entered again more than 16 times from derived state callbacks; the"
                                + " markup is returned unprocessed."));
        // the outer walk goes on with its own stacks after a nested call
        Interactivity outer = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        ObjectNode values = NODES.objectNode().put("y", "Y");
        values.set(
                "r",
                DerivedState.value(
                        context -> NODES.textNode(outer.processDirectives("<b data-wp-text=\"qw::state.y\">o</b>"))));
        outer.state("qw", values);
        assertThat(outer.processDirectives(wrap("<div data-wp-context='{\"k\":\"K\"}'><p data-wp-"
                        + "text=\"state.r\">1</p><i data-wp-text=\"context." + "k\">3</i></div>")))
                .isEqualTo(wrap("<div data-wp-context='{\"k\":\"K\"}'><p data-wp-"
                        + "text=\"state.r\">&lt;b data-wp-text=&quot;qw::st"
                        + "ate.y&quot;&gt;Y&lt;/b&gt;</p><i data-wp-text=\"" + "context.k\">K</i></div>"));
    }
}
