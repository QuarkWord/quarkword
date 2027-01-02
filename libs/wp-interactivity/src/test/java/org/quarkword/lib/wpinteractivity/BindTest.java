package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.messages;
import static org.quarkword.lib.wpinteractivity.Functions.processing;

import org.junit.jupiter.api.Test;

/** {@code data-wp-bind--<attribute>}: what each kind of value writes, removes or refuses. */
class BindTest {

    @Test
    void ia28StringsAndInsertionOrder() {
        // attribute escaping without a double-encoding check; new attributes after the tag name, sorted by their text
        assertThat(processing("{\"s\":\"he said \\\"hi\\\" <b> & 'q'\\nline\\ttab\",\"a"
                                + "mp\":\"&amp; &lt;\",\"e\":\"\",\"z\":\"0\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p title=\"old\" data-wp"
                                + "-bind--title=\"state.s\" data-wp-bind--data-amp=\"state."
                                + "amp\" data-wp-bind--data-empty=\"state.e\" data-wp-bind-"
                                + "-data-zero=\"state.z\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-amp=\"&amp;amp; "
                        + "&amp;lt;\" data-empty=\"\" data-zero=\"0\" title=\"he sa"
                        + "id &quot;hi&quot; &lt;b&gt; &amp; &apos;q&apos;\nline\tt"
                        + "ab\" data-wp-bind--title=\"state.s\" data-wp-bind--data-"
                        + "amp=\"state.amp\" data-wp-bind--data-empty=\"state.e\" d"
                        + "ata-wp-bind--data-zero=\"state.z\">x</p></div>");
        assertThat(processing("{\"a\":\"A\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind--title="
                                + "\"state.a\" data-wp-bind--aria-label---u1=\"state.a\" da"
                                + "ta-wp-bind--data-x--y=\"state.a\" data-wp-bind--0=\"stat"
                                + "e.a\" data-wp-bind--=\"state.a\" data-wp-bind---=\"state"
                                + ".a\" data-wp-bind----z=\"state.a\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p --z=\"A\" data-x--y="
                        + "\"A\" title=\"A\" data-wp-bind--title=\"state.a\" data-w"
                        + "p-bind--aria-label---u1=\"state.a\" data-wp-bind--data-x"
                        + "--y=\"state.a\" data-wp-bind--0=\"state.a\" data-wp-bind"
                        + "--=\"state.a\" data-wp-bind---=\"state.a\" data-wp-bind-" + "---z=\"state.a\">x</p></div>");
    }

    @Test
    void ia29UrlAttributesKeepTheOldValue() {
        Interactivity api = processing("{\"js\":\"javascript:alert(1)\",\"jsu\":\"JaVaScRiPt:ale"
                + "rt(1)\",\"jss\":\" javascript:alert(1)\",\"dimg\":\"data"
                + ":image/png;base64,AAAA\",\"dhtml\":\"data:text/html,<scr"
                + "ipt>x</script>\",\"url\":\"http://ex.org/a b?x=<y>&z=\\"
                + "\"q\\\"'s\",\"rel\":\"/p?a=1&b=2\",\"proto\":\"//evil.ex"
                + "ample/x\",\"mail\":\"mailto:a@b.c\",\"tel\":\"tel:+1\","
                + "\"css\":\"background:url(javascript:x)\"}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><a href=\"/safe\" data-w"
                        + "p-bind--href=\"state.js\">1</a><a data-wp-bind--href=\"s"
                        + "tate.js\">2</a><a href=\"/s\" data-wp-bind--href=\"state"
                        + ".jsu\">3</a><a data-wp-bind--href=\"state.jss\">4</a><im"
                        + "g data-wp-bind--src=\"state.dimg\"><a data-wp-bind--href"
                        + "=\"state.dhtml\">5</a><a data-wp-bind--href=\"state.url"
                        + "\">6</a><a data-wp-bind--href=\"state.rel\">7</a><a data"
                        + "-wp-bind--href=\"state.proto\">8</a><form data-wp-bind--"
                        + "action=\"state.js\"></form><a data-wp-bind--href=\"state"
                        + ".mail\">9</a><a data-wp-bind--href=\"state.tel\">10</a><"
                        + "a data-wp-bind--data-href=\"state.js\">11</a><a data-wp-"
                        + "bind--style=\"state.css\">12</a></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><a href=\"/safe\" data-w"
                        + "p-bind--href=\"state.js\">1</a><a data-wp-bind--href=\"s"
                        + "tate.js\">2</a><a href=\"/s\" data-wp-bind--href=\"state"
                        + ".jsu\">3</a><a data-wp-bind--href=\"state.jss\">4</a><im"
                        + "g data-wp-bind--src=\"state.dimg\"><a data-wp-bind--href"
                        + "=\"state.dhtml\">5</a><a href=\"http://ex.org/a%20b?x=y&"
                        + "#038;z=q&#039;s\" data-wp-bind--href=\"state.url\">6</a>"
                        + "<a href=\"/p?a=1&#038;b=2\" data-wp-bind--href=\"state.r"
                        + "el\">7</a><a href=\"//evil.example/x\" data-wp-bind--hre"
                        + "f=\"state.proto\">8</a><form data-wp-bind--action=\"stat"
                        + "e.js\"></form><a href=\"mailto:a@b.c\" data-wp-bind--hre"
                        + "f=\"state.mail\">9</a><a href=\"tel:+1\" data-wp-bind--h"
                        + "ref=\"state.tel\">10</a><a data-href=\"javascript:alert("
                        + "1)\" data-wp-bind--data-href=\"state.js\">11</a><a style"
                        + "=\"background:url(javascript:x)\" data-wp-bind--style=\"" + "state.css\">12</a></div>");
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void ia30OnPrefixRefused() {
        Interactivity api = processing("{\"s\":\"alert(1)\"}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><p onclick=\"keep()\" da"
                        + "ta-wp-bind--onclick=\"state.s\" data-wp-bind--ONLOAD=\"s"
                        + "tate.s\" data-wp-bind--on=\"state.s\" data-wp-bind--one="
                        + "\"state.s\" data-wp-bind--onion=\"state.s\" data-wp-bind"
                        + "--xonx=\"state.s\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p xonx=\"alert(1)\" onc"
                        + "lick=\"keep()\" data-wp-bind--onclick=\"state.s\" data-w"
                        + "p-bind--ONLOAD=\"state.s\" data-wp-bind--on=\"state.s\" "
                        + "data-wp-bind--one=\"state.s\" data-wp-bind--onion=\"stat"
                        + "e.s\" data-wp-bind--xonx=\"state.s\">x</p></div>");
        assertThat(messages(api))
                .containsExactly(
                        "Binding event handler attributes is not supported. Pleas" + "e use \"data-wp-on--\" instead.",
                        "Binding event handler attributes is not supported. Pleas"
                                + "e use \"data-wp-on--click\" instead.",
                        "Binding event handler attributes is not supported. Pleas" + "e use \"data-wp-on--e\" instead.",
                        "Binding event handler attributes is not supported. Pleas"
                                + "e use \"data-wp-on--ion\" instead.",
                        "Binding event handler attributes is not supported. Pleas"
                                + "e use \"data-wp-on--load\" instead.");
        assertThat(api.notices().get(0).function()).isEqualTo("WP_Interactivity_API::data_wp_bind_processor");
    }

    @Test
    void ia31Booleans() {
        // true is a bare attribute and false removes it, unless the fifth of more than five bytes is "-"
        assertThat(processing("{\"t\":true,\"f\":false}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p hidden data-wp-bind--"
                                + "hidden=\"state.f\" data-wp-bind--disabled=\"state.t\" da"
                                + "ta-wp-bind--aria-expanded=\"state.t\" data-wp-bind--aria"
                                + "-hidden=\"state.f\" data-wp-bind--data-open=\"state.f\" "
                                + "data-wp-bind--http-equiv=\"state.t\" data-wp-bind--role-"
                                + "x=\"state.f\" data-wp-bind--aria=\"state.t\" data-wp-bin"
                                + "d--data-=\"state.f\" data-wp-bind--abcd-=\"state.t\">x</" + "p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p abcd- aria aria-expan"
                        + "ded=\"true\" aria-hidden=\"false\" data-open=\"false\" d"
                        + "isabled http-equiv=\"true\" role-x=\"false\"  data-wp-bi"
                        + "nd--hidden=\"state.f\" data-wp-bind--disabled=\"state.t"
                        + "\" data-wp-bind--aria-expanded=\"state.t\" data-wp-bind-"
                        + "-aria-hidden=\"state.f\" data-wp-bind--data-open=\"state"
                        + ".f\" data-wp-bind--http-equiv=\"state.t\" data-wp-bind--"
                        + "role-x=\"state.f\" data-wp-bind--aria=\"state.t\" data-w"
                        + "p-bind--data-=\"state.f\" data-wp-bind--abcd-=\"state.t" + "\">x</p></div>");
    }

    @Test
    void ia31Numbers() {
        assertThat(processing("{\"i0\":0,\"im\":-1,\"f15\":1.5,\"f03\":0.30000000000000"
                                + "004,\"e25\":1e+25,\"nz\":-0.0,\"max\":922337203685477580"
                                + "7,\"f1\":1.0,\"small\":1e-07}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind--data-a="
                                + "\"state.i0\" data-wp-bind--data-b=\"state.im\" data-wp-b"
                                + "ind--data-c=\"state.f15\" data-wp-bind--data-d=\"state.f"
                                + "03\" data-wp-bind--data-e=\"state.e25\" data-wp-bind--da"
                                + "ta-f=\"state.nz\" data-wp-bind--data-g=\"state.max\" dat"
                                + "a-wp-bind--data-h=\"state.f1\" data-wp-bind--data-i=\"st"
                                + "ate.small\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-a=\"0\" data-b="
                        + "\"-1\" data-c=\"1.5\" data-d=\"0.30000000000000004\" dat"
                        + "a-e=\"1.0e+25\" data-f=\"-0\" data-g=\"92233720368547758"
                        + "07\" data-h=\"1\" data-i=\"1.0e-7\" data-wp-bind--data-a"
                        + "=\"state.i0\" data-wp-bind--data-b=\"state.im\" data-wp-"
                        + "bind--data-c=\"state.f15\" data-wp-bind--data-d=\"state."
                        + "f03\" data-wp-bind--data-e=\"state.e25\" data-wp-bind--d"
                        + "ata-f=\"state.nz\" data-wp-bind--data-g=\"state.max\" da"
                        + "ta-wp-bind--data-h=\"state.f1\" data-wp-bind--data-i=\"s" + "tate.small\">x</p></div>");
        Interactivity more = processing("{\"a\":0.1,\"b\":1000000000000000.0,\"c\":10000000000000"
                + "0.0,\"d\":123456789012345678,\"e\":{\"qw:derived\":\"con" + "st:1e400\"},\"f\":-1.5e-10}");
        assertThat(more.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind--data-a="
                        + "\"state.a\" data-wp-bind--data-b=\"state.b\" data-wp-bin"
                        + "d--data-c=\"state.c\" data-wp-bind--data-d=\"state.d\" d"
                        + "ata-wp-bind--data-e=\"state.e\" data-wp-bind--data-f=\"s"
                        + "tate.f\" data-wp-bind--href=\"state.a\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-a=\"0.1\" data-b"
                        + "=\"1000000000000000\" data-c=\"100000000000000\" data-d="
                        + "\"123456789012345678\" data-f=\"-1.5e-10\" href=\"http:/"
                        + "/0.1\" data-wp-bind--data-a=\"state.a\" data-wp-bind--da"
                        + "ta-b=\"state.b\" data-wp-bind--data-c=\"state.c\" data-w"
                        + "p-bind--data-d=\"state.d\" data-wp-bind--data-e=\"state."
                        + "e\" data-wp-bind--data-f=\"state.f\" data-wp-bind--href=" + "\"state.a\">x</p></div>");
        assertThat(messages(more))
                .containsExactly("Attempted to bind a non-finite number to the \"data-e\" "
                        + "attribute. Ensure the state/context property or the deri"
                        + "ved state closure resolves to a finite number or a strin" + "g.");
    }

    @Test
    void ia31NonFiniteRemoves() {
        Interactivity api = processing(
                "{\"inf\":{\"qw:derived\":\"const:1e400\"},\"ninf\":{\"qw" + ":derived\":\"const:-1e400\"}}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><p data-x=\"old\" data-w"
                        + "p-bind--data-x=\"state.inf\" data-wp-bind--data-y=\"stat" + "e.ninf\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p  data-wp-bind--data-x"
                        + "=\"state.inf\" data-wp-bind--data-y=\"state.ninf\">x</p>" + "</div>");
        assertThat(messages(api))
                .containsExactly(
                        "Attempted to bind a non-finite number to the \"data-x\" "
                                + "attribute. Ensure the state/context property or the deri"
                                + "ved state closure resolves to a finite number or a strin" + "g.",
                        "Attempted to bind a non-finite number to the \"data-y\" "
                                + "attribute. Ensure the state/context property or the deri"
                                + "ved state closure resolves to a finite number or a strin" + "g.");
    }

    @Test
    void ia31NullAndMissingRemove() {
        Interactivity api = processing("{\"arr\":{\"a\":1},\"list\":[1],\"nul\":null,\"ea\":[],"
                + "\"d\":{\"qw:derived\":\"const:{\\\"a\\\":1}\"}}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><p title=\"t\" data-x=\""
                        + "x\" data-y=\"y\" data-wp-bind--title=\"state.missing\" d"
                        + "ata-wp-bind--data-x=\"state.nul\" data-wp-bind--data-y="
                        + "\"state.arr\" data-wp-bind--data-l=\"state.list\" data-w"
                        + "p-bind--data-ea=\"state.ea\" data-wp-bind--data-d=\"stat" + "e.d\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p    data-wp-bind--titl"
                        + "e=\"state.missing\" data-wp-bind--data-x=\"state.nul\" d"
                        + "ata-wp-bind--data-y=\"state.arr\" data-wp-bind--data-l="
                        + "\"state.list\" data-wp-bind--data-ea=\"state.ea\" data-w"
                        + "p-bind--data-d=\"state.d\">x</p></div>");
        assertThat(messages(api))
                .containsExactly(
                        "Attempted to bind a non-scalar value to the \"data-d\" a"
                                + "ttribute. Ensure the state/context property or the deriv"
                                + "ed state closure resolves to a string, number, or boolea" + "n.",
                        "Attempted to bind a non-scalar value to the \"data-ea\" "
                                + "attribute. Ensure the state/context property or the deri"
                                + "ved state closure resolves to a string, number, or boole" + "an.",
                        "Attempted to bind a non-scalar value to the \"data-l\" a"
                                + "ttribute. Ensure the state/context property or the deriv"
                                + "ed state closure resolves to a string, number, or boolea" + "n.",
                        "Attempted to bind a non-scalar value to the \"data-y\" a"
                                + "ttribute. Ensure the state/context property or the deriv"
                                + "ed state closure resolves to a string, number, or boolea" + "n.");
    }

    @Test
    void ia31RemovalKeepsWhitespace() {
        assertThat(processing("{\"arr\":[1],\"nul\":null}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p title=\"t\" data-x=\""
                                + "x\" data-y=\"y\" data-wp-bind--title=\"state.missing\" d"
                                + "ata-wp-bind--data-x=\"state.nul\" data-wp-bind--data-y="
                                + "\"state.arr\">x</p><p class=\"a\" data-wp-bind--class=\""
                                + "state.nul\">y</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p    data-wp-bind--titl"
                        + "e=\"state.missing\" data-wp-bind--data-x=\"state.nul\" d"
                        + "ata-wp-bind--data-y=\"state.arr\">x</p><p  data-wp-bind-"
                        + "-class=\"state.nul\">y</p></div>");
    }

    @Test
    void ib34ContextListAndObjectWriteNothing() {
        Interactivity api = processing(null);
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"l\":[1],\"o\":{\"a\":1},\"n\":1e400,\"i\":123456789012"
                        + "34567890}'><p data-wp-bind--data-a=\"context.l\" data-wp"
                        + "-bind--data-b=\"context.o\" data-wp-bind--data-n=\"conte"
                        + "xt.n\" data-wp-bind--data-i=\"context.i\">x</p></div></d" + "iv>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"l\":[1],\"o\":{\"a\":1},\"n\":1e400,\"i\":123456789012"
                        + "34567890}'><p data-i=\"1.2345678901234567e+19\" data-wp-"
                        + "bind--data-a=\"context.l\" data-wp-bind--data-b=\"contex"
                        + "t.o\" data-wp-bind--data-n=\"context.n\" data-wp-bind--d"
                        + "ata-i=\"context.i\">x</p></div></div>");
        assertThat(messages(api))
                .containsExactly(
                        "Attempted to bind a non-scalar value to the \"data-a\" a"
                                + "ttribute. Ensure the state/context property or the deriv"
                                + "ed state closure resolves to a string, number, or boolea" + "n.",
                        "Attempted to bind a non-scalar value to the \"data-b\" a"
                                + "ttribute. Ensure the state/context property or the deriv"
                                + "ed state closure resolves to a string, number, or boolea" + "n.",
                        "Attempted to bind a non-finite number to the \"data-n\" "
                                + "attribute. Ensure the state/context property or the deri"
                                + "ved state closure resolves to a finite number or a strin" + "g.");
        Interactivity values = processing(null);
        assertThat(values.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"s\":\"position:fixed;inset:0;z-index:99999\",\"l\":[1]"
                        + ",\"o\":{\"a\":1},\"u\":\"javascript:alert(1)\",\"t\":\"<"
                        + "img src=x onerror=alert(1)>\"}'><p data-wp-bind--style="
                        + "\"context.s\">x</p><p data-wp-bind--data-l=\"context.l\""
                        + " data-wp-bind--data-o=\"context.o\">y</p><a href=\"/ok\""
                        + " data-wp-bind--href=\"context.u\" data-wp-text=\"context" + ".t\">z</a></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"s\":\"position:fixed;inset:0;z-index:99999\",\"l\":[1]"
                        + ",\"o\":{\"a\":1},\"u\":\"javascript:alert(1)\",\"t\":\"<"
                        + "img src=x onerror=alert(1)>\"}'><p style=\"position:fixe"
                        + "d;inset:0;z-index:99999\" data-wp-bind--style=\"context."
                        + "s\">x</p><p data-wp-bind--data-l=\"context.l\" data-wp-b"
                        + "ind--data-o=\"context.o\">y</p><a href=\"/ok\" data-wp-b"
                        + "ind--href=\"context.u\" data-wp-text=\"context.t\">&lt;i"
                        + "mg src=x onerror=alert(1)&gt;</a></div></div>");
    }

    @Test
    void ia31VoidAndFormControls() {
        assertThat(processing("{\"s\":\"S\",\"t\":true}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><img alt=\"a\" data-wp-b"
                                + "ind--alt=\"state.s\"><input data-wp-bind--value=\"state."
                                + "s\" data-wp-bind--checked=\"state.t\"><br data-wp-bind--"
                                + "class=\"state.s\"></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><img alt=\"S\" data-wp-b"
                        + "ind--alt=\"state.s\"><input checked value=\"S\" data-wp-"
                        + "bind--value=\"state.s\" data-wp-bind--checked=\"state.t"
                        + "\"><br class=\"S\" data-wp-bind--class=\"state.s\"></div" + ">");
    }
}
