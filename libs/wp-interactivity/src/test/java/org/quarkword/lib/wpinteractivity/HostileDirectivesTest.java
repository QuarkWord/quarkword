package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.lib.wpinteractivity.Functions.messages;
import static org.quarkword.lib.wpinteractivity.Functions.processing;
import static org.quarkword.lib.wpinteractivity.Functions.wrap;
import static org.quarkword.lib.wpinteractivity.HostileInputTest.bounded;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/** Hostile values and markup: nothing escapes its place, any markup is answered within the bounds, never a throw. */
class HostileDirectivesTest {

    /** Loads the classes processing uses, so that no bound below pays for their static tables. */
    @BeforeAll
    static void warmUp() {
        processing("{\"x\":\"X\",\"u\":\"javascript:x\"}")
                .processDirectives(wrap("<a href=\"/\" data-wp-bind--href=\"state.u\" data-wp-class--c=\"state.x\""
                        + " data-wp-style--color=\"state.x\" data-wp-contex"
                        + "t='{\"a\":1}' data-wp-text=\"state.x\">x</a><svg" + "></svg>"));
    }

    @Test
    void valuesStayInsideTheirAttribute() {
        // a refused URL keeps the old href, on* binds are refused, everything else is escaped where it is written
        Interactivity api = processing("{\"a\":\"</script><!--\",\"b\":\"\\\"q\\\"\",\"c\":\"'a'"
                + "\",\"d\":\"&amp; & &bogus;\",\"e\":\"\u2028 line\",\"f\""
                + ":\"javascript:alert(1)\",\"g\":\"x\\\" onmouseover=\\\"a"
                + "lert(1)\",\"h\":\"<img src=x onerror=alert(1)>\"}");
        String values = "<div data-wp-interactive=\"qw\"><a href=\"/old\" title="
                + "\"t\" data-wp-bind--href=\"state.a\" data-wp-bind--title"
                + "=\"state.a\" data-wp-bind--data-v=\"state.a\" data-wp-bi"
                + "nd--onmouseover=\"state.a\" data-wp-text=\"state.a\">x</"
                + "a><a href=\"/old\" title=\"t\" data-wp-bind--href=\"stat"
                + "e.b\" data-wp-bind--title=\"state.b\" data-wp-bind--data"
                + "-v=\"state.b\" data-wp-bind--onmouseover=\"state.b\" dat"
                + "a-wp-text=\"state.b\">x</a><a href=\"/old\" title=\"t\" "
                + "data-wp-bind--href=\"state.c\" data-wp-bind--title=\"sta"
                + "te.c\" data-wp-bind--data-v=\"state.c\" data-wp-bind--on"
                + "mouseover=\"state.c\" data-wp-text=\"state.c\">x</a><a h"
                + "ref=\"/old\" title=\"t\" data-wp-bind--href=\"state.d\" "
                + "data-wp-bind--title=\"state.d\" data-wp-bind--data-v=\"s"
                + "tate.d\" data-wp-bind--onmouseover=\"state.d\" data-wp-t"
                + "ext=\"state.d\">x</a><a href=\"/old\" title=\"t\" data-w"
                + "p-bind--href=\"state.e\" data-wp-bind--title=\"state.e\""
                + " data-wp-bind--data-v=\"state.e\" data-wp-bind--onmouseo"
                + "ver=\"state.e\" data-wp-text=\"state.e\">x</a><a href=\""
                + "/old\" title=\"t\" data-wp-bind--href=\"state.f\" data-w"
                + "p-bind--title=\"state.f\" data-wp-bind--data-v=\"state.f"
                + "\" data-wp-bind--onmouseover=\"state.f\" data-wp-text=\""
                + "state.f\">x</a><a href=\"/old\" title=\"t\" data-wp-bind"
                + "--href=\"state.g\" data-wp-bind--title=\"state.g\" data-"
                + "wp-bind--data-v=\"state.g\" data-wp-bind--onmouseover=\""
                + "state.g\" data-wp-text=\"state.g\">x</a><a href=\"/old\""
                + " title=\"t\" data-wp-bind--href=\"state.h\" data-wp-bind"
                + "--title=\"state.h\" data-wp-bind--data-v=\"state.h\" dat"
                + "a-wp-bind--onmouseover=\"state.h\" data-wp-text=\"state." + "h\">x</a></div>";
        String out =
                bounded("hostile values", values.length(), 4L * values.length(), () -> api.processDirectives(values));
        assertThat(out).hasSize(2162);
        assertThat(sha256(out)).isEqualTo("8035077bf1f9eb9f0298920613caab82abaa72358c5ef9180af539cc00c2fd02");
        assertThat(out).contains("<a data-v=\"javascript:alert(1)\" href=\"/old\" title=\"javascript:alert(1)\"");
        assertThat(messages(api))
                .hasSize(8)
                .allMatch(m -> m.equals("Binding event handler attributes is not supported."
                        + " Please use \"data-wp-on--mouseover\" instead."));
        assertThat(api.processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"s\":\"x\\\" onmouseover=\\\"alert(1)\",\"t\":\"</p><sc"
                        + "ript>alert(1)</script>\"}'><p data-wp-bind--title=\"cont"
                        + "ext.s\" data-wp-text=\"context.t\">y</p><p data-wp-bind-"
                        + "-style=\"context.s\">z</p></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"s\":\"x\\\" onmouseover=\\\"alert(1)\",\"t\":\"</p><sc"
                        + "ript>alert(1)</script>\"}'><p title=\"x&quot; onmouseove"
                        + "r=&quot;alert(1)\" data-wp-bind--title=\"context.s\" dat"
                        + "a-wp-text=\"context.t\">&lt;/p&gt;&lt;script&gt;alert(1)"
                        + "&lt;/script&gt;</p><p style=\"x&quot; onmouseover=&quot;"
                        + "alert(1)\" data-wp-bind--style=\"context.s\">z</p></div>" + "</div>");
        // a 1 MiB value: each element keeps its own attributes, the text and the title read back as written
        String big = "\"><script>alert(1)</script>&amp;".repeat(1 << 15);
        ObjectNode state = JsonNodeFactory.instance.objectNode().put("v", big);
        Interactivity large = new Interactivity(InteractivityOptions.defaults(() -> "/"));
        large.state("qw", state);
        String in = wrap("<a href=\"/old\" data-wp-bind--href=\"state.v\" data-wp-bind--title=\"state.v\""
                + " data-wp-text=\"state.v\">x</a><i data-wp-bind--title=\"state.v\">y</i>");
        String processed = bounded(
                "a 1 MiB value", in.length() + big.length(), 7L * big.length(), () -> large.processDirectives(in));
        assertThat(processed.length()).isLessThan(7 * big.length());
        HtmlTagProcessor p = new HtmlTagProcessor(processed);
        assertThat(p.nextTag("a")).isTrue();
        assertThat(p.getAttributeNamesWithPrefix(""))
                .containsExactly("title", "href", "data-wp-bind--href", "data-wp-bind--title", "data-wp-text");
        assertThat(p.getAttribute("title")).isEqualTo(big);
        assertThat(p.getAttribute("href")).doesNotContain("<", "\"");
        assertThat(p.nextTag("i")).isTrue();
        assertThat(p.getAttributeNamesWithPrefix("")).containsExactly("title", "data-wp-bind--title");
        assertThat(p.nextTag()).isFalse();
        assertThat(processed.substring(processed.indexOf("data-wp-text=\"state.v\">") + 23, processed.indexOf("</a>")))
                .isEqualTo("&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;&amp;".repeat(1 << 15));
    }

