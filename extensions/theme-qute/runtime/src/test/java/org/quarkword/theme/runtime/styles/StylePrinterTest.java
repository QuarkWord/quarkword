package org.quarkword.theme.runtime.styles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.theme.runtime.Bounded.bounded;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.blocksrender.StyleSource.RegisteredStyle;
import org.quarkword.blocksrender.StyleSource.StyleFile;

/**
 * WordPress 7.1.3's printing of registered styles ({@code wp_print_styles}) and its inlining of small stylesheets
 * ({@code wp_maybe_inline_styles}). Each registration is the one WordPress held ({@code wp_styles()->registered}) and
 * each expected value is what it printed for it, with the stylesheets' texts the same files' texts; WordPress's own
 * stylesheets had their inline path taken away, as QuarkWord never inlines them.
 */
class StylePrinterTest {

    static final String SITE = "http://example.org";
    static final String THEMES = SITE + "/wp-content/themes/";
    static final String PROBE = THEMES + "qwcanvas/probe/";

    static final String STYLE_CSS = "/*\nTheme Name: QW Canvas\nVersion: 1.0\n*/\nbody { margin: 0; }\n";
    static final String URLS_CSS = ".a{background:url(img/a.png)}\n.b{background:url(\"../b.png\")}\n"
            + ".c{background:url(/c)}\n.d{background:url(data:x)}\n.e{background:url(http://e/x)}\n";
    static final String KID_CSS =
            "/*\nTheme Name: QW Canvas Kid\nTemplate: qwcanvas\nVersion: 2.0\n*/\nh1 { margin: 0; }\n";
    static final String TIE1 = ".t{color:red}\n";
    static final String TIE2 = ".u{color:red}\n";
    static final String BIG = ".big{color:red;margin:0;padding:0}\n";

    static final String STYLE_LINK = "<link rel='stylesheet' id='qwcanvas-style-css' href='" + THEMES
            + "qwcanvas/style.css?ver=1.0' media='all' />\n";
    static final String URLS_LINK = "<link rel='stylesheet' id='qwcanvas-urls-css' href='" + THEMES
            + "qwcanvas/css/urls.css?ver=1.0' media='all' />\n";
    static final String STYLE_INLINE = "<style id=\"qwcanvas-style-inline-css\">\n/*\nTheme Name: QW Canvas\n"
            + "Version: 1.0\n*/\nbody { margin: 0; }\n\n/*# sourceURL=" + THEMES + "qwcanvas/style.css */\n</style>\n";
    static final String URLS_BODY = ".a{background:url(/wp-content/themes/qwcanvas/css/img/a.png)}\n"
            + ".b{background:url(\"/wp-content/themes/qwcanvas/css/../b.png\")}\n.c{background:url(/c)}\n"
            + ".d{background:url(data:x)}\n.e{background:url(http://e/x)}\n";
    static final String URLS_INLINE = "<style id=\"qwcanvas-urls-inline-css\">\n" + URLS_BODY + "\n/*# sourceURL="
            + THEMES + "qwcanvas/css/urls.css */\n</style>\n";

