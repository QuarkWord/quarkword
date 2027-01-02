package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.messages;
import static org.quarkword.lib.wpinteractivity.Functions.processing;

import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

/** The directive name and value grammar: which attributes are directives, their parts, their namespace and value. */
class DirectiveNamesTest {

    @Test
    void ia7SuffixAndUniqueIdGrammar() {
        assertThat(DirectiveNames.parse("data-wp-bind----z")).isEqualTo(new DirectiveNames.Name("bind", "--z", null));
        assertThat(DirectiveNames.parse("data-wp-bind--aria-label---u1"))
                .isEqualTo(new DirectiveNames.Name("bind", "aria-label", "u1"));
        assertThat(DirectiveNames.parse("data-wp-bind--0")).isEqualTo(new DirectiveNames.Name("bind", "0", null));
        assertThat(DirectiveNames.parse("data-wp-bind--")).isEqualTo(new DirectiveNames.Name("bind", null, null));
        assertThat(DirectiveNames.parse("data-wp-context---a"))
                .isEqualTo(new DirectiveNames.Name("context", null, "a"));
        assertThat(DirectiveNames.parse("data-wp-class-----h")).isEqualTo(new DirectiveNames.Name("class", null, "h"));
        assertThat(DirectiveNames.parse("data-wp-class--a----b---c"))
                .isEqualTo(new DirectiveNames.Name("class", "a----b---c", null));
        // --z, data-x--y and title bound; the unique id, "0", empty and "---" suffixes skipped; inserted sorted
        assertThat(processing("{\"a\":\"A\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind-" + "-title="
                                + "\"state.a\" data-wp-bind--aria-label---u1=\"stat" + "e.a\" da"
                                + "ta-wp-bind--data-x--y=\"state.a\" data-wp-bind--" + "0=\"stat"
                                + "e.a\" data-wp-bind--=\"state.a\" data-wp-bind---" + "=\"state"
                                + ".a\" data-wp-bind----z=\"state.a\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p --z=\"A\" dat" + "a-x--y="
                        + "\"A\" title=\"A\" data-wp-bind--title=\"state.a" + "\" data-w"
                        + "p-bind--aria-label---u1=\"state.a\" data-wp-bind" + "--data-x"
                        + "--y=\"state.a\" data-wp-bind--0=\"state.a\" data" + "-wp-bind"
                        + "--=\"state.a\" data-wp-bind---=\"state.a\" data-" + "wp-bind-"
                        + "---z=\"state.a\">x</p></div>");
        // classes: runs of hyphens, a unique id kept in the class name, "0" as a unique id dropped
        assertThat(processing("{\"t\":true}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--a----b"
                                + "---c=\"state.t\" data-wp-class--d---e---f=\"stat" + "e.t\" da"
                                + "ta-wp-class--g---=\"state.t\" data-wp-class-----" + "h=\"stat"
                                + "e.t\" data-wp-class------i=\"state.t\" data-wp-c" + "lass--j-"
                                + "-k=\"state.t\" data-wp-class--l----=\"state.t\" " + "data-wp-"
                                + "class---=\"state.t\" data-wp-class--=\"state.t\"" + " data-wp"
                                + "-class--m---0=\"state.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"----i" + " a----b-"
                        + "--c d---e---f g j--k l---- m\" data-wp-class--a-" + "---b---c"
                        + "=\"state.t\" data-wp-class--d---e---f=\"state.t" + "\" data-w"
                        + "p-class--g---=\"state.t\" data-wp-class-----h=\"" + "state.t"
                        + "\" data-wp-class------i=\"state.t\" data-wp-clas" + "s--j--k="
                        + "\"state.t\" data-wp-class--l----=\"state.t\" dat" + "a-wp-cla"
                        + "ss---=\"state.t\" data-wp-class--=\"state.t\" da" + "ta-wp-cl"
                        + "ass--m---0=\"state.t\">x</p></div>");
        Interactivity zero = processing("{\"t\":true,\"s\":\"S\"}");
        // bind, style and text skip an entry with a unique id, "0" included; a "0" suffix skips text and context
        for (String in : new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-bind-" + "-title--" + "-0=\"state.s\">1</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-style" + "--color-" + "--0=\"state.s\">2</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text-" + "--0=\"st" + "ate.s\">3</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text-" + "-0=\"sta" + "te.s\">6</p></div>"
        }) {
            assertThat(zero.processDirectives(in)).isEqualTo(in);
        }
        assertThat(zero.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--a---0="
                        + "\"state.t\" data-wp-class--b---00=\"state.t\">4<" + "/p></div" + ">"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"a b--" + "-00\" da"
                        + "ta-wp-class--a---0=\"state.t\" data-wp-class--b-" + "--00=\"s" + "tate.t\">4</p></div>");
        assertThat(zero.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---0"
                        + "='{\"k\":\"K\"}'><p data-wp-text=\"context.k\">5" + "</p></di" + "v></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---0"
                        + "='{\"k\":\"K\"}'><p data-wp-text=\"context.k\">K" + "</p></di" + "v></div>");
        assertThat(zero.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text--0="
                        + "'{\"k\":\"K\"}'><p data-wp-text=\"context.k\">7<" + "/p></div" + "></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text--0="
                        + "'{\"k\":\"K\"}'><p data-wp-text=\"context.k\"></" + "p></div>" + "</div>");
        assertThat(zero.processDirectives(
                        "<div data-wp-interactive=\"qw\"><p data-wp-bind-" + "-title--" + "-=\"state.s\">8</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p title=\"S\" d" + "ata-wp-b"
                        + "ind--title---=\"state.s\">8</p></div>");
        assertThat(zero.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--0=\"st"
                        + "ate.t\" data-wp-style--0=\"state.s\" data-wp-bin" + "d--0=\"s" + "tate.s\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--0=\"st"
                        + "ate.t\" data-wp-style--0=\"state.s\" data-wp-bin" + "d--0=\"s" + "tate.s\">x</p></div>");
    }

    @Test
    void ia7InvalidNamesAreInert() {
        assertThat(DirectiveNames.parse("data-wp--bind")).isNull();
        assertThat(DirectiveNames.parse("data-wp-bind.x--title")).isNull();
        assertThat(DirectiveNames.parse("data-wp-b@d")).isNull();
        assertThat(DirectiveNames.parse("data-wp-bind--caf\u00E9")).isNull();
        String in = "<div data-wp-interactive=\"qw\"><p data-wp--bind" + "=\"state"
                + ".a\" data-wp-bind.x--title=\"state.a\" data-wp-=" + "\"state."
                + "a\" data-wp-b@d=\"state.a\" data-wp-on--click=\"" + "actions."
                + "go\" data-wp-init=\"callbacks.i\" data-wp-watch=" + "\"callba"
                + "cks.w\" data-wp-bind-x=\"state.a\">x</p></div>";
        assertThat(processing("{\"a\":\"A\"}").processDirectives(in)).isEqualTo(in);
    }

    @Test
    void ia8UnknownPrefixesUntouched() {
        assertThat(DirectiveNames.parse("data-wp-bind-x")).isEqualTo(new DirectiveNames.Name("bind-x", null, null));
        assertThat(DirectiveNames.parse("data-wp-on--click")).isEqualTo(new DirectiveNames.Name("on", "click", null));
        Interactivity api = processing("{\"a\":\"A\"}");
        String in = Functions.wrap(
                "<p data-wp-on--click=\"actions.go\" data-wp-init" + "=\"c.i\" data-wp-bind-x=\"state.a\">x</p>");
        assertThat(api.processDirectives(in)).isEqualTo(in);
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void ia9EntryOrder() {
        // entries of one prefix run sorted by suffix and then unique id, a missing part first
        assertThat(processing("{\"t\":true}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--zeta="
                                + "\"state.t\" data-wp-class--isOpen=\"state.t\" da" + "ta-wp-cl"
                                + "ass--is-open---a=\"state.t\" data-wp-class--alph" + "a=\"stat"
                                + "e.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"alpha" + " is-open"
                        + "---a isopen zeta\" data-wp-class--zeta=\"state.t" + "\" data-"
                        + "wp-class--isOpen=\"state.t\" data-wp-class--is-o" + "pen---a="
                        + "\"state.t\" data-wp-class--alpha=\"state.t\">x</" + "p></div>");
        // context: the plain entry, then ---a, then ---b; the last wins per key
        assertThat(processing(null)
                        .processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---b"
                                + "='{\"k\":\"b\",\"kb\":1}' data-wp-context='{\"k" + "\":\"plai"
                                + "n\"}' data-wp-context---a='{\"k\":\"a\"}'><i dat" + "a-wp-tex"
                                + "t=\"context.k\">.</i><i data-wp-text=\"context.k" + "b\">.</i" + "></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---b"
                        + "='{\"k\":\"b\",\"kb\":1}' data-wp-context='{\"k" + "\":\"plai"
                        + "n\"}' data-wp-context---a='{\"k\":\"a\"}'><i dat" + "a-wp-tex"
                        + "t=\"context.k\">b</i><i data-wp-text=\"context.k" + "b\">1</i" + "></div></div>");
        // suffixes and ids compare as PHP's <=> compares strings: numeric strings by value (9 before 10, 10 equal to
        // 1e1 and 010, ties kept in their order), others byte by byte
        Interactivity order = processing("{\"s\":\"v\",\"t\":true}");
        for (int i = 0; i < 4; i++) {
            assertThat(order.processDirectives(contextIdsIn()[i])).isEqualTo(contextIdsOut()[i]);
        }
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--a---10"
                        + "=\"state.t\" data-wp-class--a---9=\"state.t\" da" + "ta-wp-cl"
                        + "ass--a---09=\"state.t\" data-wp-class--a---1e1=" + "\"state.t" + "\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"a---9" + " a---09 "
                        + "a---10 a---1e1\" data-wp-class--a---10=\"state.t" + "\" data-"
                        + "wp-class--a---9=\"state.t\" data-wp-class--a---0" + "9=\"stat"
                        + "e.t\" data-wp-class--a---1e1=\"state.t\">x</p></" + "div>");
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--10=\"s"
                        + "tate.t\" data-wp-class--9=\"state.t\" data-wp-cl" + "ass--b="
                        + "\"state.t\" data-wp-class--1e1=\"state.t\" data-" + "wp-class"
                        + "--09=\"state.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"9 09 " + "10 1e1 b"
                        + "\" data-wp-class--10=\"state.t\" data-wp-class--" + "9=\"stat"
                        + "e.t\" data-wp-class--b=\"state.t\" data-wp-class" + "--1e1=\""
                        + "state.t\" data-wp-class--09=\"state.t\">x</p></d" + "iv>");
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-style" + "--10=\"s"
                        + "tate.s\" data-wp-style--9=\"state.s\" data-wp-st" + "yle--a="
                        + "\"state.s\" data-wp-style--b=\"state.s\">x</p></" + "div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p style=\"9:v;1" + "0:v;a:v;"
                        + "b:v;\" data-wp-style--10=\"state.s\" data-wp-sty" + "le--9=\""
                        + "state.s\" data-wp-style--a=\"state.s\" data-wp-s" + "tyle--b=" + "\"state.s\">x</p></div>");
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--30=\"s"
                        + "tate.t\" data-wp-class--1e1=\"state.t\" data-wp-" + "class--6"
                        + "=\"state.t\" data-wp-class--21=\"state.t\" data-" + "wp-class"
                        + "--12=\"state.t\" data-wp-class--010=\"state.t\" " + "data-wp-"
                        + "class--23=\"state.t\" data-wp-class--10=\"state." + "t\" data"
                        + "-wp-class--1=\"state.t\" data-wp-class--33=\"sta" + "te.t\" d"
                        + "ata-wp-class--31=\"state.t\" data-wp-class--15=" + "\"state.t"
                        + "\" data-wp-class--19=\"state.t\" data-wp-class--" + "29=\"sta"
                        + "te.t\" data-wp-class--25=\"state.t\" data-wp-cla" + "ss--5=\""
                        + "state.t\" data-wp-class--7=\"state.t\" data-wp-c" + "lass--0="
                        + "\"state.t\" data-wp-class--16=\"state.t\" data-w" + "p-class-"
                        + "-27=\"state.t\" data-wp-class--14=\"state.t\" da" + "ta-wp-cl"
                        + "ass--13=\"state.t\" data-wp-class--007=\"state.t" + "\" data-"
                        + "wp-class--32=\"state.t\" data-wp-class--05=\"sta" + "te.t\" d"
                        + "ata-wp-class--0=\"state.t\" data-wp-class--22=\"" + "state.t"
                        + "\" data-wp-class--2=\"state.t\" data-wp-class--1" + "1=\"stat"
                        + "e.t\" data-wp-class--20=\"state.t\" data-wp-clas" + "s--9=\"s"
                        + "tate.t\" data-wp-class--17=\"state.t\" data-wp-c" + "lass--26"
                        + "=\"state.t\" data-wp-class--24=\"state.t\" data-" + "wp-class"
                        + "--4=\"state.t\" data-wp-class--8=\"state.t\" dat" + "a-wp-cla"
                        + "ss--28=\"state.t\" data-wp-class--3=\"state.t\" " + "data-wp-"
                        + "class--2e0=\"state.t\" data-wp-class--18=\"state" + ".t\">x</" + "p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"1 2 2" + "e0 3 4 5"
                        + " 05 6 7 007 8 9 1e1 010 10 11 12 13 14 15 16 17 " + "18 19 20"
                        + " 21 22 23 24 25 26 27 28 29 30 31 32 33\" data-w" + "p-class-"
                        + "-30=\"state.t\" data-wp-class--1e1=\"state.t\" d" + "ata-wp-c"
                        + "lass--6=\"state.t\" data-wp-class--21=\"state.t" + "\" data-w"
                        + "p-class--12=\"state.t\" data-wp-class--010=\"sta" + "te.t\" d"
                        + "ata-wp-class--23=\"state.t\" data-wp-class--10=" + "\"state.t"
                        + "\" data-wp-class--1=\"state.t\" data-wp-class--3" + "3=\"stat"
                        + "e.t\" data-wp-class--31=\"state.t\" data-wp-clas" + "s--15=\""
                        + "state.t\" data-wp-class--19=\"state.t\" data-wp-" + "class--2"
                        + "9=\"state.t\" data-wp-class--25=\"state.t\" data" + "-wp-clas"
                        + "s--5=\"state.t\" data-wp-class--7=\"state.t\" da" + "ta-wp-cl"
                        + "ass--0=\"state.t\" data-wp-class--16=\"state.t\"" + " data-wp"
                        + "-class--27=\"state.t\" data-wp-class--14=\"state" + ".t\" dat"
                        + "a-wp-class--13=\"state.t\" data-wp-class--007=\"" + "state.t"
                        + "\" data-wp-class--32=\"state.t\" data-wp-class--" + "05=\"sta"
                        + "te.t\" data-wp-class--0=\"state.t\" data-wp-clas" + "s--22=\""
                        + "state.t\" data-wp-class--2=\"state.t\" data-wp-c" + "lass--11"
                        + "=\"state.t\" data-wp-class--20=\"state.t\" data-" + "wp-class"
                        + "--9=\"state.t\" data-wp-class--17=\"state.t\" da" + "ta-wp-cl"
                        + "ass--26=\"state.t\" data-wp-class--24=\"state.t" + "\" data-w"
                        + "p-class--4=\"state.t\" data-wp-class--8=\"state." + "t\" data"
                        + "-wp-class--28=\"state.t\" data-wp-class--3=\"sta" + "te.t\" d"
                        + "ata-wp-class--2e0=\"state.t\" data-wp-class--18=" + "\"state." + "t\">x</p></div>");
        // the comparison is not transitive (9 < 10 < 1a < 9): up to 16 entries, PHP's own sort decides
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--10=\"s"
                        + "tate.t\" data-wp-class--9=\"state.t\" data-wp-cl" + "ass--1a=" + "\"state.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"1a 9 " + "10\" dat"
                        + "a-wp-class--10=\"state.t\" data-wp-class--9=\"st" + "ate.t\" "
                        + "data-wp-class--1a=\"state.t\">x</p></div>");
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--1a=\"s"
                        + "tate.t\" data-wp-class--10=\"state.t\" data-wp-c" + "lass--9="
                        + "\"state.t\" data-wp-class--2=\"state.t\" data-wp" + "-class--"
                        + "1b=\"state.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"9 10 " + "1a 1b 2"
                        + "\" data-wp-class--1a=\"state.t\" data-wp-class--" + "10=\"sta"
                        + "te.t\" data-wp-class--9=\"state.t\" data-wp-clas" + "s--2=\"s"
                        + "tate.t\" data-wp-class--1b=\"state.t\">x</p></div>");
        assertThat(order.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class" + "--10=\"s"
                        + "tate.t\" data-wp-class--9=\"state.t\" data-wp-cl" + "ass--1a="
                        + "\"state.t\" data-wp-class--20=\"state.t\" data-w" + "p-class-"
                        + "-19=\"state.t\" data-wp-class--2a=\"state.t\" da" + "ta-wp-cl"
                        + "ass--b=\"state.t\" data-wp-class--30=\"state.t\"" + " data-wp"
                        + "-class--29=\"state.t\" data-wp-class--3a=\"state" + ".t\" dat"
                        + "a-wp-class--c=\"state.t\" data-wp-class--0=\"sta" + "te.t\" d"
                        + "ata-wp-class--00=\"state.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"00 9 " + "10 19 1a"
                        + " 20 29 2a 30 3a b c\" data-wp-class--10=\"state." + "t\" data"
                        + "-wp-class--9=\"state.t\" data-wp-class--1a=\"sta" + "te.t\" d"
                        + "ata-wp-class--20=\"state.t\" data-wp-class--19=" + "\"state.t"
                        + "\" data-wp-class--2a=\"state.t\" data-wp-class--" + "b=\"stat"
                        + "e.t\" data-wp-class--30=\"state.t\" data-wp-clas" + "s--29=\""
                        + "state.t\" data-wp-class--3a=\"state.t\" data-wp-" + "class--c"
                        + "=\"state.t\" data-wp-class--0=\"state.t\" data-w" + "p-class-"
                        + "-00=\"state.t\">x</p></div>");
        // the ids are compared only when the suffixes are the same string: 10 and 010 tie and keep their order
        Interactivity equal = processing("{\"s\":\"v\",\"t\":true}");
        for (int i = 0; i < 5; i++) {
            assertThat(equal.processDirectives(equalIn()[i])).isEqualTo(equalOut()[i]);
        }
        assertThat(PhpValues.compareStrings("9", "10")).isEqualTo(-1);
        assertThat(PhpValues.compareStrings("10", "1e1")).isZero();
        assertThat(PhpValues.compareStrings("010", "10")).isZero();
        assertThat(PhpValues.compareStrings("10", "1a")).isEqualTo(-1);
        assertThat(PhpValues.compareStrings("1a", "9")).isEqualTo(-1);
        assertThat(PhpValues.compareStrings(null, "0")).isEqualTo(-1);
    }

    private static String[] equalIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-class" + "--10---b"
                    + "=\"state.t\" data-wp-class--010---a=\"state.t\">" + "x</p></d" + "iv>",
            "<div data-wp-interactive=\"qw\"><p data-wp-class" + "--1e1---"
                    + "b=\"state.t\" data-wp-class--10---a=\"state.t\" " + "data-wp-"
                    + "class--9=\"state.t\">x</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-class" + "--10---b"
                    + "=\"state.t\" data-wp-class--10---a=\"state.t\" d" + "ata-wp-c"
                    + "lass--010---c=\"state.t\">x</p></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text--1e"
                    + "1---a='{\"v\":\"x\"}' data-wp-context---b='{\"v" + "\":\"b\"}"
                    + "' data-wp-context---a='{\"v\":\"a\"}'><p data-wp" + "-text=\"" + "context.v\">x</p></div></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-style" + "--010---"
                    + "u=\"state.s\" data-wp-style--10=\"state.s\" data" + "-wp-styl" + "e--9=\"state.s\">x</p></div>"
        };
    }

    private static String[] equalOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p class=\"10---" + "b 010---"
                    + "a\" data-wp-class--10---b=\"state.t\" data-wp-cl" + "ass--010" + "---a=\"state.t\">x</p></div>",
            "<div data-wp-interactive=\"qw\"><p class=\"9 1e1" + "---b 10-"
                    + "--a\" data-wp-class--1e1---b=\"state.t\" data-wp" + "-class--"
                    + "10---a=\"state.t\" data-wp-class--9=\"state.t\">" + "x</p></d" + "iv>",
            "<div data-wp-interactive=\"qw\"><p class=\"10---" + "a 10---b"
                    + " 010---c\" data-wp-class--10---b=\"state.t\" dat" + "a-wp-cla"
                    + "ss--10---a=\"state.t\" data-wp-class--010---c=\"" + "state.t" + "\">x</p></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text--1e"
                    + "1---a='{\"v\":\"x\"}' data-wp-context---b='{\"v" + "\":\"b\"}"
                    + "' data-wp-context---a='{\"v\":\"a\"}'><p data-wp" + "-text=\"" + "context.v\">b</p></div></div>",
            "<div data-wp-interactive=\"qw\"><p style=\"9:v;1" + "0:v;\" d"
                    + "ata-wp-style--010---u=\"state.s\" data-wp-style-" + "-10=\"st"
                    + "ate.s\" data-wp-style--9=\"state.s\">x</p></div>"
        };
    }

    private static String[] contextIdsIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "0='{\"v\":\"ten\"}' data-wp-context---9='{\"v\":" + "\"nine\""
                    + "}'><p data-wp-text=\"context.v\">x</p></div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "e1='{\"v\":\"1e1\"}' data-wp-context---10='{\"v" + "\":\"ten"
                    + "\"}' data-wp-context---9='{\"v\":\"nine\"}'><p d" + "ata-wp-t"
                    + "ext=\"context.v\">x</p></div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---0"
                    + "10='{\"v\":\"010\"}' data-wp-context---10='{\"v" + "\":\"ten"
                    + "\"}'><p data-wp-text=\"context.v\">x</p></div></" + "div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "0='{\"v\":\"ten\"}' data-wp-context---010='{\"v" + "\":\"010"
                    + "\"}'><p data-wp-text=\"context.v\">x</p></div></" + "div>"
        };
    }

    private static String[] contextIdsOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "0='{\"v\":\"ten\"}' data-wp-context---9='{\"v\":" + "\"nine\""
                    + "}'><p data-wp-text=\"context.v\">ten</p></div></" + "div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "e1='{\"v\":\"1e1\"}' data-wp-context---10='{\"v" + "\":\"ten"
                    + "\"}' data-wp-context---9='{\"v\":\"nine\"}'><p d" + "ata-wp-t"
                    + "ext=\"context.v\">ten</p></div></div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---0"
                    + "10='{\"v\":\"010\"}' data-wp-context---10='{\"v" + "\":\"ten"
                    + "\"}'><p data-wp-text=\"context.v\">ten</p></div>" + "</div>",
            "<div data-wp-interactive=\"qw\"><div data-wp-con" + "text---1"
                    + "0='{\"v\":\"ten\"}' data-wp-context---010='{\"v" + "\":\"010"
                    + "\"}'><p data-wp-text=\"context.v\">010</p></div>" + "</div>"
        };
    }

    @Test
    void d5CyclicOrderOfManyEntries() {
        // more than 16 entries whose comparison is not transitive: WordPress's hybrid sort gives
        // "10 19 1a 20 29 2a 30 39 3a 9 40 ...", this library's stable merge sort gives the order below; never a throw
        StringBuilder p = new StringBuilder("<p");
        for (int k = 1; k <= 6; k++) {
            for (String suffix : new String[] {k * 10 + "", (k * 10 - 1) + "", k + "a"}) {
                p.append(" data-wp-class--").append(suffix).append("=\"state.t\"");
            }
        }
        String out = processing("{\"t\":true}")
                .processDirectives(Functions.wrap(p.append(">x</p>").toString()));
        assertThat(out)
                .startsWith("<div data-wp-interactive=\"qw\"><p class=\"19 1a 9 10 20 29 2a 30 39 3a 40 49 4a 50"
                        + " 59 5a 60 6a\"");
        // the same comparison over 10,000 entries in any order: linearithmic, no exception from the sort
        StringBuilder many = new StringBuilder("<p");
        for (int i = 0; i < 10_000; i++) {
            String[] forms = {Integer.toString(i % 97), (i % 89) + "a", "0" + (i % 83), (i % 7) + "e1"};
            many.append(" data-wp-class--")
                    .append(forms[i % 4])
                    .append("---")
                    .append(i)
                    .append("=\"state.t\"");
        }
        assertThat(processing("{\"t\":true}")
                        .processDirectives(Functions.wrap(many.append(">x</p>").toString())))
                .contains(" class=\"");
    }

    @Test
    void ia10ValueSplitAndJsonDecode() {
        assertThat(DirectiveNames.value("a::b::c", "qw"))
                .isEqualTo(new DirectiveNames.Value("a", TextNode.valueOf("b::c")));
        assertThat(DirectiveNames.value("$x::state.a", "qw"))
                .isEqualTo(new DirectiveNames.Value("qw", TextNode.valueOf("$x::state.a")));
        assertThat(DirectiveNames.value("::state.a", "qw"))
                .isEqualTo(new DirectiveNames.Value("qw", TextNode.valueOf("::state.a")));
        assertThat(DirectiveNames.value("qw::", null))
                .isEqualTo(new DirectiveNames.Value(null, TextNode.valueOf("qw::")));
        assertThat(DirectiveNames.value("qw::\nstate.x", null))
                .isEqualTo(new DirectiveNames.Value(null, TextNode.valueOf("qw::\nstate.x")));
        assertThat(DirectiveNames.value("123", "qw").value().longValue()).isEqualTo(123);
        assertThat(DirectiveNames.value("true", "qw")).isEqualTo(new DirectiveNames.Value("qw", BooleanNode.TRUE));
        assertThat(DirectiveNames.value("1.5", "qw").value()).isEqualTo(DoubleNode.valueOf(1.5));
        assertThat(DirectiveNames.value("null", "qw"))
                .isEqualTo(new DirectiveNames.Value("qw", NullNode.getInstance()));
        assertThat(DirectiveNames.value(" null", "qw"))
                .isEqualTo(new DirectiveNames.Value("qw", TextNode.valueOf(" null")));
        assertThat(DirectiveNames.value("\"state.a\"", "qw"))
                .isEqualTo(new DirectiveNames.Value("qw", TextNode.valueOf("state.a")));
        assertThat(processing(null)
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"other:"
                                + ":state.a\">1</p><p data-wp-text=\"core/x::state." + "a\">2</p"
                                + "><p data-wp-text=\"a::b::c\">3</p><p data-wp-tex" + "t=\"qw::"
                                + "\">4</p><p data-wp-text=\"$x::state.a\">5</p><p " + "data-wp-"
                                + "text=\"::state.a\">6</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"other:"
                        + ":state.a\"></p><p data-wp-text=\"core/x::state.a" + "\"></p><"
                        + "p data-wp-text=\"a::b::c\"></p><p data-wp-text=" + "\"qw::\">"
                        + "</p><p data-wp-text=\"$x::state.a\"></p><p data-" + "wp-text=" + "\"::state.a\"></p></div>");
        Interactivity states = processing(null);
        states.state("other", (com.fasterxml.jackson.databind.node.ObjectNode) Functions.json("{\"a\":\"OTHER\"}"));
        states.state("core/x", (com.fasterxml.jackson.databind.node.ObjectNode) Functions.json("{\"a\":\"COREX\"}"));
        states.state("a", (com.fasterxml.jackson.databind.node.ObjectNode) Functions.json("{\"b::c\":\"weird\"}"));
        assertThat(states.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"other:"
                        + ":state.a\">1</p><p data-wp-text=\"core/x::state." + "a\">2</p"
                        + "><p data-wp-text=\"a::state.b::c\">3</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"other:"
                        + ":state.a\">OTHER</p><p data-wp-text=\"core/x::st" + "ate.a\">"
                        + "COREX</p><p data-wp-text=\"a::state.b::c\">weird" + "</p></di" + "v>");
        assertThat(processing("{\"x\":\"X\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><i data-wp-text=" + "\"qw::\n"
                                + "state.x\">1</i><i data-wp-text=\"\u00E9::state.x" + "\">2</i>"
                                + "<i data-wp-text=\"q.w::state.x\">3</i><i data-wp" + "-text=\""
                                + "qw:::state.x\">4</i><i data-wp-text=\"qw::::stat" + "e.x\">5<"
                                + "/i><i data-wp-text=\"_-/::state.x\">6</i><i data" + "-wp-text"
                                + "=\"qw::&quot;state.x&quot;\">7</i><i data-wp-tex" + "t=\"qw :"
                                + ":state.x\">8</i></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><i data-wp-text=" + "\"qw::\n"
                        + "state.x\"></i><i data-wp-text=\"\u00E9::state.x" + "\"></i><i"
                        + " data-wp-text=\"q.w::state.x\"></i><i data-wp-te" + "xt=\"qw:"
                        + "::state.x\"></i><i data-wp-text=\"qw::::state.x" + "\"></i><i"
                        + " data-wp-text=\"_-/::state.x\"></i><i data-wp-te" + "xt=\"qw:"
                        + ":&quot;state.x&quot;\">X</i><i data-wp-text=\"qw" + " ::state" + ".x\"></i></div>");
        Interactivity scalars = processing("{\"a\":\"quoted-path\"}");
        assertThat(scalars.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"&quot;"
                        + "state.a&quot;\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"&quot;"
                        + "state.a&quot;\">quoted-path</p></div>");
        String nul = "<div data-wp-interactive=\"qw\"><p data-wp-text=\"null\"" + ">x</p></div>";
        assertThat(scalars.processDirectives(nul)).isEqualTo(nul);
        String zero = "<div data-wp-interactive=\"qw\"><p data-wp-text=\"0\">x<" + "/p></div>";
        assertThat(scalars.processDirectives(zero)).isEqualTo(zero);
    }

    @Test
    void ia12EmptyValues() {
        Interactivity api = processing(null);
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"\">kee"
                        + "p?</p><p hidden data-wp-bind--hidden>b</p><p dat" + "a-wp-cla" + "ss--c>c</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=" + "\"\">kee"
                        + "p?</p><p  data-wp-bind--hidden>b</p><p data-wp-c" + "lass--c>" + "c</p></div>");
        assertThat(messages(api))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":null,\""
                                + "suffix\":\"hidden\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":null,\""
                                + "suffix\":\"c\",\"unique_id\":null}");
        assertThat(api.notices().get(0).function()).isEqualTo("WP_Interactivity_API::evaluate");
        Interactivity falsy = processing("{\"t\":true}");
        assertThat(falsy.processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-bind-" + "-data-a="
                        + "\"false\" data-wp-bind--data-b=\"0.0\" data-wp-b" + "ind--dat"
                        + "a-c=\"-0.0\" data-wp-bind--data-d=\"!\" data-wp-" + "bind--da"
                        + "ta-e=\"0\" data-wp-bind--data-f=\"[]\" data-wp-b" + "ind--dat"
                        + "a-g=\"{}\" data-wp-bind--data-h=\" null\" data-w" + "p-bind--"
                        + "data-i=\"core/x::\" data-wp-bind--data-j=\"1e400" + "\" data-"
                        + "wp-bind--data-k=\"&quot;&quot;\" data-wp-bind--d" + "ata-l=\""
                        + "&quot;\\u00e9/&quot;\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-d=\"true" + "\" data-"
                        + "wp-bind--data-a=\"false\" data-wp-bind--data-b=" + "\"0.0\" d"
                        + "ata-wp-bind--data-c=\"-0.0\" data-wp-bind--data-" + "d=\"!\" "
                        + "data-wp-bind--data-e=\"0\" data-wp-bind--data-f=" + "\"[]\" d"
                        + "ata-wp-bind--data-g=\"{}\" data-wp-bind--data-h=" + "\" null"
                        + "\" data-wp-bind--data-i=\"core/x::\" data-wp-bin" + "d--data-"
                        + "j=\"1e400\" data-wp-bind--data-k=\"&quot;&quot;" + "\" data-w"
                        + "p-bind--data-l=\"&quot;\\u00e9/&quot;\">x</p></d" + "iv>");
        assertThat(messages(falsy))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":false,"
                                + "\"suffix\":\"data-a\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":0,\"suf"
                                + "fix\":\"data-b\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":-0,\"su"
                                + "ffix\":\"data-c\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":null,\""
                                + "suffix\":\"data-e\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":[],\"su"
                                + "ffix\":\"data-f\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":[],\"su"
                                + "ffix\":\"data-g\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"qw\",\"value\"" + ":\"\",\""
                                + "suffix\":\"data-k\",\"unique_id\":null}");
        Interactivity slash = processing(null);
        assertThat(slash.processDirectives("<div data-wp-interactive=\"core/x\"><p data-wp-b" + "ind--dat"
                        + "a-a=\"false\" data-wp-text=\"0.0\">x</p><p data-" + "wp-text="
                        + "\"false\">y</p><p data-wp-text=\"[]\">z</p><p da" + "ta-wp-cl"
                        + "ass--c=\"{}\">w</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"core/x\"><p data-wp-b" + "ind--dat"
                        + "a-a=\"false\" data-wp-text=\"0.0\">x</p><p data-" + "wp-text="
                        + "\"false\">y</p><p data-wp-text=\"[]\">z</p><p da" + "ta-wp-cl"
                        + "ass--c=\"{}\">w</p></div>");
        assertThat(messages(slash))
                .containsExactly(
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"core\\/x\",\"v" + "alue\":f"
                                + "alse,\"suffix\":\"data-a\",\"unique_id\":null}",
                        "Namespace or reference path cannot be empty. Dir" + "ective v"
                                + "alue referenced: {\"namespace\":\"core\\/x\",\"v" + "alue\":["
                                + "],\"suffix\":\"c\",\"unique_id\":null}");
    }

    @Test
    void ia35ItemNamesFromSuffixes() {
        assertThat(DirectiveNames.kebabToCamelCase("my-item")).isEqualTo("myItem");
        assertThat(DirectiveNames.kebabToCamelCase("My-Item")).isEqualTo("myItem");
        assertThat(DirectiveNames.kebabToCamelCase("x-y-z")).isEqualTo("xYZ");
        assertThat(DirectiveNames.kebabToCamelCase("item-")).isEqualTo("item");
        assertThat(DirectiveNames.kebabToCamelCase("a_b")).isEqualTo("a_b");
        assertThat(DirectiveNames.kebabToCamelCase("a--b")).isEqualTo("a-B");
        assertThat(DirectiveNames.kebabToCamelCase("a-1b")).isEqualTo("a-1b");
        assertThat(DirectiveNames.kebabToCamelCase("a-_b")).isEqualTo("a-_b");
    }
}