    @Test
    void anyMarkupIsAnsweredWithinBound() {
        Interactivity api = processing("{\"x\":\"X\"}");
        for (int i = 0; i < 7; i++) {
            String in = truncatedIn()[i];
            assertThat(bounded("truncated", in.length(), in.length(), () -> api.processDirectives(in)))
                    .isEqualTo(truncatedOut()[i]);
        }
        // no directive text: the markup itself, whatever it holds
        String lessThan = "<".repeat(1 << 20);
        assertThat(bounded("1 MiB of <", lessThan.length(), 0, () -> api.processDirectives(lessThan)))
                .isSameAs(lessThan);
        String page = "<div class=\"data-wp\"><p>text &amp; <b>bold</b></p></div>\n".repeat(90_000);
        assertThat(bounded("5 MB page", page.length(), 0, () -> api.processDirectives(page)))
                .isSameAs(page);
        // 1 MB of < after a directive
        String tail = Functions.wrap("<p data-wp-text=\"state.x\">x</p>" + "<".repeat(1_000_000));
        String out =
                bounded("directive then 1 MB of <", tail.length(), tail.length(), () -> api.processDirectives(tail));
        assertThat(out).hasSize(1_000_067);
        assertThat(sha256(out)).isEqualTo("356fde1e3444afd98996533794adc2208aac300e6e6da70407fca14f5c424125");
        // 10,000 bind suffixes on one element
        Interactivity many = processing("{\"s\":\"S\"}");
        String suffixes = Functions.manySuffixes(10_000);
        String bound = bounded(
                "10,000 suffixes", suffixes.length(), 2L * suffixes.length(), () -> many.processDirectives(suffixes));
        assertThat(bound).hasSize(397_824);
        assertThat(sha256(bound)).isEqualTo("87cf245a9e96b20fd8fac633c0d0948ad7f60a6104681cfeb12b0ca68a1f3448");
        assertThat(api.notices()).isEmpty();
    }