    @Test
    void inliningBudget() {
        // the block theme's two path styles at limits 0, its first style's size minus 1, its size, and 100,000
        Map<String, RegisteredStyle> canvas = canvas("1.0");
        List<String> queue = List.of("qwcanvas-style", "qwcanvas-urls");
        assertThat(page(canvas, Map.of(), queue, 0)).isEqualTo(STYLE_LINK + URLS_LINK);
        assertThat(page(canvas, Map.of(), queue, 60)).isEqualTo(STYLE_LINK + URLS_LINK);
        assertThat(page(canvas, Map.of(), queue, 61)).isEqualTo(STYLE_INLINE + URLS_LINK);
        assertThat(page(canvas, Map.of(), queue, 202)).isEqualTo(STYLE_INLINE + URLS_LINK);
        assertThat(page(canvas, Map.of(), queue, 203)).isEqualTo(STYLE_INLINE + URLS_INLINE);
        assertThat(page(canvas, Map.of(), queue, 100_000)).isEqualTo(STYLE_INLINE + URLS_INLINE);
        assertThat(page(canvas, Map.of(), queue, 40_000)).isEqualTo(STYLE_INLINE + URLS_INLINE);

        // a child theme: its style first in the queue, after its parent's style it depends on; the child's version
        Map<String, RegisteredStyle> kid = canvas("2.0");
        kid.put(
                "qwcanvaskid-style",
                style(
                        "qwcanvaskid-style",
                        THEMES + "qwcanvaskid/style.css",
                        List.of("qwcanvas-style"),
                        "2.0",
                        KID_CSS));
        List<String> kidQueue = List.of("qwcanvaskid-style", "qwcanvas-style", "qwcanvas-urls");
        String styleLink = STYLE_LINK.replace("ver=1.0", "ver=2.0");
        String urlsLink = URLS_LINK.replace("ver=1.0", "ver=2.0");
        String kidLink = "<link rel='stylesheet' id='qwcanvaskid-style-css' href='" + THEMES
                + "qwcanvaskid/style.css?ver=2.0' media='all' />\n";
        String kidInline = "<style id=\"qwcanvaskid-style-inline-css\">\n/*\nTheme Name: QW Canvas Kid\nTemplate: "
                + "qwcanvas\nVersion: 2.0\n*/\nh1 { margin: 0; }\n\n/*# sourceURL=" + THEMES
                + "qwcanvaskid/style.css */\n</style>\n";
        assertThat(page(kid, Map.of(), kidQueue, 0)).isEqualTo(styleLink + kidLink + urlsLink);
        assertThat(page(kid, Map.of(), kidQueue, 60)).isEqualTo(styleLink + kidLink + urlsLink);
        assertThat(page(kid, Map.of(), kidQueue, 61)).isEqualTo(STYLE_INLINE + kidLink + urlsLink);
        assertThat(page(kid, Map.of(), kidQueue, 202)).isEqualTo(STYLE_INLINE + kidInline + urlsLink);
        assertThat(page(kid, Map.of(), kidQueue, 100_000)).isEqualTo(STYLE_INLINE + kidInline + URLS_INLINE);

        // equal sizes keep the queue's order; the first that would pass the limit stops it; a file that vanished
        // after the build is linked and takes nothing from the budget
        Map<String, RegisteredStyle> ties = new LinkedHashMap<>();
        ties.put("qw-big", style("qw-big", PROBE + "big.css", List.of(), "1", BIG));
        ties.put(
                "qw-gone",
                new RegisteredStyle(
                        "qw-gone",
                        Optional.of(PROBE + "gone.css"),
                        List.of(),
                        Optional.of("1"),
                        "all",
                        Optional.of(new Text(null, 20))));
        ties.put("qw-t2", style("qw-t2", PROBE + "tie2.css", List.of(), "1", TIE2));
        ties.put("qw-t1", style("qw-t1", PROBE + "tie1.css", List.of(), "1", TIE1));
        ties.put(
                "qw-nopath",
                new RegisteredStyle(
                        "qw-nopath",
                        Optional.of(PROBE + "tie1.css"),
                        List.of(),
                        Optional.of("1"),
                        "all",
                        Optional.empty()));
        List<String> tieQueue = List.of("qw-big", "qw-gone", "qw-t2", "qw-t1", "qw-nopath");
        String big = link("qw-big", PROBE + "big.css?ver=1");
        String gone = link("qw-gone", PROBE + "gone.css?ver=1");
        String t1 = link("qw-t1", PROBE + "tie1.css?ver=1");
        String noPath = link("qw-nopath", PROBE + "tie1.css?ver=1");
        String t2Inline = inlined("qw-t2", TIE2, PROBE + "tie2.css");
        String t1Inline = inlined("qw-t1", TIE1, PROBE + "tie1.css");
        String bigInline = inlined("qw-big", BIG, PROBE + "big.css");
        assertThat(page(ties, Map.of(), tieQueue, 14)).isEqualTo(big + gone + t2Inline + t1 + noPath);
        assertThat(page(ties, Map.of(), tieQueue, 27)).isEqualTo(big + gone + t2Inline + t1 + noPath);
        assertThat(page(ties, Map.of(), tieQueue, 28)).isEqualTo(big + gone + t2Inline + t1Inline + noPath);
        assertThat(page(ties, Map.of(), tieQueue, 42)).isEqualTo(big + gone + t2Inline + t1Inline + noPath);
        assertThat(page(ties, Map.of(), tieQueue, 63)).isEqualTo(bigInline + gone + t2Inline + t1Inline + noPath);

        // handles printed already are neither inlined nor printed again
        StylePrinter printer = printer(canvas, Map.of(), 100_000);
        Set<String> printed = new HashSet<>(Set.of("qwcanvas-style"));
        Map<String, String> inlined = printer.inline(queue, SITE, 100_000, printed);
        assertThat(inlined).containsOnlyKeys("qwcanvas-urls");
        assertThat(printer.print(queue, SITE, inlined, printed)).isEqualTo(URLS_INLINE);
        assertThat(printed).containsExactlyInAnyOrder("qwcanvas-style", "qwcanvas-urls");
        assertThat(printer.print(queue, SITE, inlined, printed)).isEmpty();
    }

