package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.messages;
import static org.quarkword.lib.wpinteractivity.Functions.processing;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

/** The walk: the gate, unbalanced markup, SVG and MATH, skipped elements and the namespace and context stacks. */
class WalkBailOutTest {

    @Test
    void ia4CaseSensitiveGate() {
        Interactivity api = processing("{\"a\":\"A\"}");
        String upper = "<DIV DATA-WP-INTERACTIVE=\"qw\"><P DATA-WP-TEXT=\"state." + "a\">x</P></DIV>";
        assertThat(api.processDirectives(upper)).isSameAs(upper);
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><p DATA-WP-BIND--TITLE="
                        + "\"state.a\" Data-Wp-Text=\"state.a\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p title=\"A\" DATA-WP-B"
                        + "IND--TITLE=\"state.a\" Data-Wp-Text=\"state.a\">A</p></d" + "iv>");
        for (String in : new String[] {"<p>no directives</p>", "<p data-wp>x</p>", "<p data-wp-unknown=\"1\">x</p>"}) {
            assertThat(api.processDirectives(in)).isEqualTo(in);
        }
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void ia16Unbalanced() {
        Interactivity api = processing("{\"x\":\"X\"}");
        for (int i = 0; i < 10; i++) {
            assertThat(api.processDirectives(unbalancedIn()[i])).isEqualTo(unbalancedOut()[i]);
        }
        assertThat(messages(api))
                .containsExactly("Namespace or reference path cannot be empty. Directive v"
                        + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                        + "\",\"suffix\":null,\"unique_id\":null}");
        // the stacks start empty again for the next call
        Interactivity stacks = processing("{\"x\":\"X\"}");
        assertThat(stacks.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"k\":\"K\"}'><div data-wp-interactive=\"o\"><p data-wp-"
                        + "text=\"state.x\">a</i></div></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"k\":\"K\"}'><div data-wp-interactive=\"o\"><p data-wp-"
                        + "text=\"state.x\">a</i></div></div></div>");
        assertThat(stacks.processDirectives(
                        "<p data-wp-text=\"state.x\">b</p><p data-wp-text=\"qw::c" + "ontext.k\">c</p>"))
                .isEqualTo("<p data-wp-text=\"state.x\"></p><p data-wp-text=\"qw::co" + "ntext.k\"></p>");
        assertThat(messages(stacks))
                .containsExactly("Namespace or reference path cannot be empty. Directive v"
                        + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                        + "\",\"suffix\":null,\"unique_id\":null}");
    }

