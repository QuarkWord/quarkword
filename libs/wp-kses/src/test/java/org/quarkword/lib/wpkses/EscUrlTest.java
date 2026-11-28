package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;

/** esc_url in display context; every expected value is WordPress's (the reader's G285-G314 and the m3e cases). */
class EscUrlTest {

    private static final Kses KSES = Kses.wordPress();

    @Test
    void refusalsAreEmpty() {
        assertThat(KSES.escUrl("javascript:alert(1)")).isEmpty(); // G290
        assertThat(KSES.escUrl("data:text/html,x")).isEmpty(); // G295
        assertThat(KSES.escUrl("  ")).isEmpty(); // G297
        assertThat(KSES.escUrl("foo:bar")).isEmpty(); // G314
        assertThat(KSES.escUrl("")).isEmpty(); // G296
        assertThat(KSES.escUrl("tel:123")).isEqualTo("tel:123"); // G314
    }

    @Test
    void entitiesAndQuotes() {
        assertThat(KSES.escUrl("http://e.com/?a=1&b='2'")).isEqualTo("http://e.com/?a=1&#038;b=&#039;2&#039;"); // G286
        assertThat(KSES.escUrl("http://e.com/?a=1&amp;b=2")).isEqualTo("http://e.com/?a=1&#038;b=2"); // G287
        assertThat(KSES.escUrl("http://e.com/?a=&#39;&quot;&bogus;&x"))
                .isEqualTo("http://e.com/?a=&#039;&quot;&#038;bogus;&#038;x"); // G309
    }

    @Test
    void schemeless() {
        assertThat(KSES.escUrl("example.com/x")).isEqualTo("http://example.com/x"); // G292
        assertThat(KSES.escUrl("0")).isEqualTo("http://0"); // G298
        assertThat(KSES.escUrl("../x?y=1#z")).isEqualTo("http://../x?y=1#z"); // G301
        assertThat(KSES.escUrl("index.php?p=1")).isEqualTo("index.php?p=1"); // G311
        assertThat(KSES.escUrl("/a/b?c=d")).isEqualTo("/a/b?c=d"); // G291
        assertThat(KSES.escUrl("#top")).isEqualTo("#top"); // G293
        assertThat(KSES.escUrl("//cdn.example/x.js")).isEqualTo("//cdn.example/x.js"); // G302
        assertThat(KSES.escUrl("HTTP://E.COM/")).isEqualTo("http://E.COM/"); // G312
    }

    @Test
    void charactersDroppedAndKept() {
        assertThat(KSES.escUrl("http://e.com/<x>\"y")).isEqualTo("http://e.com/xy"); // G288
        assertThat(KSES.escUrl("http://e.com/a b")).isEqualTo("http://e.com/a%20b"); // G289
        assertThat(KSES.escUrl("http://e.com/a\u0001b\u007fc")).isEqualTo("http://e.com/abc"); // G299
        assertThat(KSES.escUrl("http://e.com/é")).isEqualTo("http://e.com/é"); // G300
        assertThat(KSES.escUrl("  http://e.com/a  ")).isEqualTo("http://e.com/a%20%20"); // G308
        assertThat(KSES.escUrl("http://e.com/a\\b|c")).isEqualTo("http://e.com/ab|c"); // G313
        assertThat(KSES.escUrl("mailto:a@b.c")).isEqualTo("mailto:a@b.c"); // G294
    }

    @Test
    void brackets() {
        assertThat(KSES.escUrl("http://e.com/a[1]?b[]=2")).isEqualTo("http://e.com/a%5B1%5D?b%5B%5D=2"); // G307
    }

    @Test
    void crlf() {
        assertThat(KSES.escUrl("http://e.com/a%0D%0Ab")).isEqualTo("http://e.com/ab"); // G310
        // m3e-escurl-mailto-crlf: a mailto: URL keeps its encoded line breaks
        assertThat(KSES.escUrl("mailto:a@b.c?body=x%0Ay%0d")).isEqualTo("mailto:a@b.c?body=x%0Ay%0d");
    }

    // G285: the attributes whose values set_attribute passes through esc_url (wp_kses_uri_attributes)
    @Test
    void uriAttributesAreWordPresss() {
        assertThat(KSES.uriAttributes())
                .containsExactly(
                        "action",
                        "archive",
                        "background",
                        "cite",
                        "classid",
                        "codebase",
                        "data",
                        "formaction",
                        "href",
                        "icon",
                        "longdesc",
                        "manifest",
                        "poster",
                        "profile",
                        "src",
                        "usemap",
                        "xmlns");
    }

    @Test
    void nullIsRefused() {
        assertThatNullPointerException().isThrownBy(() -> KSES.escUrl(null)).withMessage("url");
    }
}
