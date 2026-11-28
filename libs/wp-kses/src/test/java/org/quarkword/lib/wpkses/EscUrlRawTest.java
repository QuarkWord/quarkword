package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;

/**
 * esc_url_raw (esc_url in the "db" context) and esc_attr; every expected value is WordPress 7.1.3's, from a php run of
 * the kses oracle environment.
 */
class EscUrlRawTest {

    private static final Kses KSES = Kses.wordPress();

    @Test
    void rawKeepsCharacterReferencesAndQuotes() {
        assertThat(KSES.escUrlRaw("http://e.com/?a=1&b='2'")).isEqualTo("http://e.com/?a=1&b='2'");
        assertThat(KSES.escUrlRaw("http://e.com/?a=1&amp;b=2")).isEqualTo("http://e.com/?a=1&amp;b=2");
        assertThat(KSES.escUrlRaw("http://e.com/?a=&#39;&quot;&bogus;&x"))
                .isEqualTo("http://e.com/?a=&#39;&quot;&bogus;&x");
    }

    @Test
    void rawSharesTheOtherSteps() {
        assertThat(KSES.escUrlRaw("javascript:alert(1)")).isEmpty();
        assertThat(KSES.escUrlRaw("")).isEmpty();
        assertThat(KSES.escUrlRaw("  ")).isEmpty();
        assertThat(KSES.escUrlRaw("example.com/x")).isEqualTo("http://example.com/x");
        assertThat(KSES.escUrlRaw("/a b")).isEqualTo("/a%20b");
        assertThat(KSES.escUrlRaw("http://e.com/a[1]?b[]=2")).isEqualTo("http://e.com/a%5B1%5D?b%5B%5D=2");
        assertThat(KSES.escUrlRaw("http://x/a%0d%0Ab")).isEqualTo("http://x/ab");
        assertThat(KSES.escUrlRaw("HTTP://E.COM/")).isEqualTo("http://E.COM/");
        assertThat(KSES.escUrlRaw("http://e.com/é<x>\"y")).isEqualTo("http://e.com/éxy");
        assertThatNullPointerException().isThrownBy(() -> KSES.escUrlRaw(null));
    }

    @Test
    void mailtoAndScriptNamesFoldAsciiOnly() {
        // the mailto: test ignores ASCII case only: encoded line breaks stay in any ASCII spelling of mailto:
        assertThat(KSES.escUrlRaw("MAILTO:a@b%0d%0a.co")).isEqualTo("mailto:a@b%0d%0a.co");
        assertThat(KSES.escUrlRaw("mailto:a@b%0D%0A.co")).isEqualTo("mailto:a@b%0D%0A.co");
        // a capital I with dot (U+0130) is no I: not mailto, and an unknown protocol
        assertThat(KSES.escUrlRaw("MAİLTO:x%0a")).isEmpty();
        // the same for the .php test of a relative script name
        assertThat(KSES.escUrlRaw("x.PHP?a")).isEqualTo("x.PHP?a");
        assertThat(KSES.escUrlRaw("x.phİ")).isEqualTo("http://x.phİ");
    }

    @Test
    void escAttrEncodesQuotesAndKeepsReferences() {
        assertThat(Kses.escAttr("it's \"q\"")).isEqualTo("it&#039;s &quot;q&quot;");
        assertThat(Kses.escAttr("&apos; &amp; &foo; a<b>")).isEqualTo("&amp;apos; &amp; &amp;foo; a&lt;b&gt;");
        assertThat(Kses.escAttr("é&#0;")).isEqualTo("é&amp;#0;");
        assertThat(Kses.escAttr("plain")).isEqualTo("plain");
        assertThatNullPointerException().isThrownBy(() -> Kses.escAttr(null));
    }
}
