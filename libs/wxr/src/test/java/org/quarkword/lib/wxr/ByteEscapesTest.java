package org.quarkword.lib.wxr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Invalid bytes kept as escapes ({@link WxrReadOptions#byteEscapes()}): each byte arrives as {@code U+DC00 + b} in
 * the value that held it, in text, CDATA and attributes; genuine chars that look like the decoder's escapes come
 * through as they were; the repairs are recorded as without escapes; and without the option nothing changes.
 */
class ByteEscapesTest {

    private static final WxrReadOptions ESCAPES = WxrReadOptions.LENIENT.withByteEscapes(true);

    /** {@code parts} joined: strings as UTF-8, int arrays as raw bytes. */
    private static byte[] bytes(Object... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Object part : parts) {
            if (part instanceof String text) {
                out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
            } else {
                for (int b : (int[]) part) {
                    out.write(b);
                }
            }
        }
        return out.toByteArray();
    }

    private static byte[] item(Object... inside) {
        String doc = TestWxr.doc("@@");
        int at = doc.indexOf("@@");
        Object[] parts = new Object[inside.length + 2];
        parts[0] = doc.substring(0, at) + "<item>";
        System.arraycopy(inside, 0, parts, 1, inside.length);
        parts[parts.length - 1] = "</item>" + doc.substring(at + 2);
        return bytes(parts);
    }

    @Test
    void eachInvalidByteArrivesAsItsEscapeInTheValueThatHeldIt() {
        byte[] xml = item(
                "<title>Bad ",
                new int[] {0xFF},
                "</title><content:encoded><![CDATA[x ",
                new int[] {0xC3},
                "( y]]></content:encoded><wp:post_name>s",
                new int[] {0xFF},
                "</wp:post_name><category domain=\"post_tag\" nicename=\"t",
                new int[] {0xFE},
                "\">T</category><excerpt:encoded>fine</excerpt:encoded>");
        TestWxr.Result r = TestWxr.read(xml, ESCAPES);
        WxrItem item = r.items().get(0);
        assertThat(item.title()).isEqualTo("Bad \uDCFF");
        assertThat(item.content()).isEqualTo("x \uDCC3( y");
        assertThat(item.postName()).isEqualTo("s\uDCFF");
        assertThat(item.terms().get(0).nicename()).isEqualTo("t\uDCFE");
        assertThat(item.excerpt()).isEqualTo("fine");
        assertThat(WxrBytes.invalid(item.title())).isTrue();
        assertThat(WxrBytes.invalid(item.excerpt())).isFalse();
        assertThat(WxrBytes.latin1(item.postName())).isEqualTo("sÿ");
        assertThat(WxrBytes.replaced(item.title())).isEqualTo("Bad �");
        // the repairs as without escapes: one per bad sequence, with its place
        assertThat(r.kinds()).containsOnly(WxrProblem.Kind.INVALID_ENCODING).hasSize(4);
        // without the option, U+FFFD as before
        WxrItem plain = TestWxr.read(xml, WxrReadOptions.LENIENT).items().get(0);
        assertThat(plain.title()).isEqualTo("Bad �");
        assertThat(WxrBytes.invalid(plain.title())).isFalse();
    }

    @Test
    void overlongFormsAndEncodedSurrogatesAreInvalidBytes() {
        // C0 AF is an overlong '/', ED A0 80 an encoded surrogate: neither is UTF-8
        TestWxr.Result r = TestWxr.read(
                item("<title>a", new int[] {0xC0, 0xAF}, "b", new int[] {0xED, 0xA0, 0x80}, "c</title>"), ESCAPES);
        String title = r.items().get(0).title();
        assertThat(WxrBytes.invalid(title)).isTrue();
        assertThat(title).startsWith("a\uDCC0\uDCAF" + "b").endsWith("c");
        assertThat(WxrBytes.latin1(title)).isEqualTo("aÀ¯bí \u0080c");
    }

    @Test
    void genuineCharsThatLookLikeEscapesComeThroughAsTheyWere() {
        String genuine = " 😀";
        TestWxr.Result r = TestWxr.read(item("<title>" + genuine + "</title>"), ESCAPES);
        String title = r.items().get(0).title();
        assertThat(title).isEqualTo(genuine);
        assertThat(WxrBytes.invalid(title)).isFalse();
        assertThat(r.problems()).isEmpty();
    }

    @Test
    void bytesAcrossManyBuffersKeepTheirPlace() {
        // values longer than the decoder's buffers, with bad bytes all along
        StringBuilder expected = new StringBuilder();
        List<Object> parts = new java.util.ArrayList<>();
        parts.add("<content:encoded><![CDATA[");
        for (int i = 0; i < 3_000; i++) {
            parts.add("abc");
            parts.add(new int[] {0x80 + i % 128});
            expected.append("abc").append((char) (0xDC80 + i % 128));
        }
        parts.add("]]></content:encoded>");
        TestWxr.Result r = TestWxr.read(item(parts.toArray()), ESCAPES);
        assertThat(r.items().get(0).content()).isEqualTo(expected.toString());
        // a thousand repairs are kept, then the marker for the rest
        assertThat(r.problems()).hasSize(1_001);
    }
}