    @Test
    void printedForms() {
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        Map<String, List<String>> inline = new LinkedHashMap<>();
        // a stylesheet linked with its inline CSS after it
        styles.put(
                "qw-box-style",
                new RegisteredStyle(
                        "qw-box-style",
                        Optional.of(SITE + "/wp-content/qw-box.css"),
                        List.of(),
                        Optional.of("3"),
                        "all",
                        Optional.empty()));
        inline.put("qw-box-style", List.of(".qw-box{color:blue}"));
        assertThat(page(styles, inline, List.of("qw-box-style"), 0))
                .isEqualTo("<link rel='stylesheet' id='qw-box-style-css' href='http://example.org/wp-content/qw-box.css"
                        + "?ver=3' media='all' />\n<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n"
                        + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n");

        // inlined stylesheets: with inline CSS of their own (then named by the handle), empty, blank
        styles.put("qw-plus", style("qw-plus", PROBE + "tie1.css", List.of(), "1", TIE1));
        inline.put("qw-plus", List.of(".plus{}"));
        styles.put("qw-empty", style("qw-empty", PROBE + "empty.css", List.of(), "1", ""));
        styles.put("qw-blank", style("qw-blank", PROBE + "blank.css", List.of(), "1", "\n  \n"));
        styles.put("qw-empty-plus", style("qw-empty-plus", PROBE + "empty.css", List.of(), "1", ""));
        inline.put("qw-empty-plus", List.of(".ep{}"));
        styles.put(
                "qw-linked-plus",
                new RegisteredStyle(
                        "qw-linked-plus",
                        Optional.of(PROBE + "big.css"),
                        List.of(),
                        Optional.of("1"),
                        "all",
                        Optional.empty()));
        inline.put("qw-linked-plus", List.of(".lp{}"));
        assertThat(page(
                        styles,
                        inline,
                        List.of("qw-plus", "qw-empty", "qw-blank", "qw-empty-plus", "qw-linked-plus"),
                        100_000))
                .isEqualTo(
                        "<style id=\"qw-plus-inline-css\">\n.t{color:red}\n\n.plus{}\n/*# sourceURL=qw-plus-inline-css"
                                + " */\n</style>\n"
                                + "<style id=\"qw-empty-inline-css\">\n\n/*# sourceURL=" + PROBE
                                + "empty.css */\n</style>\n"
                                + "<style id=\"qw-blank-inline-css\">\n\n  \n\n/*# sourceURL=" + PROBE
                                + "blank.css */\n"
                                + "</style>\n"
                                + "<style id=\"qw-empty-plus-inline-css\">\n\n.ep{}\n/*# sourceURL=qw-empty-plus-inline-css */\n"
                                + "</style>\n"
                                + link("qw-linked-plus", PROBE + "big.css?ver=1")
                                + "<style id=\"qw-linked-plus-inline-css\">\n.lp{}\n/*# sourceURL=qw-linked-plus-inline-css */\n"
                                + "</style>\n");

        // the ver query argument and the media attribute
        styles.put(
                "qw-v-none",
                new RegisteredStyle(
                        "qw-v-none",
                        Optional.of(PROBE + "tie1.css"),
                        List.of(),
                        Optional.empty(),
                        "all",
                        Optional.empty()));
        styles.put("qw-v-sp", style("qw-v-sp", PROBE + "tie1.css", List.of(), "a b+c/d?e#f%g", TIE1));
        styles.put("qw-v-q", style("qw-v-q", THEMES + "qwcanvas/q.css?a=1&b=2", List.of(), "1", TIE1));
        styles.put(
                "qw-m-empty",
                new RegisteredStyle(
                        "qw-m-empty",
                        Optional.of(PROBE + "tie1.css"),
                        List.of(),
                        Optional.of("1"),
                        "",
                        Optional.empty()));
        assertThat(page(styles, inline, List.of("qw-v-none", "qw-v-sp", "qw-v-q", "qw-m-empty"), 0))
                .isEqualTo(link("qw-v-none", PROBE + "tie1.css")
                        + link("qw-v-sp", PROBE + "tie1.css?ver=a%20b%2Bc%2Fd%3Fe%23f%25g")
                        + link("qw-v-q", THEMES + "qwcanvas/q.css?a=1&#038;b=2&#038;ver=1")
                        + "<link rel='stylesheet' id='qw-m-empty-css' href='" + PROBE
                        + "tie1.css?ver=1' media='' />\n");

        // stylesheets registered from the site's root, a dependency, a handle registered without a file
        styles.put("classic-theme-styles", core("classic-theme-styles", "/wp-includes/css/classic-themes.min.css"));
        styles.put(
                "wp-empty-template-alert",
                core("wp-empty-template-alert", "/wp-includes/css/wp-empty-template-alert.min.css"));
        styles.put(
                "mediaelement",
                new RegisteredStyle(
                        "mediaelement",
                        Optional.of("/wp-includes/js/mediaelement/mediaelementplayer-legacy.min.css"),
                        List.of(),
                        Optional.of("4.2.17"),
                        "all",
                        Optional.empty()));
        styles.put(
                "wp-mediaelement",
                new RegisteredStyle(
                        "wp-mediaelement",
                        Optional.of("/wp-includes/js/mediaelement/wp-mediaelement.min.css"),
                        List.of("mediaelement"),
                        Optional.of("7.1.3"),
                        "all",
                        Optional.empty()));
        styles.put(
                "wp-block-library-theme",
                core("wp-block-library-theme", "/wp-includes/css/dist/block-library/theme.min.css"));
        styles.put(
                "wp-block-query",
                new RegisteredStyle(
                        "wp-block-query", Optional.empty(), List.of(), Optional.empty(), "all", Optional.empty()));
        inline.put("wp-block-query", List.of(".q{}"));
        assertThat(page(
                        styles,
                        inline,
                        List.of(
                                "classic-theme-styles",
                                "wp-empty-template-alert",
                                "wp-mediaelement",
                                "wp-block-library-theme",
                                "wp-block-query"),
                        0))
                .isEqualTo("<link rel='stylesheet' id='classic-theme-styles-css' href='http://example.org/wp-includes/"
                        + "css/classic-themes.min.css?ver=7.1.3' media='all' />\n"
                        + "<link rel='stylesheet' id='wp-empty-template-alert-css' href='http://example.org/wp-includes/"
                        + "css/wp-empty-template-alert.min.css?ver=7.1.3' media='all' />\n"
                        + "<link rel='stylesheet' id='mediaelement-css' href='http://example.org/wp-includes/js/"
                        + "mediaelement/mediaelementplayer-legacy.min.css?ver=4.2.17' media='all' />\n"
                        + "<link rel='stylesheet' id='wp-mediaelement-css' href='http://example.org/wp-includes/js/"
                        + "mediaelement/wp-mediaelement.min.css?ver=7.1.3' media='all' />\n"
                        + "<link rel='stylesheet' id='wp-block-library-theme-css' href='http://example.org/wp-includes/"
                        + "css/dist/block-library/theme.min.css?ver=7.1.3' media='all' />\n"
                        + "<style id=\"wp-block-query-inline-css\">\n.q{}\n/*# sourceURL=wp-block-query-inline-css */\n"
                        + "</style>\n");
    }

    @Test
    void relativeUrls() {
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        String probe = ".p1{background:url( img/s.png )}\n.p2{background:url('img/q.png')}\n"
                + ".p3{background:URL(img/u.png)}\n.p4{background:url(#frag)}\n.p5{background:url(//proto/x.png)}\n"
                + ".p6{background:url(img/a.png?x=1#y)}\n.p7{background:url(./dot.png)}\n.p8{background:url(\"\")}\n"
                + ".p9{background:url()}\n.p10{background:url(HTTPS://X/y.png)}\n.p11{background:url(mailto:x)}\n"
                + ".p12{background:url(  \"img/sp.png\"  )}\n.p13{background:url(img/a\\)b.png)}\n"
                + ".p14{background:url(\"img/a b.png\")}\n.p15{background:url(data:image/png;base64,AA==)}\n"
                + ".p16{background:url(  /root.png)}\n.p17{background:url('../../up.png')}\n"
                + ".p18{background:url(img/x.png) , url(img/y.png)}\n@import url(imp.css);\n@import \"imp2.css\";\n"
                + ".p19{background:url(\nimg/nl.png)}\n.p20{background:url(c:x)}\n.p21{background:url(?q)}\n"
                + ".p22{background:url(%20enc.png)}\n.p23{background:url(\u00e9.png)}\n"
                + ".p24{background:url(\"img/a'b.png\")}\n.p25{background:url('img/a\"b.png')}\n"
                + ".p26{background:url(img/a.png\"}\n.p27{background:url(data:x}\n.p28{background:url(Data:x)}\n"
                + ".p29{background:url(\ttab.png\t)}\n.p30{background:xurl(img/x.png)}\n";
        String probe2 = ".q1{background:url (img/sp.png)}\n.q2{background:url(' img/qs.png')}\n"
                + ".q3{background:url(  'img/sq.png')}\n.q4{background:url(DATA:x)}\n.q5{background:url(dAta:x)}\n"
                + ".q6{background:url(Http://x/y.png)}\n.q7{background:url(http:x.png)}\n"
                + ".q8{background:url(httpfoo/x.png)}\n.q9{background:url(https:/x.png)}\n"
                + ".q10{background:url(img/d.png)}\n.q11{background:url(img/d.png)}\n.q12{background:url(e.png)}\n"
                + ".q13{background:url(e.png?x)}\n.q14{background:url(f.png?x)}\n.q15{background:url(f.png)}\n"
                + ".q16{background:url(./a/./b.png)}\n.q17{background:url(a/.//b.png)}\n"
                + ".q18{background:url(a/./b/./c.png)}\n.q19{background:url(.)}\n.q20{background:url(./)}\n"
                + ".q21{background:url(..)}\n.q22{background:url(g.png)}/* url(g.png) */\n"
                + ".q23{background:url(\\'h.png\\')}\n.q24{background:url(data:)}\n.q25{background:url(#)}\n"
                + ".q26{background:url(/)}\n.q27{background:url(x)url(y)}\n.q28{background:url( )}\n"
                + ".q29{background:url(i.png'}\n.q30{background:url('j.png)}\n";
        styles.put("qw-probe", style("qw-probe", PROBE + "probe.css", List.of(), "1", probe));
        styles.put("qw-probe2", style("qw-probe2", PROBE + "probe2.css", List.of(), "1", probe2));
        styles.put("qw-cdn", style("qw-cdn", "http://cdn.example/x/y/urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-sub", style("qw-sub", SITE + "/sub/dir/urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-root", style("qw-root", "/root/dir/urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-bare", style("qw-bare", "urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-upper", style("qw-upper", "HTTP://EXAMPLE.ORG/Up/Dir/urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-hosted", style("qw-hosted", SITE + "/urls.css", List.of(), "1", URLS_CSS));
        styles.put("qw-probe-q", style("qw-probe-q", THEMES + "qwcanvas/css/q.css?x=1#f", List.of(), "1", BIG));
        String p = "/wp-content/themes/qwcanvas/probe/";
        assertThat(page(styles, Map.of(), List.of("qw-probe"), 100_000))
                .isEqualTo("<style id=\"qw-probe-inline-css\">\n.p1{background:url( " + p + "img/s.png )}\n"
                        + ".p2{background:url('" + p + "img/q.png')}\n.p3{background:URL(img/u.png)}\n"
                        + ".p4{background:url(#frag)}\n.p5{background:url(//proto/x.png)}\n"
                        + ".p6{background:url(" + p + "img/a.png?x=1#y)}\n.p7{background:url(" + p + "dot.png)}\n"
                        + ".p8{background:url(\"\")}\n.p9{background:url()}\n"
                        + ".p10{background:url(" + p + "HTTPS://X/y.png)}\n.p11{background:url(" + p + "mailto:x)}\n"
                        + ".p12{background:url(  \"" + p + "img/sp.png\"  )}\n.p13{background:url(" + p
                        + "img/a\\)b.png)}\n.p14{background:url(\"" + p + "img/a b.png\")}\n"
                        + ".p15{background:url(data:image/png;base64,AA==)}\n.p16{background:url(  /root.png)}\n"
                        + ".p17{background:url('" + p + "../../up.png')}\n.p18{background:url(" + p
                        + "img/x.png) , url(" + p + "img/y.png)}\n@import url(" + p + "imp.css);\n"
                        + "@import \"imp2.css\";\n.p19{background:url(\n" + p + "img/nl.png)}\n"
                        + ".p20{background:url(" + p + "c:x)}\n.p21{background:url(" + p + "?q)}\n"
                        + ".p22{background:url(" + p + "%20enc.png)}\n.p23{background:url(" + p + "\u00e9.png)}\n"
                        + ".p24{background:url(\"" + p + "img/a'b.png\")}\n.p25{background:url('" + p
                        + "img/a\"b.png')}\n.p26{background:url(" + p + "img/a.png\"}\n.p27{background:url(data:x}\n"
                        + ".p28{background:url(Data:x)}\n.p29{background:url(\t" + p + "tab.png\t)}\n"
                        + ".p30{background:xurl(" + p + "img/x.png)}\n\n/*# sourceURL=" + PROBE + "probe.css */\n"
                        + "</style>\n");
        assertThat(page(styles, Map.of(), List.of("qw-probe2"), 100_000))
                .isEqualTo("<style id=\"qw-probe2-inline-css\">\n.q1{background:url (" + p + "img/sp.png)}\n"
                        + ".q2{background:url(' " + p + "img/qs.png')}\n.q3{background:url(  '" + p + "img/sq.png')}\n"
                        + ".q4{background:url(" + p + "DATA:x)}\n.q5{background:url(" + p + "dAta:x)}\n"
                        + ".q6{background:url(" + p + "Http://x/y.png)}\n.q7{background:url(http:x.png)}\n"
                        + ".q8{background:url(" + p + "httpfoo/x.png)}\n.q9{background:url(https:/x.png)}\n"
                        + ".q10{background:url(" + p + "img/d.png)}\n.q11{background:url(" + p + "img/d.png)}\n"
                        + ".q12{background:url(" + p + "e.png)}\n.q13{background:url(" + p + "e.png?x)}\n"
                        + ".q14{background:url(" + p + "f.png?x)}\n.q15{background:url(" + p + "f.png)}\n"
                        + ".q16{background:url(" + p + "a/b.png)}\n.q17{background:url(" + p + "a//b.png)}\n"
                        + ".q18{background:url(" + p + "a/b/c.png)}\n.q19{background:url(" + p + ".)}\n"
                        + ".q20{background:url(" + p + ")}\n.q21{background:url(" + p + "..)}\n"
                        + ".q22{background:url(" + p + "g.png)}/* url(" + p + "g.png) */\n"
                        + ".q23{background:url(" + p + "\\'h.png\\')}\n.q24{background:url(data:)}\n"
                        + ".q25{background:url(#)}\n.q26{background:url(/)}\n.q27{background:url(" + p + "x)url(" + p
                        + "y)}\n.q28{background:url(" + p + " )}\n.q29{background:url(" + p + "i.png'}\n"
                        + ".q30{background:url('" + p + "j.png)}\n\n/*# sourceURL=" + PROBE + "probe2.css */\n"
                        + "</style>\n");
        // the stylesheet's directory, whatever its host; the scheme and host dropped in any case
        assertThat(page(
                        styles,
                        Map.of(),
                        List.of("qw-cdn", "qw-sub", "qw-root", "qw-bare", "qw-upper", "qw-hosted"),
                        100_000))
                .isEqualTo(urls("qw-cdn", "/x/y/", "http://cdn.example/x/y/urls.css")
                        + urls("qw-sub", "/sub/dir/", "http://example.org/sub/dir/urls.css")
                        + urls("qw-root", "/root/dir/", "/root/dir/urls.css")
                        + urls("qw-bare", "./", "http://urls.css")
                        + urls("qw-upper", "/Up/Dir/", "http://EXAMPLE.ORG/Up/Dir/urls.css")
                        + urls("qw-hosted", "/", "http://example.org/urls.css"));
        // each reference is rewritten where it is: a reference's text elsewhere, a reference inside another one
        styles.put(
                "qw-probe3",
                style(
                        "qw-probe3",
                        PROBE + "probe3.css",
                        List.of(),
                        "1",
                        ".r1{background:url(x/.)}\n.r2{background:url(x/./y)}\n.r3{background:url(aurl(b)}\n"
                                + ".r4{background:url(b)}\n.r5{background:url(u)}\n.r6{background:url(  )}\n"
                                + ".r7{background:url(r)}\n.r8{background:url(l)}\n"));
        assertThat(page(styles, Map.of(), List.of("qw-probe3"), 100_000))
                .isEqualTo("<style id=\"qw-probe3-inline-css\">\n.r1{background:url(" + p + "x/.)}\n"
                        + ".r2{background:url(" + p + "x/y)}\n.r3{background:url(" + p + "aurl(b)}\n"
                        + ".r4{background:url(" + p + "b)}\n.r5{background:url(" + p + "u)}\n"
                        + ".r6{background:url( " + p + " )}\n.r7{background:url(" + p + "r)}\n"
                        + ".r8{background:url(" + p + "l)}\n\n/*# sourceURL=" + PROBE + "probe3.css */\n</style>\n");
        assertThat(page(styles, Map.of(), List.of("qw-probe-q"), 100_000))
                .isEqualTo("<style id=\"qw-probe-q-inline-css\">\n.big{color:red;margin:0;padding:0}\n\n/*# sourceURL="
                        + "http://example.org/wp-content/themes/qwcanvas/css/q.css?x=1#f */\n</style>\n");
    }

    @Test
    void dependenciesFirst() {
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        Map<String, List<String>> inline = new LinkedHashMap<>();
        styles.put("qw-d2", style("qw-d2", PROBE + "tie2.css", List.of(), "2", TIE2));
        styles.put("qw-d1", style("qw-d1", PROBE + "big.css", List.of("qw-d2", "qw-d3"), "1", BIG));
        styles.put("qw-d3", style("qw-d3", PROBE + "big.css", List.of("qw-d2"), "3", BIG));
        styles.put(
                "qw-io",
                new RegisteredStyle(
                        "qw-io", Optional.empty(), List.of("qw-d4"), Optional.empty(), "all", Optional.empty()));
        styles.put(
                "qw-d4",
                new RegisteredStyle(
                        "qw-d4",
                        Optional.of(PROBE + "tie1.css"),
                        List.of(),
                        Optional.of("4"),
                        "all",
                        Optional.empty()));
        inline.put("qw-io", List.of(".io{}"));
        List<String> queue = List.of("qw-d1", "qw-d3", "qw-io", "qw-unknown");
        String io = "<style id=\"qw-io-inline-css\">\n.io{}\n/*# sourceURL=qw-io-inline-css */\n</style>\n";
        assertThat(page(styles, inline, queue, 0))
                .isEqualTo(link("qw-d2", PROBE + "tie2.css?ver=2")
                        + link("qw-d3", PROBE + "big.css?ver=3")
                        + link("qw-d1", PROBE + "big.css?ver=1")
                        + link("qw-d4", PROBE + "tie1.css?ver=4")
                        + io);
        // a dependency that is only registered is never inlined
        assertThat(page(styles, inline, queue, 100_000))
                .isEqualTo(link("qw-d2", PROBE + "tie2.css?ver=2")
                        + inlined("qw-d3", BIG, PROBE + "big.css")
                        + inlined("qw-d1", BIG, PROBE + "big.css")
                        + link("qw-d4", PROBE + "tie1.css?ver=4")
                        + io);

        // a dependency nobody registered drops the handle and every handle depending on it
        Map<String, RegisteredStyle> missing = new LinkedHashMap<>();
        missing.put("qw-miss", style("qw-miss", PROBE + "tie1.css", List.of("qw-nope"), "1", TIE1));
        missing.put("qw-after-miss", style("qw-after-miss", PROBE + "tie2.css", List.of("qw-miss"), "5", TIE2));
        missing.put("qw-ok", style("qw-ok", PROBE + "big.css", List.of(), "1", BIG));
        List<String> missQueue = List.of("qw-miss", "qw-after-miss", "qw-ok");
        assertThat(page(missing, Map.of(), missQueue, 0)).isEqualTo(link("qw-ok", PROBE + "big.css?ver=1"));
        assertThat(page(missing, Map.of(), missQueue, 100_000)).isEqualTo(inlined("qw-ok", BIG, PROBE + "big.css"));
        // every direct dependency is checked before any is visited: a missing one drops the handle and the dependencies
        // it lists before it; a chain prints dependencies first, each once; a second print skips what was printed
        String t = SITE + "/wp-content/themes/qwcanvas/";
        Map<String, RegisteredStyle> rv = new LinkedHashMap<>();
        for (String[] r : new String[][] {
            {"rv-z"},
            {"rv-y", "rv-z"},
            {"rv-x", "rv-y", "rv-z"},
            {"rv-q"},
            {"rv-p", "rv-q", "rv-missing"},
            {"rv-s"},
            {"rv-t", "rv-s", "rv-u"},
            {"rv-u", "rv-nope"},
            {"rv-w", "rv-t"},
            {"rv-late", "rv-x", "rv-z", "rv-v"},
            {"rv-v"}
        }) {
            String h = r[0];
            rv.put(
                    h,
                    new RegisteredStyle(
                            h,
                            Optional.of(t + h.substring(3) + ".css"),
                            List.of(r).subList(1, r.length),
                            Optional.of("1"),
                            "all",
                            Optional.empty()));
        }
        StylePrinter rvPrinter = printer(rv, Map.of(), 0);
        Set<String> rvPrinted = new HashSet<>();
        List<String> first = List.of("rv-x", "rv-z", "rv-p", "rv-w", "rv-unknown");
        String head = rvPrinter.print(first, SITE, Map.of(), rvPrinted);
        List<String> second = List.of("rv-x", "rv-z", "rv-p", "rv-w", "rv-unknown", "rv-late");
        String late = rvPrinter.print(second, SITE, Map.of(), rvPrinted);
        assertThat(head + late)
                .isEqualTo(link("rv-z", t + "z.css?ver=1")
                        + link("rv-y", t + "y.css?ver=1")
                        + link("rv-x", t + "x.css?ver=1")
                        + link("rv-s", t + "s.css?ver=1")
                        + link("rv-v", t + "v.css?ver=1")
                        + link("rv-late", t + "late.css?ver=1"));
        assertThat(head).doesNotContain("rv-v").doesNotContain("rv-q");

        // the failure inside the tree: a dependency printed before it stays printed
        missing.put(
                "qw-ok2",
                new RegisteredStyle(
                        "qw-ok2",
                        Optional.of(PROBE + "tie2.css"),
                        List.of(),
                        Optional.of("2"),
                        "all",
                        Optional.empty()));
        missing.put(
                "qw-after-miss", style("qw-after-miss", PROBE + "tie2.css", List.of("qw-ok2", "qw-miss"), "5", TIE2));
        assertThat(page(missing, Map.of(), List.of("qw-after-miss", "qw-ok"), 0))
                .isEqualTo(link("qw-ok2", PROBE + "tie2.css?ver=2") + link("qw-ok", PROBE + "big.css?ver=1"));
    }

    @Test
    void aLateHandleWithAnUnknownDependencyDropsOnlyItself() {
        // the custom CSS of the blocks depends on the block library, printed already, and on the global styles, not
        // registered: it prints nothing, and the block styles queued after it still print
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        styles.put("wp-block-library", core("wp-block-library", SITE + "/lib.css"));
        styles.put(
                "wp-block-custom-css",
                new RegisteredStyle(
                        "wp-block-custom-css",
                        Optional.empty(),
                        List.of("wp-block-library", "global-styles"),
                        Optional.empty(),
                        "all",
                        Optional.empty()));
        styles.put("wp-block-paragraph", core("wp-block-paragraph", SITE + "/p.css"));
        styles.put("wp-block-group", core("wp-block-group", SITE + "/g.css"));
        StylePrinter printer = printer(styles, Map.of("wp-block-custom-css", List.of(".c{}")), 0);
        Set<String> printed = new HashSet<>(Set.of("wp-block-library"));
        assertThat(printer.print(
                        List.of("wp-block-custom-css", "wp-block-paragraph", "wp-block-group"),
                        SITE,
                        Map.of(),
                        printed))
                .isEqualTo(link("wp-block-paragraph", SITE + "/p.css?ver=7.1.3")
                        + link("wp-block-group", SITE + "/g.css?ver=7.1.3"));
    }

    @Test
    void cyclesUnknownDepsAndMissingFilesTerminate() {
        // WordPress runs out of memory on a cycle and on a self-dependency; here the cycle is cut where it closes
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        styles.put("qw-c1", style("qw-c1", PROBE + "tie1.css", List.of("qw-c2"), "1", TIE1));
        styles.put("qw-c2", style("qw-c2", PROBE + "tie2.css", List.of("qw-c1"), "1", TIE2));
        styles.put("qw-self", style("qw-self", PROBE + "big.css", List.of("qw-self"), "1", BIG));
        styles.put(
                "qw-gone",
                new RegisteredStyle(
                        "qw-gone",
                        Optional.of(PROBE + "gone.css"),
                        List.of("qw-c1"),
                        Optional.of("1"),
                        "all",
                        Optional.of(new Text(null, 3))));
        String out =
                bounded("cycles", 10, () -> page(styles, Map.of(), List.of("qw-c1", "qw-self", "qw-c2", "qw-gone"), 0));
        assertThat(out)
                .isEqualTo(link("qw-c2", PROBE + "tie2.css?ver=1")
                        + link("qw-c1", PROBE + "tie1.css?ver=1")
                        + link("qw-self", PROBE + "big.css?ver=1")
                        + link("qw-gone", PROBE + "gone.css?ver=1"));
        assertThat(page(styles, Map.of(), List.of("qw-c1", "qw-c2", "qw-gone"), 100_000))
                .isEqualTo(inlined("qw-c2", TIE2, PROBE + "tie2.css")
                        + inlined("qw-c1", TIE1, PROBE + "tie1.css")
                        + link("qw-gone", PROBE + "gone.css?ver=1"));

        // a long chain, a wide fan of unknown dependencies and a large cycle print each handle once
        int n = 100_000;
        Map<String, RegisteredStyle> chain = new LinkedHashMap<>();
        List<String> fan = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            List<String> deps = List.of("h" + (i + 1) % n);
            chain.put(
                    "h" + i,
                    new RegisteredStyle("h" + i, Optional.empty(), deps, Optional.empty(), "all", Optional.empty()));
            fan.add("u" + i);
        }
        chain.put(
                "fan",
                new RegisteredStyle(
                        "fan", Optional.of(PROBE + "fan.css"), fan, Optional.of("1"), "all", Optional.empty()));
        AtomicInteger asked = new AtomicInteger();
        StyleSource counting = (handle, site) -> {
            asked.incrementAndGet();
            return Optional.ofNullable(chain.get(handle));
        };
        StylePrinter printer = new StylePrinter(List.of(counting), registry(), () -> assets(Map.of()), 40_000);
        Set<String> printed = new HashSet<>();
        String printedChain = bounded(
                "chain",
                2L * n,
                () -> printer.print(
                        List.of("h0", "fan", "h5", "fan"),
                        SITE,
                        printer.inline(List.of("h0"), SITE, 40_000, printed),
                        printed));
        assertThat(printedChain).isEmpty();
        assertThat(printed).hasSize(n).doesNotContain("fan");
        assertThat(asked.get()).isLessThan(4 * n);

        // 50,000 url() references inline within the bound
        StringBuilder css = new StringBuilder();
        for (int i = 0; i < 50_000; i++) {
            css.append(".r").append(i).append("{background:url(img/").append(i).append(".png)}\n");
        }
        Map<String, RegisteredStyle> big =
                Map.of("qw-many", style("qw-many", PROBE + "many.css", List.of(), "1", css.toString()));
        String many = bounded(
                "url references", css.length(), () -> page(big, Map.of(), List.of("qw-many"), Integer.MAX_VALUE));
        assertThat(many)
                .startsWith("<style id=\"qw-many-inline-css\">\n.r0{background:url(/wp-content/themes/qwcanvas/probe/"
                        + "img/0.png)}\n")
                .contains(".r49999{background:url(/wp-content/themes/qwcanvas/probe/img/49999.png)}\n");
        // references that each start the next one
        StringBuilder prefixes = new StringBuilder();
        for (int i = 0; i < 2_000; i++) {
            prefixes.append(".s{background:url(a").append("b".repeat(i % 50)).append(")}\n");
        }
        Map<String, RegisteredStyle> nested =
                Map.of("qw-nested", style("qw-nested", PROBE + "n.css", List.of(), "1", prefixes.toString()));
        assertThat(bounded(
                        "nested references",
                        prefixes.length(),
                        () -> page(nested, Map.of(), List.of("qw-nested"), Integer.MAX_VALUE)))
                .contains(".s{background:url(/wp-content/themes/qwcanvas/probe/abbb)}\n")
                .doesNotContain("url(a");
    }

    @Test
    void hostileHandlesAndMediaAreEscaped() {
        String handle = "qw\"'<b>&h";
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        Map<String, List<String>> inline = new LinkedHashMap<>();
        styles.put(
                handle,
                new RegisteredStyle(
                        handle,
                        Optional.of(PROBE + "tie1.css"),
                        List.of(),
                        Optional.of("1"),
                        "screen' onload='x\" >&<",
                        Optional.empty()));
        inline.put(handle, List.of(".i{color:red}"));
        styles.put("qw-ver", style("qw-ver", PROBE + "tie1.css", List.of(), "1.0&x=<'\"> y", TIE1));
        styles.put("qw-src", style("qw-src", THEMES + "qwcanvas/a b'c\"<d>.css", List.of(), "1", TIE1));
        assertThat(page(styles, inline, List.of(handle, "qw-ver", "qw-src"), 0))
                .isEqualTo("<link rel='stylesheet' id='qw&quot;&#039;&lt;b&gt;&amp;h-css' href='" + PROBE
                        + "tie1.css?ver=1' media='screen&#039; onload=&#039;x&quot; &gt;&amp;&lt;' />\n"
                        + "<style id=\"qw&quot;&apos;&lt;b&gt;&amp;h-inline-css\">\n.i{color:red}\n"
                        + "/*# sourceURL=qw%22%27%3Cb%3E%26h-inline-css */\n</style>\n"
                        + link("qw-ver", PROBE + "tie1.css?ver=1.0%26x%3D%3C%27%22%3E%20y")
                        + link("qw-src", THEMES + "qwcanvas/a%20b&#039;cd.css?ver=1"));

        // inlined: the closing tag in the stylesheet's text and an address that would leave the comment
        Map<String, RegisteredStyle> inlinedStyles = new LinkedHashMap<>();
        Map<String, List<String>> inlinedCss = new LinkedHashMap<>();
        inlinedStyles.put(
                handle,
                new RegisteredStyle(
                        handle,
                        Optional.of(PROBE + "closer.css"),
                        List.of(),
                        Optional.of("1"),
                        "print' x",
                        Optional.of(new Text(".z{color:red}</style><script>x</script>\n.y{}</STYLE >\n", 54))));
        inlinedCss.put(handle, List.of(".i{color:red}", ".j{color:blue}"));
        inlinedStyles.put("qw-srcx", style("qw-srcx", THEMES + "qwcanvas/a*/</style>b c'.css", List.of(), "1", TIE1));
        assertThat(page(inlinedStyles, inlinedCss, List.of(handle, "qw-srcx"), 100_000))
                .isEqualTo(
                        "<style id=\"qw&quot;&apos;&lt;b&gt;&amp;h-inline-css\">\n.z{color:red}\\3c\\2fstyle><script>"
                                + "x</script>\n.y{}\\3c\\2fSTYLE >\n\n.i{color:red}\n.j{color:blue}\n/*# sourceURL="
                                + "qw%22%27%3Cb%3E%26h-inline-css */\n</style>\n"
                                + "<style id=\"qw-srcx-inline-css\">\n.t{color:red}\n\n/*# sourceURL=http://example.org/"
                                + "wp-content/themes/qwcanvas/a*//styleb%20c'.css */\n</style>\n");
    }

    // ---------------------------------------------------------------------------------------------------- helpers

    /** {@code qwcanvas-style} and {@code qwcanvas-urls} with the active theme's version {@code ver}. */
    private static Map<String, RegisteredStyle> canvas(String ver) {
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        styles.put("qwcanvas-style", style("qwcanvas-style", THEMES + "qwcanvas/style.css", List.of(), ver, STYLE_CSS));
        styles.put("qwcanvas-urls", style("qwcanvas-urls", THEMES + "qwcanvas/css/urls.css", List.of(), ver, URLS_CSS));
        return styles;
    }

    /**
     * CSS a page adds to handles as its head prints (WordPress's later {@code wp_add_inline_style} calls) follows the
     * CSS the rendering added, joined as each call's CSS is; a handle that only such CSS registers prints as an
     * inline-only style, and a handle with neither registration nor CSS prints nothing.
     */
    @Test
    void cssAddedWhilePrintingFollowsTheRequests() {
        Map<String, RegisteredStyle> styles = new LinkedHashMap<>();
        styles.put("qw-box-style", core("qw-box-style", SITE + "/wp-content/qw-box.css"));
        StylePrinter printer = printer(styles, Map.of("qw-box-style", List.of(".a{}")), 0);
        Set<String> printed = new HashSet<>();
        List<String> queue = List.of("qw-box-style", "core-block-supports", "qw-nobody");
        assertThat(printer.print(
                        queue,
                        SITE,
                        Map.of(),
                        printed,
                        Map.of("qw-box-style", List.of(".b{}"), "core-block-supports", List.of(".c{}"))))
                .isEqualTo(link("qw-box-style", SITE + "/wp-content/qw-box.css?ver=7.1.3")
                        + "<style id=\"qw-box-style-inline-css\">\n.a{}\n.b{}\n"
                        + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n"
                        + inlined("core-block-supports", ".c{}", "core-block-supports-inline-css"));
        assertThat(printed).containsExactlyInAnyOrder("qw-box-style", "core-block-supports");
        // the CSS is the page's own: a print without it knows nothing of the handle
        assertThat(printer.print(List.of("core-block-supports"), SITE, Map.of(), new HashSet<>()))
                .isEmpty();
    }

    private static String page(
            Map<String, RegisteredStyle> styles, Map<String, List<String>> inline, List<String> queue, int limit) {
        StylePrinter printer = printer(styles, inline, limit);
        Set<String> printed = new HashSet<>();
        return printer.print(queue, SITE, printer.inline(queue, SITE, limit, printed), printed);
    }

    private static StylePrinter printer(
            Map<String, RegisteredStyle> styles, Map<String, List<String>> inline, int limit) {
        StyleSource source = (handle, site) -> Optional.ofNullable(styles.get(handle));
        return new StylePrinter(List.of(source), registry(), () -> assets(inline), limit);
    }

    private static StyleRegistry registry() {
        return handle -> false;
    }

    /** A style registered with a {@code src}, a version and a file to inline holding {@code css}. */
    private static RegisteredStyle style(String handle, String src, List<String> deps, String ver, String css) {
        return new RegisteredStyle(
                handle,
                Optional.of(src),
                deps,
                Optional.of(ver),
                "all",
                Optional.of(new Text(css, css.getBytes(StandardCharsets.UTF_8).length)));
    }

    private static RegisteredStyle core(String handle, String src) {
        return new RegisteredStyle(handle, Optional.of(src), List.of(), Optional.of("7.1.3"), "all", Optional.empty());
    }

    private static String link(String handle, String href) {
        return "<link rel='stylesheet' id='" + handle + "-css' href='" + href + "' media='all' />\n";
    }

    private static String inlined(String handle, String css, String src) {
        return "<style id=\"" + handle + "-inline-css\">\n" + css + "\n/*# sourceURL=" + src + " */\n</style>\n";
    }

    private static String urls(String handle, String directory, String sourceUrl) {
        return "<style id=\"" + handle + "-inline-css\">\n.a{background:url(" + directory + "img/a.png)}\n"
                + ".b{background:url(\"" + directory + "../b.png\")}\n.c{background:url(/c)}\n"
                + ".d{background:url(data:x)}\n.e{background:url(http://e/x)}\n\n/*# sourceURL=" + sourceUrl
                + " */\n</style>\n";
    }

    /** A stylesheet file: its text (null when it can no longer be read) and its size. */
    private record Text(String content, long bytes) implements StyleFile {

        @Override
        public long size() {
            return bytes;
        }

        @Override
        public Optional<String> text() {
            return Optional.ofNullable(content);
        }
    }

    /** The request's assets as far as printing reads them: the inline CSS of each handle. */
    private static AssetCollector assets(Map<String, List<String>> inline) {
        return new AssetCollector() {
            @Override
            public List<String> inlineStyles(String handle) {
                return inline.getOrDefault(handle, List.of());
            }

            @Override
            public void enqueueStyle(String handle) {}

            @Override
            public void dequeueStyle(String handle) {}

            @Override
            public void enqueueScript(String handle) {}

            @Override
            public void enqueueScriptModule(String id) {}

            @Override
            public void addInlineStyle(String handle, String css) {}

            @Override
            public void addSupportStyle(String css, int priority) {}

            @Override
            public void addFooterMarkup(String html) {}

            @Override
            public String printStoredStyles() {
                return "";
            }

            @Override
            public String printSupportStyles() {
                return "";
            }

            @Override
            public List<String> footerMarkup() {
                return List.of();
            }

            @Override
            public Snapshot snapshot() {
                return new Snapshot(0, 0, 0);
            }

            @Override
            public void rollbackTo(Snapshot snapshot) {}

            @Override
            public List<String> styles() {
                return List.of();
            }

            @Override
            public List<String> scripts() {
                return List.of();
            }

            @Override
            public List<String> scriptModules() {
                return List.of();
            }
        };
    }
}
