package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.processing;
import static org.quarkword.lib.wpinteractivity.Functions.wrap;

import org.junit.jupiter.api.Test;

/** {@code data-wp-class}, {@code data-wp-style} and {@code data-wp-text}, byte for byte. */
class ClassStyleTextTest {

    private static final String SEEK_MESSAGE = "Too many calls to seek() - this can lead to performance issues.";

    @Test
    void ia32ClassNamesAndTruthiness() {
        assertThat(processing("{\"one\":1,\"s\":\"yes\",\"zero\":0,\"es\":\"\",\"s0\":"
                                + "\"0\",\"ea\":[],\"l1\":[1],\"t\":true}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class--a=\"st"
                                + "ate.one\" data-wp-class--b=\"state.s\">1</p><p class=\"k"
                                + "eep rm\" data-wp-class--rm=\"state.zero\">2</p><p class="
                                + "\"only\" data-wp-class--only=\"state.es\">3</p><p class="
                                + "\"x\" data-wp-class--y=\"state.s0\" data-wp-class--z=\"s"
                                + "tate.ea\" data-wp-class--w=\"state.l1\" data-wp-class--v"
                                + "=\"state.missing\" data-wp-class--x=\"state.t\">4</p></d" + "iv>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"a b\" data-wp"
                        + "-class--a=\"state.one\" data-wp-class--b=\"state.s\">1</"
                        + "p><p class=\"keep\" data-wp-class--rm=\"state.zero\">2</"
                        + "p><p  data-wp-class--only=\"state.es\">3</p><p class=\"x"
                        + " w\" data-wp-class--y=\"state.s0\" data-wp-class--z=\"st"
                        + "ate.ea\" data-wp-class--w=\"state.l1\" data-wp-class--v="
                        + "\"state.missing\" data-wp-class--x=\"state.t\">4</p></di" + "v>");
        assertThat(processing("{\"t\":true,\"f\":false}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p class=\"  a   b a \" "
                                + "data-wp-class--a=\"state.f\" data-wp-class--c=\"state.t" + "\">1</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"b c\" data-wp"
                        + "-class--a=\"state.f\" data-wp-class--c=\"state.t\">1</p>" + "</div>");
        assertThat(processing("{\"t\":true}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-class--zeta="
                                + "\"state.t\" data-wp-class--isOpen=\"state.t\" data-wp-cl"
                                + "ass--is-open---a=\"state.t\" data-wp-class--alpha=\"stat" + "e.t\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"alpha is-open"
                        + "---a isopen zeta\" data-wp-class--zeta=\"state.t\" data-"
                        + "wp-class--isOpen=\"state.t\" data-wp-class--is-open---a="
                        + "\"state.t\" data-wp-class--alpha=\"state.t\">x</p></div>");
    }

    @Test
    void ia33StyleRebuild() {
        assertThat(processing("{\"red\":\"red\",\"none\":null}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-style--color="
                                + "\"state.red\">1</p><p style=\"background:green\" data-wp"
                                + "-style--color=\"state.red\">2</p><p style=\"color: blue;"
                                + " margin:0\" data-wp-style--color=\"state.red\">3</p><p s"
                                + "tyle=\"color:blue;margin:0;\" data-wp-style--color=\"sta"
                                + "te.none\">4</p><p style=\"color:blue\" data-wp-style--co"
                                + "lor=\"state.none\">5</p><p data-wp-style--color=\"state." + "none\">6</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p style=\"color:red;\" "
                        + "data-wp-style--color=\"state.red\">1</p><p style=\"backg"
                        + "round:green;color:red;\" data-wp-style--color=\"state.re"
                        + "d\">2</p><p style=\"margin:0;color:red;\" data-wp-style-"
                        + "-color=\"state.red\">3</p><p style=\"margin:0;\" data-wp"
                        + "-style--color=\"state.none\">4</p><p  data-wp-style--col"
                        + "or=\"state.none\">5</p><p data-wp-style--color=\"state.n" + "one\">6</p></div>");
        assertThat(processing("{\"imp\":\"red !important\",\"semi\":\"  red ;; \",\"s0"
                                + "\":\"0\",\"i0\":0,\"i5\":5,\"t\":true,\"q\":\"\\\"A\\\" " + "<b>\",\"es\":\"\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-style--color="
                                + "\"state.imp\">1</p><p data-wp-style--color=\"state.semi"
                                + "\">2</p><p data-wp-style--width=\"state.s0\">3</p><p dat"
                                + "a-wp-style--width=\"state.i0\">4</p><p data-wp-style--wi"
                                + "dth=\"state.i5\">5</p><p data-wp-style--width=\"state.t"
                                + "\">6</p><p data-wp-style--font-family=\"state.q\">7</p><"
                                + "p data-wp-style--color=\"state.es\">8</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p style=\"color:red !im"
                        + "portant;\" data-wp-style--color=\"state.imp\">1</p><p st"
                        + "yle=\"color:red ;\" data-wp-style--color=\"state.semi\">"
                        + "2</p><p data-wp-style--width=\"state.s0\">3</p><p data-w"
                        + "p-style--width=\"state.i0\">4</p><p style=\"width:5;\" d"
                        + "ata-wp-style--width=\"state.i5\">5</p><p style=\"width:1"
                        + ";\" data-wp-style--width=\"state.t\">6</p><p style=\"fon"
                        + "t-family:&quot;A&quot; &lt;b&gt;;\" data-wp-style--font-"
                        + "family=\"state.q\">7</p><p data-wp-style--color=\"state." + "es\">8</p></div>");
        // the value cut at a second colon, "foo:;", case-sensitive names, custom properties, unique ids skipped
        assertThat(processing("{\"red\":\"red\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p style=\"background:ur"
                                + "l(http://x/y.png);color:blue\" data-wp-style--color=\"st"
                                + "ate.red\">1</p><p style=\"foo;color:blue\" data-wp-style"
                                + "--color=\"state.red\">2</p><p style=\"COLOR:blue\" data-"
                                + "wp-style--color=\"state.red\">3</p><p data-wp-style----x"
                                + "=\"state.red\">4</p><p data-wp-style--color---u=\"state."
                                + "red\">5</p><p style data-wp-style--color=\"state.red\">6" + "</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p style=\"background:ur"
                        + "l(http;color:red;\" data-wp-style--color=\"state.red\">1"
                        + "</p><p style=\"foo:;color:red;\" data-wp-style--color=\""
                        + "state.red\">2</p><p style=\"COLOR:blue;color:red;\" data"
                        + "-wp-style--color=\"state.red\">3</p><p style=\"--x:red;"
                        + "\" data-wp-style----x=\"state.red\">4</p><p data-wp-styl"
                        + "e--color---u=\"state.red\">5</p><p style=\"color:red;\" "
                        + "data-wp-style--color=\"state.red\">6</p></div>");
        assertThat(processing("{\"s\":\"S\",\"z\":\"0\",\"sp\":\"  ;  \",\"f\":1.5,\"in"
                                + "f\":{\"qw:derived\":\"const:1e400\"},\"t\":true,\"e\":[]"
                                + ",\"zz\":\" 0 \",\"nz\":-0.0,\"tab\":\"\\t1\\u000b;\\n\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p style=\"0\" data-wp-s"
                                + "tyle--color=\"state.s\">1</p><p style=\"a:b:c;d\" data-w"
                                + "p-style--a=\"state.s\">2</p><p style=\";;;\" data-wp-sty"
                                + "le--color=\"state.z\">3</p><p style=\"color:red\" data-w"
                                + "p-style--color=\"state.sp\">4</p><p data-wp-style--color"
                                + "=\"state.f\">5</p><p data-wp-style--color=\"state.inf\">"
                                + "6</p><p style=\"x:1\" data-wp-style--x=\"state.t\">7</p>"
                                + "<p style=\"&quot;a&quot;:b\" data-wp-style--c=\"state.s"
                                + "\">8</p><p data-wp-style--Color=\"state.s\">9</p><p styl"
                                + "e=\"width:1\" data-wp-style--width=\"state.e\">10</p><p "
                                + "style=\"width:1\" data-wp-style--width=\"state.zz\">11</"
                                + "p><p style=\"width:1\" data-wp-style--width=\"state.nz\""
                                + ">12</p><p data-wp-style--width=\"state.tab\">13</p></div" + ">"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p style=\"color:S;\" da"
                        + "ta-wp-style--color=\"state.s\">1</p><p style=\"d:;a:S;\""
                        + " data-wp-style--a=\"state.s\">2</p><p  data-wp-style--co"
                        + "lor=\"state.z\">3</p><p  data-wp-style--color=\"state.sp"
                        + "\">4</p><p style=\"color:1.5;\" data-wp-style--color=\"s"
                        + "tate.f\">5</p><p style=\"color:INF;\" data-wp-style--col"
                        + "or=\"state.inf\">6</p><p style=\"x:1;\" data-wp-style--x"
                        + "=\"state.t\">7</p><p style=\"&quot;a&quot;:b;c:S;\" data"
                        + "-wp-style--c=\"state.s\">8</p><p style=\"color:S;\" data"
                        + "-wp-style--Color=\"state.s\">9</p><p  data-wp-style--wid"
                        + "th=\"state.e\">10</p><p  data-wp-style--width=\"state.zz"
                        + "\">11</p><p  data-wp-style--width=\"state.nz\">12</p><p "
                        + "style=\"width:1\u000B;\" data-wp-style--width=\"state.ta" + "b\">13</p></div>");
        assertThat(StyleMerge.merge("background:url(http://x/y.png);color:blue", "color", "red"))
                .isEqualTo("background:url(http;color:red;");
        assertThat(StyleMerge.merge("foo;color:blue", "color", "  red ;; ")).isEqualTo("foo:;color:red ;");
        assertThat(StyleMerge.merge("color:blue", "color", null)).isEmpty();
    }

    @Test
    void ia34TextBytes() {
        // &#039; where a bind writes &apos;, valid character references kept (esc_html twice), 1.0E+25
        assertThat(processing("{\"h\":\"<b>\\\"x\\\" & 'y'</b>\",\"amp\":\"&amp; &copy;"
                                + " &#169; &#x41; &bogus;\",\"lt\":\"&lt;script&gt;\",\"nl"
                                + "\":\"a\\nb\",\"num\":\"12\",\"ent\":\"a&b\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                                + "h\">1</p><p data-wp-text=\"state.amp\">2</p><p data-wp-t"
                                + "ext=\"state.lt\">3</p><p data-wp-text=\"state.nl\">4</p>"
                                + "<p data-wp-text=\"state.num\">6</p><p data-wp-text=\"sta" + "te.ent\">7</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "h\">&lt;b&gt;&quot;x&quot; &amp; &#039;y&#039;&lt;/b&gt;"
                        + "</p><p data-wp-text=\"state.amp\">&amp; &copy; &#169; &#"
                        + "x41; &amp;bogus;</p><p data-wp-text=\"state.lt\">&lt;scr"
                        + "ipt&gt;</p><p data-wp-text=\"state.nl\">a\nb</p><p data-"
                        + "wp-text=\"state.num\">12</p><p data-wp-text=\"state.ent" + "\">a&amp;b</p></div>");
        assertThat(processing("{\"i0\":0,\"i42\":42,\"f\":1.5,\"e25\":1e+25,\"nz\":-0.0"
                                + ",\"t\":true,\"fa\":false,\"nul\":null,\"arr\":[1],\"obj"
                                + "\":{\"p\":\"P\"},\"hex\":\"0x1A\",\"ws\":\" 12 \"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                                + "i0\">i0</p><p data-wp-text=\"state.i42\">i42</p><p data-"
                                + "wp-text=\"state.f\">f</p><p data-wp-text=\"state.e25\">e"
                                + "25</p><p data-wp-text=\"state.nz\">nz</p><p data-wp-text"
                                + "=\"state.t\">t</p><p data-wp-text=\"state.fa\">fa</p><p "
                                + "data-wp-text=\"state.nul\">nul</p><p data-wp-text=\"stat"
                                + "e.arr\">arr</p><p data-wp-text=\"state.obj\">obj</p><p d"
                                + "ata-wp-text=\"state.missing\">missing</p><p data-wp-text"
                                + "=\"state.hex\">hex</p><p data-wp-text=\"state.ws\">ws</p" + "></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "i0\">0</p><p data-wp-text=\"state.i42\">42</p><p data-wp"
                        + "-text=\"state.f\">1.5</p><p data-wp-text=\"state.e25\">1"
                        + ".0E+25</p><p data-wp-text=\"state.nz\">-0</p><p data-wp-"
                        + "text=\"state.t\"></p><p data-wp-text=\"state.fa\"></p><p"
                        + " data-wp-text=\"state.nul\"></p><p data-wp-text=\"state."
                        + "arr\"></p><p data-wp-text=\"state.obj\"></p><p data-wp-t"
                        + "ext=\"state.missing\"></p><p data-wp-text=\"state.hex\">"
                        + "0x1A</p><p data-wp-text=\"state.ws\"> 12 </p></div>");
        assertThat(processing("{\"a\":0.1,\"b\":1000000000000000.0,\"c\":10000000000000"
                                + "0.0,\"d\":123456789012345678,\"e\":0.30000000000000004,"
                                + "\"f\":-1.5e-10,\"g\":{\"qw:derived\":\"const:1e400\"}}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                                + "a\">1</p><p data-wp-text=\"state.b\">2</p><p data-wp-tex"
                                + "t=\"state.c\">3</p><p data-wp-text=\"state.d\">4</p><p d"
                                + "ata-wp-text=\"state.e\">5</p><p data-wp-text=\"state.f\""
                                + ">6</p><p data-wp-text=\"state.g\">7</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "a\">0.1</p><p data-wp-text=\"state.b\">1.0E+15</p><p dat"
                        + "a-wp-text=\"state.c\">1.0E+14</p><p data-wp-text=\"state"
                        + ".d\">123456789012345678</p><p data-wp-text=\"state.e\">0"
                        + ".3</p><p data-wp-text=\"state.f\">-1.5E-10</p><p data-wp"
                        + "-text=\"state.g\">INF</p></div>");
    }

    @Test
    void ia34InvalidTextPrintsNothing() {
        // WordPress's esc_html empties a string that is not valid UTF-8 ("ok\xff"); a Java string cannot hold one, and
        // an unpaired surrogate, which no UTF-8 text can hold, counts as such a string
        Interactivity api = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        api.state("qw", (com.fasterxml.jackson.databind.node.ObjectNode)
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance
                        .objectNode()
                        .put("bad", "ok\uD800")
                        .put("ok", "ok\uD83D\uDE00"));
        assertThat(api.processDirectives(wrap("<p data-wp-text=\"state.bad\">5</p><p data-wp-text=\"state.ok\">6</p>")))
                .isEqualTo(wrap("<p data-wp-text=\"state.bad\"></p><p data-wp-text=\"state.ok\">ok\uD83D\uDE00</p>"));
    }

    @Test
    void ia34TextReplacesNestedMarkup() {
        assertThat(processing("{\"s\":\"NEW\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                                + "s\"><b>old</b><i>x</i></p><img data-wp-text=\"state.s\">"
                                + "<textarea data-wp-text=\"state.s\">ta</textarea><title d"
                                + "ata-wp-text=\"state.s\">ti</title><div data-wp-text=\"st"
                                + "ate.s\"><div>in</div>tail</div><span data-wp-text=\"stat" + "e.s\"></span></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                        + "s\">NEW</p><img data-wp-text=\"state.s\"><textarea data-"
                        + "wp-text=\"state.s\">ta</textarea><title data-wp-text=\"s"
                        + "tate.s\">ti</title><div data-wp-text=\"state.s\">NEW</di"
                        + "v><span data-wp-text=\"state.s\">NEW</span></div>");
        // nothing inside a data-wp-text element is processed
        Interactivity api = processing("{\"a\":\"A\",\"b\":\"BBBBBBBB\",\"t\":true}");
        for (int i = 0; i < 4; i++) {
            assertThat(api.processDirectives(nestedIn()[i])).isEqualTo(nestedOut()[i]);
        }
        assertThat(api.notices()).isEmpty();
    }

    private static String[] nestedIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\"><b data-wp-bind--title=\"state.a\">old</b></p><i dat" + "a-wp-text=\"state.a\">z</i></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\"><b data-wp-text=\"state.b\">old</b>tail</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\"><b data-wp-class--k=\"state.t\">old</b></p><p data-w"
                    + "p-bind--title=\"state.a\">q</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\"><b data-wp-bind--title=\"state.a\">old</b></p></div>"
        };
    }

    private static String[] nestedOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\">A</p><i data-wp-text=\"state.a\">A</i></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "a\">A</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                    + "a\">A</p><p title=\"A\" data-wp-bind--title=\"state.a\">" + "q</p></div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "a\">A</p></div>"
        };
    }

    @Test
    void ia34TextWithOtherDirectives() {
        // only the plain entry writes the text: data-wp-text--x and data-wp-text---u are ignored
        assertThat(processing("{\"a\":\"A\",\"b\":\"B\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text--x=\"sta"
                                + "te.a\" data-wp-text---u=\"state.a\" data-wp-text=\"state" + ".b\">x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p data-wp-text--x=\"sta"
                        + "te.a\" data-wp-text---u=\"state.a\" data-wp-text=\"state" + ".b\">B</p></div>");
        assertThat(processing("{\"s\":\"S\",\"t\":true,\"c\":\"red\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><p data-wp-text=\"state."
                                + "s\" data-wp-class--on=\"state.t\" data-wp-style--color="
                                + "\"state.c\" data-wp-bind--title=\"state.s\" data-wp-cont"
                                + "ext='{\"k\":1}'>x</p></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><p class=\"on\" style=\""
                        + "color:red;\" title=\"S\" data-wp-text=\"state.s\" data-w"
                        + "p-class--on=\"state.t\" data-wp-style--color=\"state.c\""
                        + " data-wp-bind--title=\"state.s\" data-wp-context='{\"k\"" + ":1}'>S</p></div>");
    }

    @Test
    void ia15RawTextTags() {
        assertThat(processing("{\"x\":\"X\",\"t\":\"module\"}")
                        .processDirectives("<div data-wp-interactive=\"qw\"><script data-wp-bind--ty"
                                + "pe=\"state.t\">var a=\"<p data-wp-text='state.x'>\";</sc"
                                + "ript><style data-wp-class--c=\"state.t\">p{}</style><ifr"
                                + "ame data-wp-bind--title=\"state.x\"></iframe><!-- <p dat"
                                + "a-wp-text=\"state.x\">c</p> --><noscript data-wp-text=\""
                                + "state.x\">n</noscript><p data-wp-text=\"state.x\">p</p><" + "/div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><script type=\"module\" "
                        + "data-wp-bind--type=\"state.t\">var a=\"<p data-wp-text='"
                        + "state.x'>\";</script><style class=\"c\" data-wp-class--c"
                        + "=\"state.t\">p{}</style><iframe title=\"X\" data-wp-bind"
                        + "--title=\"state.x\"></iframe><!-- <p data-wp-text=\"stat"
                        + "e.x\">c</p> --><noscript data-wp-text=\"state.x\">X</nos"
                        + "cript><p data-wp-text=\"state.x\">X</p></div>");
    }

    @Test
    void ia50SeekLimitReturnsTheRootRaw() {
        String text = "<p data-wp-text=\"state.x\">.</p>";
        Interactivity api = processing("{\"x\":\"X\"}");
        assertThat(api.processDirectives(wrap(text.repeat(1000))))
                .isEqualTo(wrap("<p data-wp-text=\"state.x\">X</p>".repeat(1000)));
        assertThat(api.notices()).isEmpty();
        // the 1,001st seek is refused: the walk stays on that closer and the whole root comes back as it was
        assertThat(api.processDirectives(wrap(text.repeat(1001)))).isEqualTo(wrap(text.repeat(1001)));
        assertThat(api.notices()).containsExactly(new Notice("WP_HTML_Tag_Processor::seek", SEEK_MESSAGE));
        assertThat(api.processDirectives(wrap(text.repeat(1100)))).isEqualTo(wrap(text.repeat(1100)));
        assertThat(api.notices())
                .hasSize(101)
                .allMatch(n -> n.equals(new Notice("WP_HTML_Tag_Processor::seek", SEEK_MESSAGE)));
    }
}