    private static String[] truncatedIn() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><p title=\"x</div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\" </div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><!--",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p></div></",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p></d",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p></div><svg/>",
            "<div data-wp-interactive=\"qw\"><li data-wp-text=\"state" + ".x\">a<li>b</div>"
        };
    }

    private static String[] truncatedOut() {
        return new String[] {
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><p title=\"x</div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\" </div>",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p><!--",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">X</p></div></",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">a</p></d",
            "<div data-wp-interactive=\"qw\"><p data-wp-text=\"state." + "x\">X</p></div><svg/>",
            "<div data-wp-interactive=\"qw\"><li data-wp-text=\"state" + ".x\">a<li>b</div>"
        };
    }

    @Test
    void deepMarkupIsIterative() {
        Interactivity api = processing("{\"x\":\"X\"}");
        for (Object[] deep : List.of(
                new Object[] {
                    Functions.deepDivs(10_000),
                    110_067,
                    "a5d072f37046a914ab0ee71b30d0863a5034a0c46e6f02095170111968b56f8d"
                },
                new Object[] {
                    Functions.deepDivs(100_000),
                    1_100_067,
                    "87c9d1ebd8e5a458b6a89c9ef822a65c2b79b44a3d935a835d8c7d4c4705452b"
                },
                new Object[] {
                    Functions.deepContexts(5000),
                    185_108,
                    "2ed4d577478e5b7f64f1642ad92bb0d0a44d4616f3287243aa9a472bb129c020"
                },
                new Object[] {
                    Functions.deepContexts(512),
                    19_052,
                    "248c22a578bbef8397ea778a657119e75dcc66b20b191e91cfeca09b6fdccb1d"
                })) {
            String in = (String) deep[0];
            String out = bounded("deep markup", in.length(), in.length(), () -> api.processDirectives(in));
            assertThat(out).hasSize((Integer) deep[1]);
            assertThat(sha256(out)).isEqualTo(deep[2]);
        }
        assertThat(api.notices()).isEmpty();
    }

    @Test
    void a02StyleBindWritesAnyCss() {
        // author context bound to style is written as it is, without CSS filtering, as WordPress writes it
        assertThat(processing(null)
                        .processDirectives("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                                + "\"s\":\"position:fixed;inset:0;z-index:99999\"}'><p data"
                                + "-wp-bind--style=\"context.s\">x</p></div></div>"))
                .isEqualTo("<div data-wp-interactive=\"qw\"><div data-wp-context='{"
                        + "\"s\":\"position:fixed;inset:0;z-index:99999\"}'><p styl"
                        + "e=\"position:fixed;inset:0;z-index:99999\" data-wp-bind-"
                        + "-style=\"context.s\">x</p></div></div>");
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
