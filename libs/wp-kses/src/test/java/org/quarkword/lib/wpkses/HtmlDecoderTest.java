package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlDecoderTest {

    /** The attribute values of the reader's G127-G140, as the tag processor's harness passes them. */
    static final List<String> G127_TO_G140 = List.of(
            "&lt;&gt;&amp;&quot;&apos;&nbsp;",
            "?a=1&copy=2&ampx&amp9",
            "&amp &copy. &lt",
            "&hellip x",
            "&notin; &notit; &not",
            "&#65;&#x42;&#X43;&#0068&#x45",
            "&#0;|&#x110000;|&#xD800;|&#x0000;|&#99999999;",
            "&#128;&#x92;&#x81;",
            "&#;&#x;&#xg;",
            "&#x0000000041;",
            "&#1;&#x7f;&#13;",
            "&AMP; &Amp; &LT &lT;",
            "a\r\nb\rc\u0000d",
            "&#13;&#10;");

    @Test
    void attributeMatchesExisting() {
        for (String value : G127_TO_G140) {
            assertThat(HtmlDecoder.decodeAttribute(value))
                    .as(value)
                    .isEqualTo(CharacterReferences.decodeAttribute(value));
        }
        // G127, G128, G131 and G134 as WordPress decodes them
        assertThat(HtmlDecoder.decodeAttribute(G127_TO_G140.get(0))).isEqualTo("<>&\"'\u00a0");
        assertThat(HtmlDecoder.decodeAttribute(G127_TO_G140.get(1))).isEqualTo("?a=1&copy=2&ampx&amp9");
        assertThat(HtmlDecoder.decodeAttribute(G127_TO_G140.get(4))).isEqualTo("∉ &notit; ¬");
        assertThat(HtmlDecoder.decodeAttribute(G127_TO_G140.get(7))).isEqualTo("€’\u0081");
    }

    @Test
    void textDecodesLegacyBeforeAlnum() {
        assertThat(HtmlDecoder.decodeText("&ampx")).isEqualTo("&x");
        assertThat(HtmlDecoder.decodeAttribute("&ampx")).isEqualTo("&ampx");
        // G128 and G131 in text: WordPress's decode_text_node (m3e-decode-text-g128, -g131)
        assertThat(HtmlDecoder.decodeText("?a=1&copy=2&ampx&amp9")).isEqualTo("?a=1©=2&x&9");
        assertThat(HtmlDecoder.decodeText("&notin; &notit; &not")).isEqualTo("∉ ¬it; ¬");
        // G44: text-node decoding, a legacy name at the end
        assertThat(HtmlDecoder.decodeText("a&amp;b&lt")).isEqualTo("a&b<");
    }

    @Test
    void nullIsRefused() {
        assertThatNullPointerException()
                .isThrownBy(() -> HtmlDecoder.decodeText(null))
                .withMessage("text");
        assertThatNullPointerException()
                .isThrownBy(() -> HtmlDecoder.decodeAttribute(null))
                .withMessage("text");
    }
}