    private static String[] unbalancedIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</div></div>",
                    "</p><div data-wp-interactive=\"qw\"><p data-wp-text=\"st" + "ate.x\">a</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><span></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a<p>b</p></div>",
            "<div data-wp-interactive=\"qw\"><ul><li data-wp-text=\"s" + "tate.x\">a<li>b</ul></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p></br></div>",
                    "<div data-wp-interactive=\"qw\"><span data-wp-text=\"sta" + "te.x\"/></div>",
                    "<div data-wp-interactive=\"qw\"><P data-wp-text=\"state." + "x\">a</p></div>",
            "<p data-wp-text=\"state.x\">a</p><div data-wp-interactiv"
                            + "e=\"qw\"><p data-wp-text=\"state.x\">b</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><div</div>"
        };
    }

    private static String[] unbalancedOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</div></div>",
                    "</p><div data-wp-interactive=\"qw\"><p data-wp-text=\"st" + "ate.x\">a</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><span></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a<p>b</p></div>",
            "<div data-wp-interactive=\"qw\"><ul><li data-wp-text=\"s" + "tate.x\">a<li>b</ul></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">X</p></br></div>",
                    "<div data-wp-interactive=\"qw\"><span data-wp-text=\"sta" + "te.x\"/></div>",
                    "<div data-wp-interactive=\"qw\"><P data-wp-text=\"state." + "x\">X</p></div>",
            "<p data-wp-text=\"state.x\"></p><div data-wp-interactive"
                            + "=\"qw\"><p data-wp-text=\"state.x\">X</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><div</div>"
        };
    }

    @Test
    void ia17SvgAndMath() {
        Interactivity api = processing("{\"x\":\"X\"}");
        for (int i = 0; i < 6; i++) {
            assertThat(api.processDirectives(svgIn()[i])).isEqualTo(svgOut()[i]);
        }
        assertThat(api.notices()).hasSize(7);
        assertThat(api.notices().get(0))
                .isEqualTo(new Notice(
                        "WP_Interactivity_API::_process_directives",
                        "Interactivity directives were detected on an incompatibl"
                                + "e SVG tag when processing \"qw\". These directives will "
                                + "be ignored in the server side render."));
        assertThat(api.notices().get(1))
                .isEqualTo(new Notice(
                        "WP_Interactivity_API_Directives_Processor::skip_to_tag_c" + "loser",
                        "Interactivity directives were detected inside an incompa"
                                + "tible SVG tag. These directives will be ignored in the s" + "erver side render."));
        assertThat(api.notices().get(5))
                .isEqualTo(new Notice(
                        "WP_Interactivity_API::_process_directives",
                        "Interactivity directives were detected on an incompatibl"
                                + "e MATH tag when processing \"qw\". These directives will"
                                + " be ignored in the server side render."));
        // a stray closer, no namespace, a data-wp-each-child on the SVG, inner MATH, upper case, the namespace 7
        Interactivity more = processing("{\"x\":\"X\",\"a\":\"A\"}");
        more.state("7", (ObjectNode) Functions.json("{\"x\":\"SEVEN\"}"));
        assertThat(more.processDirectives(
                        "<div data-wp-interactive=\"qw\"></svg><p data-wp-text=\"" + "state.x\">a</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"></svg><p data-wp-text=\"" + "state.x\">a</p></div>");
        assertThat(more.processDirectives(
                        "<svg data-wp-bind--x=\"state.x\"></svg><p data-wp-text=" + "\"qw::state.x\">b</p>"))
                .isEqualTo("<svg data-wp-bind--x=\"state.x\"></svg><p data-wp-text=" + "\"qw::state.x\">X</p>");
        assertThat(more.processDirectives("<div data-wp-interactive=\"qw\"><svg data-wp-each-child="
                        + "\"x\"><p data-wp-text=\"state.x\">i</p></svg><p data-wp-" + "text=\"state.x\">o</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><svg data-wp-each-child="
                        + "\"x\"><p data-wp-text=\"state.x\">i</p></svg><p data-wp-" + "text=\"state.x\">X</p></div>");
        assertThat(more.processDirectives("<div data-wp-interactive='{\"namespace\":7}'><math data-"
                        + "wp-bind--x=\"state.x\"></math></div>"))
                .isEqualTo("<div data-wp-interactive='{\"namespace\":7}'><math data-"
                        + "wp-bind--x=\"state.x\"></math></div>");
        assertThat(more.processDirectives("<div data-wp-interactive=\"qw\"><math><svg data-wp-text="
                        + "\"state.x\"><math data-wp-text=\"a\"></math></svg></math"
                        + "><p data-wp-text=\"state.x\">o</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><math><svg data-wp-text="
                        + "\"state.x\"><math data-wp-text=\"a\"></math></svg></math"
                        + "><p data-wp-text=\"state.x\">X</p></div>");
        assertThat(more.processDirectives("<div data-wp-interactive=\"qw\"><svg><svg/><p data-wp-te"
                        + "xt=\"state.a\">in</p></svg><p data-wp-text=\"state.a\">o" + "ut</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><svg><svg/><p data-wp-te"
                        + "xt=\"state.a\">in</p></svg><p data-wp-text=\"state.a\">A" + "</p></div>");
        assertThat(more.processDirectives("<div data-wp-interactive=\"qw\"><math data-wp-text=\"sta"
                        + "te.a\"><mi>x</mi></math><p data-wp-text=\"state.a\">out<" + "/p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><math data-wp-text=\"sta"
                        + "te.a\"><mi>x</mi></math><p data-wp-text=\"state.a\">A</p" + "></div>");
        assertThat(messages(more))
                .containsExactly(
                        "Interactivity directives were detected inside an incompa"
                                + "tible SVG tag. These directives will be ignored in the s" + "erver side render.",
                        "Interactivity directives were detected on an incompatibl"
                                + "e SVG tag when processing \"\". These directives will be"
                                + " ignored in the server side render.",
                        "Interactivity directives were detected on an incompatibl"
                                + "e SVG tag when processing \"qw\". These directives will "
                                + "be ignored in the server side render.",
                        "Interactivity directives were detected inside an incompa"
                                + "tible SVG tag. These directives will be ignored in the s" + "erver side render.",
                        "Interactivity directives were detected on an incompatibl"
                                + "e MATH tag when processing \"7\". These directives will "
                                + "be ignored in the server side render.",
                        "Interactivity directives were detected inside an incompa"
                                + "tible MATH tag. These directives will be ignored in the " + "server side render.",
                        "Interactivity directives were detected inside an incompa"
                                + "tible MATH tag. These directives will be ignored in the " + "server side render.",
                        "Interactivity directives were detected inside an incompa"
                                + "tible SVG tag. These directives will be ignored in the s" + "erver side render.",
                        "Interactivity directives were detected on an incompatibl"
                                + "e MATH tag when processing \"qw\". These directives will"
                                + " be ignored in the server side render.");
    }

    private static String[] svgIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><svg data-wp-bind--x=\"s"
                            + "tate.x\"><text data-wp-text=\"state.x\">k</text></svg><p"
                            + " data-wp-text=\"state.x\">after</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg><g data-wp-bind--x="
                            + "\"state.x\"></g><svg><a data-wp-text=\"state.x\">i</a></"
                            + "svg></svg><p data-wp-text=\"state.x\">after</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg/><p data-wp-text=\"" + "state.x\">after</p></div>",
            "<div data-wp-interactive=\"qw\"><math data-wp-bind--x=\""
                            + "state.x\"><mi>x</mi></math><p data-wp-text=\"state.x\">a" + "fter</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg><p data-wp-text=\"s"
                            + "tate.x\">html-in-svg</p></svg><p data-wp-text=\"state.x" + "\">after</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">b</p><svg></div>"
        };
    }

    private static String[] svgOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><svg data-wp-bind--x=\"s"
                            + "tate.x\"><text data-wp-text=\"state.x\">k</text></svg><p"
                            + " data-wp-text=\"state.x\">X</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg><g data-wp-bind--x="
                            + "\"state.x\"></g><svg><a data-wp-text=\"state.x\">i</a></"
                            + "svg></svg><p data-wp-text=\"state.x\">X</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg/><p data-wp-text=\"" + "state.x\">after</p></div>",
            "<div data-wp-interactive=\"qw\"><math data-wp-bind--x=\""
                            + "state.x\"><mi>x</mi></math><p data-wp-text=\"state.x\">X" + "</p></div>",
                    "<div data-wp-interactive=\"qw\"><svg><p data-wp-text=\"s"
                            + "tate.x\">html-in-svg</p></svg><p data-wp-text=\"state.x" + "\">X</p></div>",
                    "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">b</p><svg></div>"
        };
    }

    @Test
    void ia13EachChildSkipsWithContent() {
        Interactivity api = processing("{\"x\":\"X\",\"a\":\"A\",\"l\":[1]}");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><li data-wp-each-child="
                        + "\"qw::state.l\" data-wp-text=\"state.x\">m</li><p data-w"
                        + "p-text=\"state.x\">p</p><br data-wp-each-child data-wp-b"
                        + "ind--title=\"state.x\"><i data-wp-each-childx=\"1\" data"
                        + "-wp-text=\"state.x\">q</i><b data-wp-text=\"state.x\">r<" + "/b></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><li data-wp-each-child="
                        + "\"qw::state.l\" data-wp-text=\"state.x\">m</li><p data-w"
                        + "p-text=\"state.x\">X</p><br data-wp-each-child data-wp-b"
                        + "ind--title=\"state.x\"><i data-wp-each-childx=\"1\" data"
                        + "-wp-text=\"state.x\">q</i><b data-wp-text=\"state.x\">X<" + "/b></div>");
        String own = "<div data-wp-interactive=\"qw\"><template data-wp-each="
                + "\"state.l\" data-wp-each-child=\"x\"><i>a</i></template>" + "</div>";
        assertThat(api.processDirectives(own)).isEqualTo(own);
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><template><p data-wp-tex"
                        + "t=\"state.x\">t</p></template></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><template><p data-wp-tex"
                        + "t=\"state.x\">X</p></template></div>");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><template data-wp-text="
                        + "\"state.a\"><i>a</i></template></div>"))
                .isEqualTo(
                        "<div data-wp-interactive=\"qw\"><template data-wp-text=" + "\"state.a\">A</template></div>");
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void ia18NamespaceStack() {
        Interactivity api = processing(null);
        api.state("a", (ObjectNode) Functions.json("{\"x\":\"A\"}"));
        api.state("b", (ObjectNode) Functions.json("{\"x\":\"B\"}"));
        assertThat(api.processDirectives("<div data-wp-interactive='{\"namespace\":\"a\"}'><div da"
                        + "ta-wp-interactive=\"b\"><p data-wp-text=\"state.x\">1</p"
                        + "></div><p data-wp-text=\"state.x\">2</p></div><p data-wp" + "-text=\"state.x\">3</p>"))
                .isEqualTo("<div data-wp-interactive='{\"namespace\":\"a\"}'><div da"
                        + "ta-wp-interactive=\"b\"><p data-wp-text=\"state.x\">B</p"
                        + "></div><p data-wp-text=\"state.x\">A</p></div><p data-wp" + "-text=\"state.x\"></p>");
        Interactivity invalid = processing(null);
        invalid.state("a", (ObjectNode) Functions.json("{\"x\":\"A\"}"));
        invalid.state("a b", (ObjectNode) Functions.json("{\"x\":\"AB\"}"));
        invalid.state("a.b", (ObjectNode) Functions.json("{\"x\":\"ADOTB\"}"));
        assertThat(invalid.processDirectives("<div data-wp-interactive=\"a\"><div data-wp-interactive="
                        + "\"$bad\"><p data-wp-text=\"state.x\">1</p></div><div dat"
                        + "a-wp-interactive='{\"x\":1}'><p data-wp-text=\"state.x\""
                        + ">2</p></div><div data-wp-interactive=\"\"><p data-wp-tex"
                        + "t=\"state.x\">3</p></div><div data-wp-interactive><p dat"
                        + "a-wp-text=\"state.x\">4</p></div></div><div data-wp-inte"
                        + "ractive=\"$bad\"><p data-wp-text=\"state.x\">5</p></div>"
                        + "<div data-wp-interactive=\"a b\"><p data-wp-text=\"state"
                        + ".x\">6</p></div><div data-wp-interactive=\"a.b\"><p data"
                        + "-wp-text=\"state.x\">7</p></div><div data-wp-interactive"
                        + "='{\"namespace\":7}'><p data-wp-text=\"state.x\">8</p></" + "div>"))
                .isEqualTo("<div data-wp-interactive=\"a\"><div data-wp-interactive="
                        + "\"$bad\"><p data-wp-text=\"state.x\">A</p></div><div dat"
                        + "a-wp-interactive='{\"x\":1}'><p data-wp-text=\"state.x\""
                        + ">A</p></div><div data-wp-interactive=\"\"><p data-wp-tex"
                        + "t=\"state.x\">A</p></div><div data-wp-interactive><p dat"
                        + "a-wp-text=\"state.x\">A</p></div></div><div data-wp-inte"
                        + "ractive=\"$bad\"><p data-wp-text=\"state.x\"></p></div><"
                        + "div data-wp-interactive=\"a b\"><p data-wp-text=\"state."
                        + "x\">AB</p></div><div data-wp-interactive=\"a.b\"><p data"
                        + "-wp-text=\"state.x\">ADOTB</p></div><div data-wp-interac"
                        + "tive='{\"namespace\":7}'><p data-wp-text=\"state.x\"></p" + "></div>");
        assertThat(messages(invalid))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                                + "\",\"suffix\":null,\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.x"
                                + "\",\"suffix\":null,\"unique_id\":null}");
        Interactivity member = processing("{\"x\":\"X\"}");
        member.state("1", (ObjectNode) Functions.json("{\"x\":\"ONE\"}"));
        assertThat(member.processDirectives("<div data-wp-interactive='{\"namespace\":true}'><p data-"
                        + "wp-text=\"state.x\">t</p><p data-wp-bind--title=\"state."
                        + "x\">b</p><p data-wp-text=\"qw::state.x\">q</p><svg data-" + "wp-text=\"a\"></svg></div>"))
                .isEqualTo("<div data-wp-interactive='{\"namespace\":true}'><p data-"
                        + "wp-text=\"state.x\"></p><p data-wp-bind--title=\"state.x"
                        + "\">b</p><p data-wp-text=\"qw::state.x\">X</p><svg data-w" + "p-text=\"a\"></svg></div>");
        assertThat(member.notices().get(2))
                .isEqualTo(new Notice(
                        "WP_Interactivity_API::_process_directives",
                        "Interactivity directives were detected on an incompatibl"
                                + "e SVG tag when processing \"1\". These directives will b"
                                + "e ignored in the server side render."));
        Interactivity forms = processing("{\"x\":\"X\"}");
        forms.state("7", (ObjectNode) Functions.json("{\"x\":\"SEVEN\"}"));
        for (int i = 0; i < 14; i++) {
            assertThat(forms.processDirectives(formsIn()[i])).isEqualTo(formsOut()[i]);
        }
        assertThat(forms.notices()).hasSize(9);
        assertThat(processing("{\"x\":\"X\"}")
                        .processDirectives("<p data-wp-text=\"qw::state.x\">keep</p><p data-wp-conte"
                                + "xt='qw::{\"k\":\"K\"}'><i data-wp-text=\"qw::context.k\"" + ">.</i></p>"))
                .isEqualTo("<p data-wp-text=\"qw::state.x\">X</p><p data-wp-context="
                        + "'qw::{\"k\":\"K\"}'><i data-wp-text=\"qw::context.k\">K<" + "/i></p>");
    }

    private static String[] formsIn() {
        return new String[] {
            "<div data-wp-interactive--x=\"qw\"><p data-wp-text=\"sta" + "te.x\">5</p></div>",
                    "<div data-wp-interactive---u=\"qw\"><p data-wp-text=\"st" + "ate.x\">6</p></div>",
                    "<div data-wp-interactive='\"qw\"'><p data-wp-text=\"stat" + "e.x\">7</p></div>",
            "<div data-wp-interactive=\"qw::x\"><p data-wp-text=\"sta" + "te.x\">8</p></div>",
                    "<div data-wp-interactive=\" qw\"><p data-wp-text=\"state" + ".x\">9</p></div>",
                    "<div data-wp-interactive=\"qw x\"><p data-wp-text=\"stat" + "e.x\">10</p></div>",
            "<div data-wp-interactive='{\"namespace\":\"qw\",\"x\":1}" + "'><p data-wp-text=\"state.x\">11</p></div>",
                    "<div data-wp-interactive='{\"namespace\":\"\"}'><p data-" + "wp-text=\"state.x\">12</p></div>",
                    "<div data-wp-interactive='{\"namespace\":\"0\"}'><p data" + "-wp-text=\"state.x\">13</p></div>",
            "<div data-wp-interactive=\"0\"><p data-wp-text=\"state.x" + "\">14</p></div>",
                    "<div data-wp-interactive='[1]'><p data-wp-text=\"state.x" + "\">15</p></div>",
                    "<div data-wp-interactive='{\"namespace\":[]}'><p data-wp" + "-text=\"state.x\">16</p></div>",
            "<div data-wp-interactive=' {\"namespace\":\"qw\"}'><p da" + "ta-wp-text=\"state.x\">17</p></div>",
                    "<div data-wp-interactive=\"7\"><p data-wp-text=\"state.x" + "\">18</p></div>"
        };
    }

    private static String[] formsOut() {
        return new String[] {
            "<div data-wp-interactive--x=\"qw\"><p data-wp-text=\"sta" + "te.x\"></p></div>",
                    "<div data-wp-interactive---u=\"qw\"><p data-wp-text=\"st" + "ate.x\"></p></div>",
                    "<div data-wp-interactive='\"qw\"'><p data-wp-text=\"stat" + "e.x\"></p></div>",
            "<div data-wp-interactive=\"qw::x\"><p data-wp-text=\"sta" + "te.x\"></p></div>",
                    "<div data-wp-interactive=\" qw\"><p data-wp-text=\"state" + ".x\"></p></div>",
                    "<div data-wp-interactive=\"qw x\"><p data-wp-text=\"stat" + "e.x\"></p></div>",
            "<div data-wp-interactive='{\"namespace\":\"qw\",\"x\":1}" + "'><p data-wp-text=\"state.x\">X</p></div>",
                    "<div data-wp-interactive='{\"namespace\":\"\"}'><p data-" + "wp-text=\"state.x\"></p></div>",
                    "<div data-wp-interactive='{\"namespace\":\"0\"}'><p data" + "-wp-text=\"state.x\"></p></div>",
            "<div data-wp-interactive=\"0\"><p data-wp-text=\"state.x" + "\"></p></div>",
                    "<div data-wp-interactive='[1]'><p data-wp-text=\"state.x" + "\"></p></div>",
                    "<div data-wp-interactive='{\"namespace\":[]}'><p data-wp" + "-text=\"state.x\"></p></div>",
            "<div data-wp-interactive=' {\"namespace\":\"qw\"}'><p da" + "ta-wp-text=\"state.x\">X</p></div>",
                    "<div data-wp-interactive=\"7\"><p data-wp-text=\"state.x" + "\">SEVEN</p></div>"
        };
    }

    @Test
    void ia19ContextStack() {
        Interactivity api = processing(null);
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"a\":1,\"o\":{\"p\":1,\"q\":2}}'><div data-wp-context='"
                        + "{\"o\":{\"q\":3},\"b\":2}'><i data-wp-text=\"context.a\""
                        + ">.</i><i data-wp-text=\"context.o.p\">.</i><i data-wp-te"
                        + "xt=\"context.o.q\">.</i><i data-wp-text=\"context.b\">.<"
                        + "/i></div><i data-wp-text=\"context.o.q\">.</i><i data-wp"
                        + "-text=\"context.b\">.</i></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"a\":1,\"o\":{\"p\":1,\"q\":2}}'><div data-wp-context='"
                        + "{\"o\":{\"q\":3},\"b\":2}'><i data-wp-text=\"context.a\""
                        + ">1</i><i data-wp-text=\"context.o.p\">1</i><i data-wp-te"
                        + "xt=\"context.o.q\">3</i><i data-wp-text=\"context.b\">2<"
                        + "/i></div><i data-wp-text=\"context.o.q\">2</i><i data-wp"
                        + "-text=\"context.b\"></i></div></div>");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"k\":\"outer\"}' data-wp-context--foo='{\"k\":\"suffix"
                        + "\"}'><div data-wp-context='other::{\"x\":\"X\"}'><i data"
                        + "-wp-text=\"other::context.x\">.</i><i data-wp-text=\"con"
                        + "text.k\">.</i></div><div data-wp-context=\"{not json\"><"
                        + "i data-wp-text=\"context.k\">.</i></div><div data-wp-con"
                        + "text='\"str\"'><i data-wp-text=\"context.k\">.</i></div>" + "</div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"k\":\"outer\"}' data-wp-context--foo='{\"k\":\"suffix"
                        + "\"}'><div data-wp-context='other::{\"x\":\"X\"}'><i data"
                        + "-wp-text=\"other::context.x\">X</i><i data-wp-text=\"con"
                        + "text.k\">outer</i></div><div data-wp-context=\"{not json"
                        + "\"><i data-wp-text=\"context.k\">outer</i></div><div dat"
                        + "a-wp-context='\"str\"'><i data-wp-text=\"context.k\">out" + "er</i></div></div></div>");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"l\":[1,2,3]}'><div data-wp-context='{\"l\":[9]}'><i da"
                        + "ta-wp-text=\"context.l.0\">.</i><i data-wp-text=\"contex"
                        + "t.l.2\">.</i><i data-wp-text=\"context.l.length\">.</i><" + "/div></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"l\":[1,2,3]}'><div data-wp-context='{\"l\":[9]}'><i da"
                        + "ta-wp-text=\"context.l.0\">9</i><i data-wp-text=\"contex"
                        + "t.l.2\">3</i><i data-wp-text=\"context.l.length\">3</i><" + "/div></div></div>");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context---b"
                        + "='{\"k\":\"b\",\"kb\":1}' data-wp-context='{\"k\":\"plai"
                        + "n\"}' data-wp-context---a='{\"k\":\"a\"}'><i data-wp-tex"
                        + "t=\"context.k\">.</i><i data-wp-text=\"context.kb\">.</i" + "></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context---b"
                        + "='{\"k\":\"b\",\"kb\":1}' data-wp-context='{\"k\":\"plai"
                        + "n\"}' data-wp-context---a='{\"k\":\"a\"}'><i data-wp-tex"
                        + "t=\"context.k\">b</i><i data-wp-text=\"context.kb\">1</i" + "></div></div>");
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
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
        assertThat(messages(api))
                .containsExactly("Namespace or reference path cannot be empty. Directive v"
                        + "alue referenced: {\"namespace\":\"0\",\"value\":\"contex"
                        + "t.z\",\"suffix\":null,\"unique_id\":null}");
        Interactivity inf = processing(null);
        assertThat(inf.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"a\":1e400,\"n\":-1e400}'><p data-wp-text=\"context.a\""
                        + ">1</p><p data-x=\"o\" data-wp-bind--data-x=\"context.n\""
                        + ">2</p><p data-wp-class--k=\"context.a\" data-wp-style--w"
                        + "idth=\"context.a\">3</p></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"a\":1e400,\"n\":-1e400}'><p data-wp-text=\"context.a\""
                        + ">INF</p><p  data-wp-bind--data-x=\"context.n\">2</p><p c"
                        + "lass=\"k\" style=\"width:INF;\" data-wp-class--k=\"conte"
                        + "xt.a\" data-wp-style--width=\"context.a\">3</p></div></d" + "iv>");
        assertThat(messages(inf))
                .containsExactly("Attempted to bind a non-finite number to the \"data-x\" "
                        + "attribute. Ensure the state/context property or the deri"
                        + "ved state closure resolves to a finite number or a strin" + "g.");
    }

    @Test
    void ia20Depth() {
        // 511 nested objects decode, 512 do not and the context is inherited
        Interactivity api = processing(null);
        assertThat(api.processDirectives(json(511)))
                .endsWith("<p data-ok=\"false\" data-wp-bind--data-ok=\"!context.a\">x</p></div></div>");
        assertThat(api.processDirectives(json(512)))
                .endsWith("<p data-ok=\"true\" data-wp-bind--data-ok=\"!context.a\">x</p></div></div>");
        assertThat(api.processDirectives(json(513)))
                .endsWith("<p data-ok=\"true\" data-wp-bind--data-ok=\"!context.a\">x</p></div></div>");
        // 512 and 5,000 nested contexts: the innermost elements read the outer context and their own
        for (int n : new int[] {512, 5000}) {
            String out = api.processDirectives(Functions.deepContexts(n));
            assertThat(out.substring(out.indexOf("<p"), out.indexOf("<p") + 80))
                    .isEqualTo("<p data-wp-text=\"context.top\">T</p><p data-wp-text=\"context.d\">1</p></div></div>");
        }
        assertThat(api.notices()).isEmpty();
    }

    private static String json(int depth) {
        return Functions.wrap("<div data-wp-context='" + Functions.deepJson(depth)
                + "'><p data-wp-bind--data-ok=\"!context.a\">x</p></div>");
    }

    @Test
    void ia6SecondPassIsIdempotent() {
        Interactivity api = processing("{\"x\":\"X\"}");
        String once = api.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                + "x\">p</p><div data-wp-context='{\"k\":1}'><i data-wp-cla"
                + "ss--k=\"context.k\" data-wp-bind--title=\"state.x\">i</i" + "></div></div>");
        assertThat(once)
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "x\">X</p><div data-wp-context='{\"k\":1}'><i class=\"k\""
                        + " title=\"X\" data-wp-class--k=\"context.k\" data-wp-bind"
                        + "--title=\"state.x\">i</i></div></div>");
        assertThat(api.processDirectives(once)).isEqualTo(once);
    }

    @Test
    void ib10ItemOutsideAnAccordion() {
        Interactivity api = processing(null);
        api.state("core/accordion", (ObjectNode) Functions.live(
                Functions.json("{\"isOpen\":{\"qw:derived\":\"context:openByDefault\"}}"), "core/accordion"));
        assertThat(api.processDirectives("<div class=\"wp-block-accordion-item is-open\" data-wp-c"
                        + "ontext='{ \"id\": \"accordion-item-1\", \"openByDefault"
                        + "\": true }' data-wp-class--is-open=\"state.isOpen\" data"
                        + "-wp-init=\"callbacks.initAccordionItems\" data-wp-on-win"
                        + "dow--hashchange=\"callbacks.hashChange\"><h3 class=\"wp-"
                        + "block-accordion-heading\"><button class=\"wp-block-accor"
                        + "dion-heading__toggle\" data-wp-on--click=\"actions.toggl"
                        + "e\" id=\"accordion-item-1\" aria-controls=\"accordion-it"
                        + "em-1-panel\" data-wp-bind--aria-expanded=\"state.isOpen"
                        + "\">T</button></h3><div class=\"wp-block-accordion-panel"
                        + "\" id=\"accordion-item-1-panel\" aria-labelledby=\"accor"
                        + "dion-item-1\" data-wp-bind--hidden=\"state.isHidden\" da"
                        + "ta-wp-on--beforematch=\"actions.openPeersOnSearch\">P</d" + "iv></div>"))
                .isEqualTo("<div class=\"wp-block-accordion-item\" data-wp-context='"
                        + "{ \"id\": \"accordion-item-1\", \"openByDefault\": true "
                        + "}' data-wp-class--is-open=\"state.isOpen\" data-wp-init="
                        + "\"callbacks.initAccordionItems\" data-wp-on-window--hash"
                        + "change=\"callbacks.hashChange\"><h3 class=\"wp-block-acc"
                        + "ordion-heading\"><button class=\"wp-block-accordion-head"
                        + "ing__toggle\" data-wp-on--click=\"actions.toggle\" id=\""
                        + "accordion-item-1\" aria-controls=\"accordion-item-1-pane"
                        + "l\" data-wp-bind--aria-expanded=\"state.isOpen\">T</butt"
                        + "on></h3><div class=\"wp-block-accordion-panel\" id=\"acc"
                        + "ordion-item-1-panel\" aria-labelledby=\"accordion-item-1"
                        + "\" data-wp-bind--hidden=\"state.isHidden\" data-wp-on--b"
                        + "eforematch=\"actions.openPeersOnSearch\">P</div></div>");
        assertThat(messages(api))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.i"
                                + "sOpen\",\"suffix\":\"is-open\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.i"
                                + "sOpen\",\"suffix\":\"aria-expanded\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Directive v"
                                + "alue referenced: {\"namespace\":null,\"value\":\"state.i"
                                + "sHidden\",\"suffix\":\"hidden\",\"unique_id\":null}");
        assertThat(api.clientDataJson()).contains("{\"state\":{\"core/accordion\":{\"isOpen\":{}}}}");
    }

    @Test
    void b02DerivedListKeptAfterUnbalancedWalk() {
        Interactivity api = processing("{\"d\":{\"qw:derived\":\"const:\\\"D\\\"\"}}");
        String in = "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "d\">x</p><span></div>";
        assertThat(api.processDirectives(in)).isSameAs(in);
        assertThat(api.clientDataJson())
                .contains("{\"state\":{\"qw\":{\"d\":{}}},\"derivedStateClosures\":" + "{\"qw\":[\"state.d\"]}}");
    }
}
