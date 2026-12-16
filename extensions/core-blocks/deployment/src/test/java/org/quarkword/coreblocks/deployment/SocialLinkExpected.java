package org.quarkword.coreblocks.deployment;

import org.quarkword.coreblocks.SocialServices;

/**
 * WordPress's output for the social links the tests render, as its php runs on {@code qwclassic} print it: the markup
 * given ({@code _IN}) and the rendered markup ({@code _HTML}); for the large cases the rendered markup's length in bytes
 * and its MD5 ({@code _LENGTH}, {@code _MD5}). WordPress encodes the characters of an e-mail address at random, so the
 * tests compare an {@code href} holding one with its character references decoded. The services' icons are WordPress
 * data and are not written here: each is the marker {@code {icon:<service>}}, which {@link #icons} fills from the
 * services table of the core data.
 */
final class SocialLinkExpected {

    private SocialLinkExpected() {}

    /**
     * links inside a social-links block: a known service, an unknown one holding a quote, one without a url, a bare
     * domain, a rel, a new tab and visible labels.
     */
    static final String T_LINKS_IN =
            "<!-- wp:social-links {\"openInNewTab\":true,\"showLabels\":true,\"iconColor\":\"base\",\"iconColorVa"
                    + "lue\":\"#fff\"} --><ul class=\"wp-block-social-links has-visible-labels\"><!-- wp:social-link {\"url"
                    + "\":\"https://wordpress.org\",\"service\":\"wordpress\"} /--><!-- wp:social-link {\"url\":\"example.c"
                    + "om/me\",\"service\":\"nope\\\" x\",\"label\":\"<b>Me</b>\",\"rel\":\"me\"} /--><!-- wp:social-link {"
                    + "\"service\":\"github\"} /--></ul><!-- /wp:social-links -->";

    static final String T_LINKS_HTML =
            "<ul class=\"wp-block-social-links has-visible-labels is-layout-flex wp-block-social-links-is-layout-"
                    + "flex\"><li style=\"color:#fff\" class=\"wp-social-link wp-social-link-wordpress has-base-color wp-bl"
                    + "ock-social-link\"><a rel=\"noopener nofollow\" target=\"_blank\" href=\"https://wordpress.org\" clas"
                    + "s=\"wp-block-social-link-anchor\">{icon:wordpress}<span class=\"wp-block-social-link-label\">WordPre"
                    + "ss</span></a></li><li style=\"color:#fff\" class=\"wp-social-link wp-social-link-nope&quot; x has-ba"
                    + "se-color wp-block-social-link\"><a rel=\"me noopener nofollow\" target=\"_blank\" href=\"https://exa"
                    + "mple.com/me\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-l"
                    + "abel\">&lt;b&gt;Me&lt;/b&gt;</span></a></li></ul>";

    /** an e-mail address for the mail service. */
    static final String T_MAIL_IN = "<!-- wp:social-link {\"url\":\"a@example.com\",\"service\":\"mail\"} /-->";

    static final String T_MAIL_HTML =
            "<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:a&#064;e&#120"
                    + ";ampl&#101;.&#099;o&#109;\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-"
                    + "social-link-label screen-reader-text\">Mail</span></a></li>";

    /** service names and labels. */
    static final String T_NAMES_IN =
            "[unknown]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"nope\"} /-->[missing]<!-- wp:social-li"
                    + "nk {\"url\":\"x.com\"} /-->[empty]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"\"} /-->[Icon"
                    + "]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"Icon\"} /-->[upper]<!-- wp:social-link {\"url"
                    + "\":\"x.com\",\"service\":\"WordPress\"} /-->[share]<!-- wp:social-link {\"url\":\"x.com\",\"service"
                    + "\":\"share\"} /-->[mail]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"mail\"} /-->[lsp]<!-- w"
                    + "p:social-link {\"url\":\"x.com\",\"service\":\"x\",\"label\":\"   \"} /-->[l0]<!-- wp:social-link {"
                    + "\"url\":\"x.com\",\"service\":\"x\",\"label\":\"0\"} /-->[lpad]<!-- wp:social-link {\"url\":\"x.com"
                    + "\",\"service\":\"x\",\"label\":\"  Hi  \"} /-->[lamp]<!-- wp:social-link {\"url\":\"x.com\",\"servic"
                    + "e\":\"x\",\"label\":\"a &amp; b & c \\\"q\\\" \\u0027s\\u0027\"} /-->[ltab]<!-- wp:social-link {\"ur"
                    + "l\":\"x.com\",\"service\":\"x\",\"label\":\"\\t\\n\\u00a0x\\u00a0\"} /-->[hostile]<!-- wp:social-lin"
                    + "k {\"url\":\"x.com\",\"service\":\"x\\\" onmouseover=\\\"y\"} /-->[svc_lt]<!-- wp:social-link {\"url"
                    + "\":\"x.com\",\"service\":\"<script>a</script>\"} /-->[svc_sp]<!-- wp:social-link {\"url\":\"x.com\","
                    + "\"service\":\"a b  c\"} /-->[fivehundredpx]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"five"
                    + "hundredpx\"} /-->[chain]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"chain\"} /-->[end]";

    static final String T_NAMES_HTML =
            "[unknown]<li class=\"wp-social-link wp-social-link-nope wp-block-social-link\"><a href=\"https://x.c"
                    + "om\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label scre"
                    + "en-reader-text\">Share Icon</span></a></li>[missing]<li class=\"wp-social-link wp-social-link-Icon w"
                    + "p-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:share}<s"
                    + "pan class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li>[empty]<li cla"
                    + "ss=\"wp-social-link wp-social-link- wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-bloc"
                    + "k-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Sha"
                    + "re Icon</span></a></li>[Icon]<li class=\"wp-social-link wp-social-link-Icon wp-block-social-link\"><"
                    + "a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-so"
                    + "cial-link-label screen-reader-text\">Share Icon</span></a></li>[upper]<li class=\"wp-social-link wp-"
                    + "social-link-WordPress wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-"
                    + "anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span>"
                    + "</a></li>[share]<li class=\"wp-social-link wp-social-link-share wp-block-social-link\"><a href=\"htt"
                    + "ps://x.com\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-la"
                    + "bel screen-reader-text\">Share Icon</span></a></li>[mail]<li class=\"wp-social-link wp-social-link-m"
                    + "ail wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:mai"
                    + "l}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>[lsp]<li class="
                    + "\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-"
                    + "social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span><"
                    + "/a></li>[l0]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://x.c"
                    + "om\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">X</span></a></li>[lpad]<li class=\"wp-social-link wp-social-link-x wp-block-social-link"
                    + "\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-so"
                    + "cial-link-label screen-reader-text\">Hi</span></a></li>[lamp]<li class=\"wp-social-link wp-social-li"
                    + "nk-x wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:x}"
                    + "<span class=\"wp-block-social-link-label screen-reader-text\">a &amp; b &amp; c &quot;q&quot; &#039;"
                    + "s&#039;</span></a></li>[ltab]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a h"
                    + "ref=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-li"
                    + "nk-label screen-reader-text\">\u00a0x\u00a0</span></a></li>[hostile]<li class=\"wp-social-link wp-so"
                    + "cial-link-x&quot; onmouseover=&quot;y wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-bl"
                    + "ock-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">S"
                    + "hare Icon</span></a></li>[svc_lt]<li class=\"wp-social-link wp-social-link-&lt;script&gt;a&lt;/scrip"
                    + "t&gt; wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:s"
                    + "hare}<span class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li>[svc_sp"
                    + "]<li class=\"wp-social-link wp-social-link-a b c wp-block-social-link\"><a href=\"https://x.com\" cl"
                    + "ass=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-read"
                    + "er-text\">Share Icon</span></a></li>[fivehundredpx]<li class=\"wp-social-link wp-social-link-fivehun"
                    + "dredpx wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:"
                    + "fivehundredpx}<span class=\"wp-block-social-link-label screen-reader-text\">500px</span></a></li>[ch"
                    + "ain]<li class=\"wp-social-link wp-social-link-chain wp-block-social-link\"><a href=\"https://x.com\""
                    + " class=\"wp-block-social-link-anchor\">{icon:chain}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">Link</span></a></li>[end]";

    /** urls. */
    static final String T_URLS_IN =
            "[none]<!-- wp:social-link {\"service\":\"x\"} /-->[empty]<!-- wp:social-link {\"url\":\"\",\"service"
                    + "\":\"x\"} /-->[zero]<!-- wp:social-link {\"url\":\"0\",\"service\":\"x\"} /-->[space]<!-- wp:social-"
                    + "link {\"url\":\" \",\"service\":\"x\"} /-->[https]<!-- wp:social-link {\"url\":\"https://a.b/c?d=e&f"
                    + "=g\",\"service\":\"x\"} /-->[http]<!-- wp:social-link {\"url\":\"http://a.b\",\"service\":\"x\"} /--"
                    + ">[proto]<!-- wp:social-link {\"url\":\"//a.b/c\",\"service\":\"x\"} /-->[hash]<!-- wp:social-link {"
                    + "\"url\":\"#top\",\"service\":\"x\"} /-->[rel]<!-- wp:social-link {\"url\":\"/path\",\"service\":\"x"
                    + "\"} /-->[q]<!-- wp:social-link {\"url\":\"?x=1\",\"service\":\"x\"} /-->[js]<!-- wp:social-link {\"u"
                    + "rl\":\"javascript:alert(1)\",\"service\":\"x\"} /-->[JS]<!-- wp:social-link {\"url\":\"JaVaScRiPt:al"
                    + "ert(1)\",\"service\":\"x\"} /-->[data]<!-- wp:social-link {\"url\":\"data:text/html,<b>x</b>\",\"ser"
                    + "vice\":\"x\"} /-->[vb]<!-- wp:social-link {\"url\":\"vbscript:x\",\"service\":\"x\"} /-->[mailto]<!-"
                    + "- wp:social-link {\"url\":\"mailto:a@b.co\",\"service\":\"x\"} /-->[tel]<!-- wp:social-link {\"url\""
                    + ":\"tel:+123\",\"service\":\"x\"} /-->[lead]<!-- wp:social-link {\"url\":\"  a.b\",\"service\":\"x\"}"
                    + " /-->[quote]<!-- wp:social-link {\"url\":\"a.b/\\\"><script>x</script>\",\"service\":\"x\"} /-->[nul"
                    + "]<!-- wp:social-link {\"url\":\"a.b/x\\u0000y\",\"service\":\"x\"} /-->[ftp]<!-- wp:social-link {\"u"
                    + "rl\":\"ftp://a.b\",\"service\":\"x\"} /-->[feed]<!-- wp:social-link {\"url\":\"feed:x\",\"service\":"
                    + "\"x\"} /-->[HTTPS]<!-- wp:social-link {\"url\":\"HTTPS://A.B\",\"service\":\"x\"} /-->[sp]<!-- wp:so"
                    + "cial-link {\"url\":\"a b.c/d e\",\"service\":\"x\"} /-->[unicode]<!-- wp:social-link {\"url\":\"ex\\"
                    + "u00e4mple.com/\\u00e9\",\"service\":\"x\"} /-->[colon]<!-- wp:social-link {\"url\":\"a:b\",\"service"
                    + "\":\"x\"} /-->[wwwport]<!-- wp:social-link {\"url\":\"a.b:8080/x\",\"service\":\"x\"} /-->[bs]<!-- w"
                    + "p:social-link {\"url\":\"\\\\\\\\a.b\",\"service\":\"x\"} /-->[end]";

    static final String T_URLS_HTML =
            "[none][empty][zero][space]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href"
                    + "=\"https://%20\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-la"
                    + "bel screen-reader-text\">X</span></a></li>[https]<li class=\"wp-social-link wp-social-link-x wp-bloc"
                    + "k-social-link\"><a href=\"https://a.b/c?d=e&#038;f=g\" class=\"wp-block-social-link-anchor\">{icon:x"
                    + "}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[http]<li class=\"wp"
                    + "-social-link wp-social-link-x wp-block-social-link\"><a href=\"http://a.b\" class=\"wp-block-social-"
                    + "link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li"
                    + ">[proto]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"//a.b/c\" class"
                    + "=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text"
                    + "\">X</span></a></li>[hash]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href"
                    + "=\"#top\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label scr"
                    + "een-reader-text\">X</span></a></li>[rel]<li class=\"wp-social-link wp-social-link-x wp-block-social-"
                    + "link\"><a href=\"https:///path\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-bloc"
                    + "k-social-link-label screen-reader-text\">X</span></a></li>[q]<li class=\"wp-social-link wp-social-li"
                    + "nk-x wp-block-social-link\"><a href=\"https://?x=1\" class=\"wp-block-social-link-anchor\">{icon:x}<"
                    + "span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[js]<li class=\"wp-soc"
                    + "ial-link wp-social-link-x wp-block-social-link\"><a href=\"\" class=\"wp-block-social-link-anchor\">"
                    + "{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[JS]<li class"
                    + "=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"\" class=\"wp-block-social-link-"
                    + "anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[dat"
                    + "a]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"\" class=\"wp-block-s"
                    + "ocial-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></"
                    + "a></li>[vb]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"\" class=\"w"
                    + "p-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X"
                    + "</span></a></li>[mailto]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href="
                    + "\"mailto:a@b.co\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-l"
                    + "abel screen-reader-text\">X</span></a></li>[tel]<li class=\"wp-social-link wp-social-link-x wp-block"
                    + "-social-link\"><a href=\"tel:+123\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-b"
                    + "lock-social-link-label screen-reader-text\">X</span></a></li>[lead]<li class=\"wp-social-link wp-soc"
                    + "ial-link-x wp-block-social-link\"><a href=\"https://%20%20a.b\" class=\"wp-block-social-link-anchor"
                    + "\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[quote]<li"
                    + " class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b/scriptx/script"
                    + "\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-rea"
                    + "der-text\">X</span></a></li>[nul]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\">"
                    + "<a href=\"https://a.b/xy\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-soci"
                    + "al-link-label screen-reader-text\">X</span></a></li>[ftp]<li class=\"wp-social-link wp-social-link-x"
                    + " wp-block-social-link\"><a href=\"ftp://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span cl"
                    + "ass=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[feed]<li class=\"wp-social-l"
                    + "ink wp-social-link-x wp-block-social-link\"><a href=\"feed:x\" class=\"wp-block-social-link-anchor\""
                    + ">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[HTTPS]<li c"
                    + "lass=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://A.B\" class=\"wp-blo"
                    + "ck-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</spa"
                    + "n></a></li>[sp]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://"
                    + "a%20b.c/d%20e\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-lab"
                    + "el screen-reader-text\">X</span></a></li>[unicode]<li class=\"wp-social-link wp-social-link-x wp-blo"
                    + "ck-social-link\"><a href=\"https://ex\u00e4mple.com/\u00e9\" class=\"wp-block-social-link-anchor\">{"
                    + "icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[colon]<li cla"
                    + "ss=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"\" class=\"wp-block-social-lin"
                    + "k-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[w"
                    + "wwport]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b:8080"
                    + "/x\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">X</span></a></li>[bs]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\""
                    + "><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social"
                    + "-link-label screen-reader-text\">X</span></a></li>[end]";

    /** emails. */
    static final String T_EMAILS_IN =
            "[plain]<!-- wp:social-link {\"url\":\"a@example.com\",\"service\":\"mail\"} /-->[other]<!-- wp:socia"
                    + "l-link {\"url\":\"a@example.com\",\"service\":\"x\",\"label\":\"L\"} /-->[upper]<!-- wp:social-link "
                    + "{\"url\":\"A.B+c@EXAMPLE.co\",\"service\":\"mail\"} /-->[sp]<!-- wp:social-link {\"url\":\" a@exampl"
                    + "e.com\",\"service\":\"mail\"} /-->[bad]<!-- wp:social-link {\"url\":\"a@b\",\"service\":\"mail\"} /-"
                    + "->[two]<!-- wp:social-link {\"url\":\"a@@b.co\",\"service\":\"mail\"} /-->[quote]<!-- wp:social-link"
                    + " {\"url\":\"a\\\"b@c.co\",\"service\":\"mail\"} /-->[amp]<!-- wp:social-link {\"url\":\"a&b@c.co\","
                    + "\"service\":\"mail\"} /-->[apos]<!-- wp:social-link {\"url\":\"o\\u0027neil@c.co\",\"service\":\"mai"
                    + "l\"} /-->[mailto]<!-- wp:social-link {\"url\":\"mailto:a@example.com\",\"service\":\"mail\"} /-->[pc"
                    + "t]<!-- wp:social-link {\"url\":\"a%40b@c.co\",\"service\":\"mail\"} /-->[lt]<!-- wp:social-link {\"u"
                    + "rl\":\"a<b@c.co\",\"service\":\"mail\"} /-->[gt]<!-- wp:social-link {\"url\":\"a>b@c.co\",\"service"
                    + "\":\"mail\"} /-->[uni]<!-- wp:social-link {\"url\":\"\\u00e4@c.co\",\"service\":\"mail\"} /-->[short"
                    + "]<!-- wp:social-link {\"url\":\"a@b.c\",\"service\":\"mail\"} /-->[hyph]<!-- wp:social-link {\"url\""
                    + ":\"a@-b.co\",\"service\":\"mail\"} /-->[end]";

    static final String T_EMAILS_HTML =
            "[plain]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:a&#064"
                    + ";e&#120;ampl&#101;.&#099;o&#109;\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp"
                    + "-block-social-link-label screen-reader-text\">Mail</span></a></li>[other]<li class=\"wp-social-link "
                    + "wp-social-link-x wp-block-social-link\"><a href=\"mailto:a&#064;&#101;&#120;&#097;m&#112;&#108;&#101"
                    + ";.c&#111;&#109;\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-l"
                    + "abel screen-reader-text\">L</span></a></li>[upper]<li class=\"wp-social-link wp-social-link-mail wp-"
                    + "block-social-link\"><a href=\"mailto:A.&#066;&#043;c&#064;&#069;XA&#077;&#080;LE&#046;co\" class=\"w"
                    + "p-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text"
                    + "\">Mail</span></a></li>[sp]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a "
                    + "href=\"https://%20a@example.com\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-"
                    + "block-social-link-label screen-reader-text\">Mail</span></a></li>[bad]<li class=\"wp-social-link wp-"
                    + "social-link-mail wp-block-social-link\"><a href=\"https://a@b\" class=\"wp-block-social-link-anchor"
                    + "\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>[two"
                    + "]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"https://a@@b.co\" c"
                    + "lass=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-read"
                    + "er-text\">Mail</span></a></li>[quote]<li class=\"wp-social-link wp-social-link-mail wp-block-social-"
                    + "link\"><a href=\"https://ab@c.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp"
                    + "-block-social-link-label screen-reader-text\">Mail</span></a></li>[amp]<li class=\"wp-social-link wp"
                    + "-social-link-mail wp-block-social-link\"><a href=\"mailto:&#097;&#038;&#098;&#064;&#099;&#046;&#099;"
                    + "&#111;\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label s"
                    + "creen-reader-text\">Mail</span></a></li>[apos]<li class=\"wp-social-link wp-social-link-mail wp-bloc"
                    + "k-social-link\"><a href=\"mailto:o&#039;ne&#105;l&#064;c&#046;&#099;&#111;\" class=\"wp-block-social"
                    + "-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span><"
                    + "/a></li>[mailto]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mail"
                    + "to:a@example.com\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-li"
                    + "nk-label screen-reader-text\">Mail</span></a></li>[pct]<li class=\"wp-social-link wp-social-link-mai"
                    + "l wp-block-social-link\"><a href=\"mailto:a%&#052;&#048;&#098;&#064;c&#046;co\" class=\"wp-block-soc"
                    + "ial-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</spa"
                    + "n></a></li>[lt]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"https"
                    + "://ab@c.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-lab"
                    + "el screen-reader-text\">Mail</span></a></li>[gt]<li class=\"wp-social-link wp-social-link-mail wp-bl"
                    + "ock-social-link\"><a href=\"https://ab@c.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span"
                    + " class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>[uni]<li class=\"wp-soc"
                    + "ial-link wp-social-link-mail wp-block-social-link\"><a href=\"https://\u00e4@c.co\" class=\"wp-block"
                    + "-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail<"
                    + "/span></a></li>[short]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href="
                    + "\"https://a@b.c\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-lin"
                    + "k-label screen-reader-text\">Mail</span></a></li>[hyph]<li class=\"wp-social-link wp-social-link-mai"
                    + "l wp-block-social-link\"><a href=\"https://a@-b.co\" class=\"wp-block-social-link-anchor\">{icon:mai"
                    + "l}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>[end]";

    /** rel and new tab. */
    static final String T_REL_IN =
            "<!-- wp:social-links {\"openInNewTab\":true} --><ul class=\"wp-block-social-links\"><!-- wp:social-l"
                    + "ink {\"url\":\"a.b\",\"service\":\"x\"} /--><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\","
                    + "\"rel\":\"  me  \"} /--><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"me\\\" x=\\"
                    + "\"y\"} /--><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"0\"} /--><!-- wp:social-"
                    + "link {\"url\":\"a@b.co\",\"service\":\"mail\"} /--></ul><!-- /wp:social-links --><!-- wp:social-link"
                    + "s {\"openInNewTab\":false} --><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b"
                    + "\",\"service\":\"x\",\"rel\":\"me\"} /--><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"re"
                    + "l\":\"  \"} /--><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"0\"} /--><!-- wp:so"
                    + "cial-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links -->";

    static final String T_REL_HTML =
            "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li class=\""
                    + "wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"noopener nofollow\" target=\"_blank"
                    + "\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-"
                    + "link-label screen-reader-text\">X</span></a></li><li class=\"wp-social-link wp-social-link-x wp-bloc"
                    + "k-social-link\"><a rel=\"me   noopener nofollow\" target=\"_blank\" href=\"https://a.b\" class=\"wp-"
                    + "block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</"
                    + "span></a></li><li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"me&quot; x"
                    + "=&quot;y noopener nofollow\" target=\"_blank\" href=\"https://a.b\" class=\"wp-block-social-link-anc"
                    + "hor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li><li cla"
                    + "ss=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"0 noopener nofollow\" target=\""
                    + "_blank\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-s"
                    + "ocial-link-label screen-reader-text\">X</span></a></li><li class=\"wp-social-link wp-social-link-mai"
                    + "l wp-block-social-link\"><a rel=\"noopener nofollow\" target=\"_blank\" href=\"mailto:a&#064;b&#046;"
                    + "co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label scree"
                    + "n-reader-text\">Mail</span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block-s"
                    + "ocial-links-is-layout-flex\"><li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a r"
                    + "el=\"me\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-"
                    + "social-link-label screen-reader-text\">X</span></a></li><li class=\"wp-social-link wp-social-link-x "
                    + "wp-block-social-link\"><a rel=\"\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:"
                    + "x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li><li class=\"wp-soci"
                    + "al-link wp-social-link-x wp-block-social-link\"><a rel=\"0\" href=\"https://a.b\" class=\"wp-block-s"
                    + "ocial-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></"
                    + "a></li><li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" cl"
                    + "ass=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-t"
                    + "ext\">X</span></a></li></ul>";

    /** context values. */
    static final String T_CTX_IN =
            "<!-- wp:social-links {\"showLabels\":true,\"iconColor\":\"a b\",\"iconColorValue\":\"red;x:y\",\"ico"
                    + "nBackgroundColor\":\"c\\\"d\",\"iconBackgroundColorValue\":\"#000\"} --><ul class=\"wp-block-social-"
                    + "links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links --><!"
                    + "-- wp:social-links {\"iconColorValue\":\"#fff\",\"iconBackgroundColorValue\":\"#000\"} --><ul class="
                    + "\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:"
                    + "social-links --><!-- wp:social-links {\"iconBackgroundColor\":\"base\"} --><ul class=\"wp-block-soci"
                    + "al-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links --"
                    + "><!-- wp:social-links {\"iconColor\":\"\",\"iconColorValue\":\"\",\"iconBackgroundColor\":\"\",\"ico"
                    + "nBackgroundColorValue\":\"\"} --><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\""
                    + "a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links --><!-- wp:social-links {\"showLabels\":fals"
                    + "e} --><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /-"
                    + "-></ul><!-- /wp:social-links --><!-- wp:social-links {\"showLabels\":\"0\",\"openInNewTab\":\"1\"} -"
                    + "-><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></"
                    + "ul><!-- /wp:social-links --><!-- wp:social-links {\"showLabels\":1,\"openInNewTab\":1} --><ul class="
                    + "\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:"
                    + "social-links --><!-- wp:social-links {\"showLabels\":\"false\",\"openInNewTab\":\"false\"} --><ul cl"
                    + "ass=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- "
                    + "/wp:social-links -->";

    static final String T_CTX_HTML =
            "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li style=\""
                    + "color:red;x:y;background-color:#000\" class=\"wp-social-link wp-social-link-x has-a b-color has-c&qu"
                    + "ot;d-background-color wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-an"
                    + "chor\">{icon:x}<span class=\"wp-block-social-link-label\">X</span></a></li></ul><ul class=\"wp-block"
                    + "-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li style=\"color:#fff;backgroun"
                    + "d-color:#000\" class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b"
                    + "\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-rea"
                    + "der-text\">X</span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block-social-li"
                    + "nks-is-layout-flex\"><li class=\"wp-social-link wp-social-link-x has-base-background-color wp-block-"
                    + "social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp"
                    + "-block-social-link-label screen-reader-text\">X</span></a></li></ul><ul class=\"wp-block-social-link"
                    + "s is-layout-flex wp-block-social-links-is-layout-flex\"><li style=\"color:;background-color:\" class"
                    + "=\"wp-social-link wp-social-link-x has--color has--background-color wp-block-social-link\"><a href="
                    + "\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-lab"
                    + "el screen-reader-text\">X</span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-bl"
                    + "ock-social-links-is-layout-flex\"><li class=\"wp-social-link wp-social-link-x wp-block-social-link\""
                    + "><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social"
                    + "-link-label screen-reader-text\">X</span></a></li></ul><ul class=\"wp-block-social-links is-layout-f"
                    + "lex wp-block-social-links-is-layout-flex\"><li class=\"wp-social-link wp-social-link-x wp-block-soci"
                    + "al-link\"><a rel=\"noopener nofollow\" target=\"_blank\" href=\"https://a.b\" class=\"wp-block-socia"
                    + "l-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></"
                    + "li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li "
                    + "class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"noopener nofollow\" target="
                    + "\"_blank\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block"
                    + "-social-link-label\">X</span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block"
                    + "-social-links-is-layout-flex\"><li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a"
                    + " rel=\"noopener nofollow\" target=\"_blank\" href=\"https://a.b\" class=\"wp-block-social-link-ancho"
                    + "r\">{icon:x}<span class=\"wp-block-social-link-label\">X</span></a></li></ul>";

    /** anchor and class. */
    static final String T_SUPPORTS_IN =
            "<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"anchor\":\"an\",\"className\":\"c d\"} /-->"
                    + "<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"className\":\"<x>\"} /-->";

    static final String T_SUPPORTS_HTML =
            "<li class=\"wp-social-link wp-social-link-x c d wp-block-social-link\" id=\"an\"><a href=\"https://a"
                    + ".b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">X</span></a></li><li class=\"wp-social-link wp-social-link-x &lt;x&gt; wp-block-social-"
                    + "link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-"
                    + "social-link-label screen-reader-text\">X</span></a></li>";

    /** url casts. */
    static final String T_CAST_URL_IN =
            "[s37]<!-- wp:social-link {\"service\":\"x\",\"url\":\"3.7\"} /-->[e1]<!-- wp:social-link {\"service"
                    + "\":\"x\",\"url\":\"1e1\"} /-->[sp7]<!-- wp:social-link {\"service\":\"x\",\"url\":\" 7\"} /-->[abc]<"
                    + "!-- wp:social-link {\"service\":\"x\",\"url\":\"7abc\"} /-->[neg0]<!-- wp:social-link {\"service\":"
                    + "\"x\",\"url\":-0} /-->[max]<!-- wp:social-link {\"service\":\"x\",\"url\":9223372036854775807} /-->["
                    + "max1]<!-- wp:social-link {\"service\":\"x\",\"url\":9223372036854775808} /-->[inf]<!-- wp:social-lin"
                    + "k {\"service\":\"x\",\"url\":1e400} /-->[true]<!-- wp:social-link {\"service\":\"x\",\"url\":true} /"
                    + "-->[false]<!-- wp:social-link {\"service\":\"x\",\"url\":false} /-->[null]<!-- wp:social-link {\"ser"
                    + "vice\":\"x\",\"url\":null} /-->[list]<!-- wp:social-link {\"service\":\"x\",\"url\":[1]} /-->[obj]<!"
                    + "-- wp:social-link {\"service\":\"x\",\"url\":{\"a\":1}} /-->[elist]<!-- wp:social-link {\"service\":"
                    + "\"x\",\"url\":[]} /-->[nul]<!-- wp:social-link {\"service\":\"x\",\"url\":\"a\\u0000b\"} /-->[end]";

    static final String T_CAST_URL_HTML =
            "[s37]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://3.7\" clas"
                    + "s=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-tex"
                    + "t\">X</span></a></li>[e1]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href="
                    + "\"https://1e1\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-lab"
                    + "el screen-reader-text\">X</span></a></li>[sp7]<li class=\"wp-social-link wp-social-link-x wp-block-s"
                    + "ocial-link\"><a href=\"https://%207\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp"
                    + "-block-social-link-label screen-reader-text\">X</span></a></li>[abc]<li class=\"wp-social-link wp-so"
                    + "cial-link-x wp-block-social-link\"><a href=\"https://7abc\" class=\"wp-block-social-link-anchor\">{i"
                    + "con:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[neg0][max][max"
                    + "1][inf][true][false][null][list][obj][elist][nul]<li class=\"wp-social-link wp-social-link-x wp-bloc"
                    + "k-social-link\"><a href=\"https://ab\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"w"
                    + "p-block-social-link-label screen-reader-text\">X</span></a></li>[end]";

    /** service casts. */
    static final String T_CAST_SERVICE_IN =
            "[s37]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"3.7\"} /-->[e1]<!-- wp:social-link {\"url\":"
                    + "\"a.b\",\"service\":\"1e1\"} /-->[sp7]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\" 7\"} /-->["
                    + "abc]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"7abc\"} /-->[neg0]<!-- wp:social-link {\"url"
                    + "\":\"a.b\",\"service\":-0} /-->[max]<!-- wp:social-link {\"url\":\"a.b\",\"service\":922337203685477"
                    + "5807} /-->[max1]<!-- wp:social-link {\"url\":\"a.b\",\"service\":9223372036854775808} /-->[inf]<!-- "
                    + "wp:social-link {\"url\":\"a.b\",\"service\":1e400} /-->[true]<!-- wp:social-link {\"url\":\"a.b\",\""
                    + "service\":true} /-->[false]<!-- wp:social-link {\"url\":\"a.b\",\"service\":false} /-->[null]<!-- wp"
                    + ":social-link {\"url\":\"a.b\",\"service\":null} /-->[list]<!-- wp:social-link {\"url\":\"a.b\",\"ser"
                    + "vice\":[1]} /-->[obj]<!-- wp:social-link {\"url\":\"a.b\",\"service\":{\"a\":1}} /-->[elist]<!-- wp:"
                    + "social-link {\"url\":\"a.b\",\"service\":[]} /-->[nul]<!-- wp:social-link {\"url\":\"a.b\",\"service"
                    + "\":\"a\\u0000b\"} /-->[end]";

    static final String T_CAST_SERVICE_HTML =
            "[s37]<li class=\"wp-social-link wp-social-link-3.7 wp-block-social-link\"><a href=\"https://a.b\" cl"
                    + "ass=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-read"
                    + "er-text\">Share Icon</span></a></li>[e1]<li class=\"wp-social-link wp-social-link-1e1 wp-block-socia"
                    + "l-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-"
                    + "block-social-link-label screen-reader-text\">Share Icon</span></a></li>[sp7]<li class=\"wp-social-li"
                    + "nk wp-social-link- 7 wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anc"
                    + "hor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a"
                    + "></li>[abc]<li class=\"wp-social-link wp-social-link-7abc wp-block-social-link\"><a href=\"https://a"
                    + ".b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label scre"
                    + "en-reader-text\">Share Icon</span></a></li>[neg0]<li class=\"wp-social-link wp-social-link-Icon wp-b"
                    + "lock-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span c"
                    + "lass=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li>[max]<li class=\"wp"
                    + "-social-link wp-social-link-Icon wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-soc"
                    + "ial-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Share Ic"
                    + "on</span></a></li>[max1]<li class=\"wp-social-link wp-social-link-Icon wp-block-social-link\"><a hre"
                    + "f=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-li"
                    + "nk-label screen-reader-text\">Share Icon</span></a></li>[inf]<li class=\"wp-social-link wp-social-li"
                    + "nk-Icon wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:s"
                    + "hare}<span class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li>[true]<"
                    + "li class=\"wp-social-link wp-social-link-Icon wp-block-social-link\"><a href=\"https://a.b\" class="
                    + "\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-t"
                    + "ext\">Share Icon</span></a></li>[false]<li class=\"wp-social-link wp-social-link-Icon wp-block-socia"
                    + "l-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-"
                    + "block-social-link-label screen-reader-text\">Share Icon</span></a></li>[null]<li class=\"wp-social-l"
                    + "ink wp-social-link-Icon wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-"
                    + "anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span>"
                    + "</a></li>[list]<li class=\"wp-social-link wp-social-link-Icon wp-block-social-link\"><a href=\"https"
                    + "://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label "
                    + "screen-reader-text\">Share Icon</span></a></li>[obj]<li class=\"wp-social-link wp-social-link-Icon w"
                    + "p-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<spa"
                    + "n class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li>[elist]<li class"
                    + "=\"wp-social-link wp-social-link-Icon wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-bloc"
                    + "k-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">Sha"
                    + "re Icon</span></a></li>[nul]<li class=\"wp-social-link wp-social-link-a\u0000b wp-block-social-link"
                    + "\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-"
                    + "social-link-label screen-reader-text\">Share Icon</span></a></li>[end]";

    /** label casts. */
    static final String T_CAST_LABEL_IN =
            "[s37]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":\"3.7\"} /-->[e1]<!-- wp:socia"
                    + "l-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":\"1e1\"} /-->[sp7]<!-- wp:social-link {\"url\":"
                    + "\"a.b\",\"service\":\"x\",\"label\":\" 7\"} /-->[abc]<!-- wp:social-link {\"url\":\"a.b\",\"service"
                    + "\":\"x\",\"label\":\"7abc\"} /-->[neg0]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"labe"
                    + "l\":-0} /-->[max]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":922337203685477580"
                    + "7} /-->[max1]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":9223372036854775808} /"
                    + "-->[inf]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":1e400} /-->[true]<!-- wp:so"
                    + "cial-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":true} /-->[false]<!-- wp:social-link {\"url\""
                    + ":\"a.b\",\"service\":\"x\",\"label\":false} /-->[null]<!-- wp:social-link {\"url\":\"a.b\",\"service"
                    + "\":\"x\",\"label\":null} /-->[list]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":"
                    + "[1]} /-->[obj]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":{\"a\":1}} /-->[elist"
                    + "]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"label\":[]} /-->[nul]<!-- wp:social-link {"
                    + "\"url\":\"a.b\",\"service\":\"x\",\"label\":\"a\\u0000b\"} /-->[end]";

    static final String T_CAST_LABEL_HTML =
            "[s37]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" clas"
                    + "s=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-tex"
                    + "t\">3.7</span></a></li>[e1]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a hre"
                    + "f=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-l"
                    + "abel screen-reader-text\">1e1</span></a></li>[sp7]<li class=\"wp-social-link wp-social-link-x wp-blo"
                    + "ck-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class="
                    + "\"wp-block-social-link-label screen-reader-text\">7</span></a></li>[abc]<li class=\"wp-social-link w"
                    + "p-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\""
                    + ">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">7abc</span></a></li>[neg0]<li"
                    + " class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-b"
                    + "lock-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</s"
                    + "pan></a></li>[max]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https"
                    + "://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label scre"
                    + "en-reader-text\">X</span></a></li>[max1]<li class=\"wp-social-link wp-social-link-x wp-block-social-"
                    + "link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-"
                    + "social-link-label screen-reader-text\">X</span></a></li>[inf]<li class=\"wp-social-link wp-social-li"
                    + "nk-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<s"
                    + "pan class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[true]<li class=\"wp-so"
                    + "cial-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-li"
                    + "nk-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>["
                    + "false]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" cla"
                    + "ss=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-te"
                    + "xt\">X</span></a></li>[null]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a hr"
                    + "ef=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-"
                    + "label screen-reader-text\">X</span></a></li>[list]<li class=\"wp-social-link wp-social-link-x wp-blo"
                    + "ck-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class="
                    + "\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[obj]<li class=\"wp-social-link w"
                    + "p-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\""
                    + ">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[elist]<li c"
                    + "lass=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-blo"
                    + "ck-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</spa"
                    + "n></a></li>[nul]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https:/"
                    + "/a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen"
                    + "-reader-text\">a\u0000b</span></a></li>[end]";

    /** rel casts. */
    static final String T_CAST_REL_IN =
            "[s37]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"3.7\"} /-->[e1]<!-- wp:social-"
                    + "link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"1e1\"} /-->[sp7]<!-- wp:social-link {\"url\":\"a.b"
                    + "\",\"service\":\"x\",\"rel\":\" 7\"} /-->[abc]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\""
                    + ",\"rel\":\"7abc\"} /-->[neg0]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":-0} /-->"
                    + "[max]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":9223372036854775807} /-->[max1]<"
                    + "!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":9223372036854775808} /-->[inf]<!-- wp:"
                    + "social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":1e400} /-->[true]<!-- wp:social-link {\"url\""
                    + ":\"a.b\",\"service\":\"x\",\"rel\":true} /-->[false]<!-- wp:social-link {\"url\":\"a.b\",\"service\""
                    + ":\"x\",\"rel\":false} /-->[null]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":null}"
                    + " /-->[list]<!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":[1]} /-->[obj]<!-- wp:soci"
                    + "al-link {\"url\":\"a.b\",\"service\":\"x\",\"rel\":{\"a\":1}} /-->[elist]<!-- wp:social-link {\"url"
                    + "\":\"a.b\",\"service\":\"x\",\"rel\":[]} /-->[nul]<!-- wp:social-link {\"url\":\"a.b\",\"service\":"
                    + "\"x\",\"rel\":\"a\\u0000b\"} /-->[end]";

    static final String T_CAST_REL_HTML =
            "[s37]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"3.7\" href=\"https:"
                    + "//a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label scree"
                    + "n-reader-text\">X</span></a></li>[e1]<li class=\"wp-social-link wp-social-link-x wp-block-social-lin"
                    + "k\"><a rel=\"1e1\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\""
                    + "wp-block-social-link-label screen-reader-text\">X</span></a></li>[sp7]<li class=\"wp-social-link wp-"
                    + "social-link-x wp-block-social-link\"><a rel=\"7\" href=\"https://a.b\" class=\"wp-block-social-link-"
                    + "anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[abc"
                    + "]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"7abc\" href=\"https://a"
                    + ".b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">X</span></a></li>[neg0]<li class=\"wp-social-link wp-social-link-x wp-block-social-link"
                    + "\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-soci"
                    + "al-link-label screen-reader-text\">X</span></a></li>[max]<li class=\"wp-social-link wp-social-link-x"
                    + " wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span "
                    + "class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[max1]<li class=\"wp-social"
                    + "-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-a"
                    + "nchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[inf]"
                    + "<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"w"
                    + "p-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X"
                    + "</span></a></li>[true]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"h"
                    + "ttps://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label "
                    + "screen-reader-text\">X</span></a></li>[false]<li class=\"wp-social-link wp-social-link-x wp-block-so"
                    + "cial-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-b"
                    + "lock-social-link-label screen-reader-text\">X</span></a></li>[null]<li class=\"wp-social-link wp-soc"
                    + "ial-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{ico"
                    + "n:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[list]<li class="
                    + "\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-so"
                    + "cial-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a"
                    + "></li>[obj]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b"
                    + "\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-rea"
                    + "der-text\">X</span></a></li>[elist]<li class=\"wp-social-link wp-social-link-x wp-block-social-link"
                    + "\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-soci"
                    + "al-link-label screen-reader-text\">X</span></a></li>[nul]<li class=\"wp-social-link wp-social-link-x"
                    + " wp-block-social-link\"><a rel=\"a\u0000b\" href=\"https://a.b\" class=\"wp-block-social-link-anchor"
                    + "\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[end]";

    /** empty rel. */
    static final String T_REL2_IN =
            "<!-- wp:social-links {\"openInNewTab\":true} --><ul class=\"wp-block-social-links\"><!-- wp:social-l"
                    + "ink {\"url\":\"a.b\",\"service\":\"x\",\"rel\":\"\"} /--><!-- wp:social-link {\"url\":\"a.b\",\"serv"
                    + "ice\":\"x\",\"rel\":\"  \"} /--></ul><!-- /wp:social-links --><!-- wp:social-link {\"url\":\"a.b\","
                    + "\"service\":\"x\",\"rel\":\"\"} /-->";

    static final String T_REL2_HTML =
            "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li class=\""
                    + "wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"noopener nofollow\" target=\"_blank"
                    + "\" href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-"
                    + "link-label screen-reader-text\">X</span></a></li><li class=\"wp-social-link wp-social-link-x wp-bloc"
                    + "k-social-link\"><a rel=\"noopener nofollow\" target=\"_blank\" href=\"https://a.b\" class=\"wp-block"
                    + "-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span>"
                    + "</a></li></ul><li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a"
                    + ".b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-r"
                    + "eader-text\">X</span></a></li>";

    /** colour values with semicolons and one side. */
    static final String T_COLOURS2_IN =
            "<!-- wp:social-links {\"iconColorValue\":\"red;\",\"iconBackgroundColorValue\":\"x;\"} --><ul class="
                    + "\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:"
                    + "social-links --><!-- wp:social-links {\"iconBackgroundColorValue\":\"#000\"} --><ul class=\"wp-block"
                    + "-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-lin"
                    + "ks --><!-- wp:social-links {\"iconColorValue\":\" red \"} --><ul class=\"wp-block-social-links\"><!-"
                    + "- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links --><!-- wp:socia"
                    + "l-links {\"iconColor\":\"a\",\"iconBackgroundColorValue\":\"b\",\"className\":\"q\"} --><ul class=\""
                    + "wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\",\"className\":\"z\","
                    + "\"anchor\":\"an\"} /--></ul><!-- /wp:social-links -->";

    static final String T_COLOURS2_HTML =
            "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li style=\""
                    + "color:red;background-color:x\" class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a hre"
                    + "f=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-l"
                    + "abel screen-reader-text\">X</span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-"
                    + "block-social-links-is-layout-flex\"><li style=\"background-color:#000\" class=\"wp-social-link wp-so"
                    + "cial-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{ic"
                    + "on:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li></ul><ul class="
                    + "\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li style=\"color: red"
                    + "\" class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp"
                    + "-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X<"
                    + "/span></a></li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout"
                    + "-flex\"><li style=\"background-color:b\" class=\"wp-social-link wp-social-link-x has-a-color z wp-bl"
                    + "ock-social-link\" id=\"an\"><a href=\"https://a.b\" class=\"wp-block-social-link-anchor\">{icon:x}<s"
                    + "pan class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li></ul>";

    /** non-string context values. */
    static final String T_CTX_CASTS_IN =
            "<!-- wp:social-links {\"iconColor\":5,\"iconColorValue\":true,\"showLabels\":\"x\",\"openInNewTab\":"
                    + "0} --><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url\":\"a.b\",\"service\":\"x\"} /-"
                    + "-></ul><!-- /wp:social-links --><!-- wp:social-links {\"iconColor\":null,\"iconColorValue\":[\"r\"],"
                    + "\"iconBackgroundColor\":{\"a\":1}} --><ul class=\"wp-block-social-links\"><!-- wp:social-link {\"url"
                    + "\":\"a.b\",\"service\":\"x\"} /--></ul><!-- /wp:social-links -->";

    static final String T_CTX_CASTS_HTML =
            "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li class=\""
                    + "wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-block-soci"
                    + "al-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a><"
                    + "/li></ul><ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\"><li"
                    + " class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" class=\"wp-b"
                    + "lock-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</s"
                    + "pan></a></li></ul>";

    /** scheme detection. */
    static final String T_SCHEMES_IN =
            "[lh]<!-- wp:social-link {\"url\":\"localhost:80\",\"service\":\"x\"} /-->[lhx]<!-- wp:social-link {"
                    + "\"url\":\"localhost:8x\",\"service\":\"x\"} /-->[ab1]<!-- wp:social-link {\"url\":\"a:1\",\"service"
                    + "\":\"x\"} /-->[skype]<!-- wp:social-link {\"url\":\"skype:me\",\"service\":\"x\"} /-->[sms]<!-- wp:s"
                    + "ocial-link {\"url\":\"sms:1\",\"service\":\"x\"} /-->[ttt]<!-- wp:social-link {\"url\":\"http:/a\","
                    + "\"service\":\"x\"} /-->[bad]<!-- wp:social-link {\"url\":\"http:///a\",\"service\":\"x\"} /-->[pct]<"
                    + "!-- wp:social-link {\"url\":\"%41.b\",\"service\":\"x\"} /-->[col0]<!-- wp:social-link {\"url\":\":x"
                    + "\",\"service\":\"x\"} /-->[hashq]<!-- wp:social-link {\"url\":\"#a\\\"b\",\"service\":\"x\"} /-->[sl"
                    + "sl]<!-- wp:social-link {\"url\":\"//\",\"service\":\"x\"} /-->[hash]<!-- wp:social-link {\"url\":\"#"
                    + "\",\"service\":\"x\"} /-->[up]<!-- wp:social-link {\"url\":\"Mailto:a@b.co\",\"service\":\"x\"} /-->"
                    + "[spc]<!-- wp:social-link {\"url\":\"a.b/?q=a b&c=<d>\",\"service\":\"x\"} /-->[end]";

    static final String T_SCHEMES_HTML =
            "[lh]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://localhost:8"
                    + "0\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-re"
                    + "ader-text\">X</span></a></li>[lhx]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\""
                    + "><a href=\"\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label"
                    + " screen-reader-text\">X</span></a></li>[ab1]<li class=\"wp-social-link wp-social-link-x wp-block-soc"
                    + "ial-link\"><a href=\"https://a:1\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-bl"
                    + "ock-social-link-label screen-reader-text\">X</span></a></li>[skype]<li class=\"wp-social-link wp-soc"
                    + "ial-link-x wp-block-social-link\"><a href=\"\" class=\"wp-block-social-link-anchor\">{icon:x}<span c"
                    + "lass=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[sms]<li class=\"wp-social-l"
                    + "ink wp-social-link-x wp-block-social-link\"><a href=\"https://sms:1\" class=\"wp-block-social-link-a"
                    + "nchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[ttt]"
                    + "<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"http:/a\" class=\"wp-bl"
                    + "ock-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</sp"
                    + "an></a></li>[bad]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https:"
                    + "//http:///a\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label"
                    + " screen-reader-text\">X</span></a></li>[pct]<li class=\"wp-social-link wp-social-link-x wp-block-soc"
                    + "ial-link\"><a href=\"https://%41.b\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-"
                    + "block-social-link-label screen-reader-text\">X</span></a></li>[col0]<li class=\"wp-social-link wp-so"
                    + "cial-link-x wp-block-social-link\"><a href=\"https://:x\" class=\"wp-block-social-link-anchor\">{ico"
                    + "n:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[hashq]<li class="
                    + "\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"#ab\" class=\"wp-block-social-lin"
                    + "k-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[s"
                    + "lsl]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"//\" class=\"wp-blo"
                    + "ck-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</spa"
                    + "n></a></li>[hash]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"#\" cl"
                    + "ass=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-t"
                    + "ext\">X</span></a></li>[up]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a hre"
                    + "f=\"mailto:a@b.co\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link"
                    + "-label screen-reader-text\">X</span></a></li>[spc]<li class=\"wp-social-link wp-social-link-x wp-blo"
                    + "ck-social-link\"><a href=\"https://a.b/?q=a%20b&#038;c=d\" class=\"wp-block-social-link-anchor\">{ic"
                    + "on:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[end]";

    /** an address with a line feed before the at sign, and labels with zero. */
    static final String T_LF_IN =
            "[lf]<!-- wp:social-link {\"url\":\"a\\n@b.co\",\"service\":\"mail\"} /-->[lf2]<!-- wp:social-link {"
                    + "\"url\":\"ab\\n@b.co\",\"service\":\"mail\"} /-->[l0sp]<!-- wp:social-link {\"url\":\"a.b\",\"servic"
                    + "e\":\"x\",\"label\":\" 0 \"} /-->[cr]<!-- wp:social-link {\"url\":\"a\\r@b.co\",\"service\":\"mail\""
                    + "} /-->[end]";

    static final String T_LF_HTML =
            "[lf]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:a&#010;&#"
                    + "064;&#098;.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-"
                    + "label screen-reader-text\">Mail</span></a></li>[lf2]<li class=\"wp-social-link wp-social-link-mail w"
                    + "p-block-social-link\"><a href=\"mailto:a&#098;&#064;b&#046;c&#111;\" class=\"wp-block-social-link-an"
                    + "chor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>"
                    + "[l0sp]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://a.b\" cla"
                    + "ss=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-te"
                    + "xt\">X</span></a></li>[cr]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a h"
                    + "ref=\"https://a@b.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-socia"
                    + "l-link-label screen-reader-text\">Mail</span></a></li>[end]";

    /** two e-mail links in one request. */
    static final String T_TWO_IN =
            "<!-- wp:social-link {\"url\":\"first.last@example.com\",\"service\":\"mail\"} /--><!-- wp:social-lin"
                    + "k {\"url\":\"first.last@example.com\",\"service\":\"mail\"} /-->";

    static final String T_TWO_HTML =
            "<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:f&#105;r&#115"
                    + ";t.la&#115;t&#064;e&#120;a&#109;&#112;&#108;&#101;.&#099;&#111;&#109;\" class=\"wp-block-social-link"
                    + "-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></"
                    + "li><li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:fi&#114;&#"
                    + "115;t.&#108;&#097;s&#116;&#064;ex&#097;&#109;pl&#101;.c&#111;&#109;\" class=\"wp-block-social-link-a"
                    + "nchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li"
                    + ">";

    /** values that would break out. */
    static final String H_INJECT_IN =
            "[svc]<!-- wp:social-link {\"url\":\"x.com\",\"service\":\"x\\\" onmouseover=\\\"y\"} /-->[svcq]<!-- "
                    + "wp:social-link {\"url\":\"x.com\",\"service\":\"x\\u0027 onmouseover=\\u0027y\"} /-->[nulurl]<!-- wp"
                    + ":social-link {\"url\":\"x.com/a\\u0000\\\" onx=\\\"y\",\"service\":\"x\"} /-->[label]<!-- wp:social-"
                    + "link {\"url\":\"x.com\",\"service\":\"x\",\"label\":\"<img src=x onerror=y>\"} /-->[rel]<!-- wp:soci"
                    + "al-link {\"url\":\"x.com\",\"service\":\"x\",\"rel\":\"\\\"><script>x</script>\"} /-->[urlq]<!-- wp:"
                    + "social-link {\"url\":\"x.com/\\\"onmouseover=\\\"y\",\"service\":\"x\"} /-->[js]<!-- wp:social-link "
                    + "{\"url\":\"  javascript:alert(1)\",\"service\":\"x\"} /-->[jsenc]<!-- wp:social-link {\"url\":\"java"
                    + "&#115;cript:alert(1)\",\"service\":\"x\"} /-->[mailq]<!-- wp:social-link {\"url\":\"a\\u0027b@c.co\""
                    + ",\"service\":\"mail\",\"label\":\"\\u0027><x\"} /-->[end]";

    static final String H_INJECT_HTML =
            "[svc]<li class=\"wp-social-link wp-social-link-x&quot; onmouseover=&quot;y wp-block-social-link\"><a"
                    + " href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{icon:share}<span class=\"wp-block-soc"
                    + "ial-link-label screen-reader-text\">Share Icon</span></a></li>[svcq]<li class=\"wp-social-link wp-so"
                    + "cial-link-x&#039; onmouseover=&#039;y wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-bl"
                    + "ock-social-link-anchor\">{icon:share}<span class=\"wp-block-social-link-label screen-reader-text\">S"
                    + "hare Icon</span></a></li>[nulurl]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\">"
                    + "<a href=\"https://x.com/a%20onx=y\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-b"
                    + "lock-social-link-label screen-reader-text\">X</span></a></li>[label]<li class=\"wp-social-link wp-so"
                    + "cial-link-x wp-block-social-link\"><a href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{"
                    + "icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">&lt;img src=x onerror=y&gt;</sp"
                    + "an></a></li>[rel]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a rel=\"&quot;&"
                    + "gt;&lt;script&gt;x&lt;/script&gt;\" href=\"https://x.com\" class=\"wp-block-social-link-anchor\">{ic"
                    + "on:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li>[urlq]<li class="
                    + "\"wp-social-link wp-social-link-x wp-block-social-link\"><a href=\"https://x.com/onmouseover=y\" cla"
                    + "ss=\"wp-block-social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-te"
                    + "xt\">X</span></a></li>[js]<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a href"
                    + "=\"https://%20%20javascript:alert(1)\" class=\"wp-block-social-link-anchor\">{icon:x}<span class=\"w"
                    + "p-block-social-link-label screen-reader-text\">X</span></a></li>[jsenc]<li class=\"wp-social-link wp"
                    + "-social-link-x wp-block-social-link\"><a href=\"https://java&#115;cript:alert(1)\" class=\"wp-block-"
                    + "social-link-anchor\">{icon:x}<span class=\"wp-block-social-link-label screen-reader-text\">X</span><"
                    + "/a></li>[mailq]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailt"
                    + "o:a&#039;b&#064;c.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-socia"
                    + "l-link-label screen-reader-text\">&#039;&gt;&lt;x</span></a></li>[end]";

    /** a label, a service, a rel and a url of about a megabyte each. */
    static final int H_MEGABYTE_LENGTH = 9_175_725;

    static final String H_MEGABYTE_MD5 = "e0a3a00714ed90eaed18498a4b9dde38";

    /** an e-mail address of about a megabyte, decoded. */
    static final int H_MEGABYTE_MAIL_LENGTH = 1_049_150;

    static final String H_MEGABYTE_MAIL_MD5 = "1fd5487c215e84a4a8e06be80c307afe";

    /** an address starting with digits and a slash, the shape where both are written plain (decoded). */
    static final String T_SLASH_HTTPS_IN = "<!-- wp:social-link {\"url\":\"1/a@b.co\",\"service\":\"mail\"} /-->";

    static final String T_SLASH_HTTPS_HTML =
            "<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"https://mailto:1/a@b"
                    + ".co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label scre"
                    + "en-reader-text\">Mail</span></a></li>";

    /** an address starting with digits and a slash, the mailto shape (decoded). */
    static final String T_SLASH_MAILTO_IN = "<!-- wp:social-link {\"url\":\"1/a@b.co\",\"service\":\"mail\"} /-->";

    static final String T_SLASH_MAILTO_HTML =
            "<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:1/a@b.co\" cl"
                    + "ass=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reade"
                    + "r-text\">Mail</span></a></li>";

    /** local parts holding characters esc_url drops when they are written plain. */
    static final String T_DROPPED_IN =
            "[brace]<!-- wp:social-link {\"url\":\"a{b@c.co\",\"service\":\"mail\"} /-->[close]<!-- wp:social-lin"
                    + "k {\"url\":\"a}b@c.co\",\"service\":\"mail\"} /-->[tick]<!-- wp:social-link {\"url\":\"a`b@c.co\",\""
                    + "service\":\"mail\"} /-->[caret]<!-- wp:social-link {\"url\":\"a^b@c.co\",\"service\":\"mail\"} /-->["
                    + "end]";

    static final String T_DROPPED_HTML =
            "[brace]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:a&#123"
                    + ";b&#064;c.co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-l"
                    + "abel screen-reader-text\">Mail</span></a></li>[close]<li class=\"wp-social-link wp-social-link-mail "
                    + "wp-block-social-link\"><a href=\"mailto:&#097;&#098;&#064;&#099;.&#099;&#111;\" class=\"wp-block-soc"
                    + "ial-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label screen-reader-text\">Mail</spa"
                    + "n></a></li>[tick]<li class=\"wp-social-link wp-social-link-mail wp-block-social-link\"><a href=\"mai"
                    + "lto:&#097;&#096;b&#064;&#099;&#046;co\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class"
                    + "=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>[caret]<li class=\"wp-social-"
                    + "link wp-social-link-mail wp-block-social-link\"><a href=\"mailto:&#097;&#094;b&#064;&#099;&#046;c&#1"
                    + "11;\" class=\"wp-block-social-link-anchor\">{icon:mail}<span class=\"wp-block-social-link-label scre"
                    + "en-reader-text\">Mail</span></a></li>[end]";

    /** {@code html} with each {@code {icon:<service>}} marker written as that service's icon in {@code services}. */
    static String icons(String html, SocialServices services) {
        StringBuilder out = new StringBuilder(html.length() + 4_096);
        int from = 0;
        int at;
        while ((at = html.indexOf("{icon:", from)) >= 0) {
            int end = html.indexOf('}', at);
            String service = html.substring(at + "{icon:".length(), end);
            out.append(html, from, at).append(services.icon(service).orElse("{no icon for " + service + "}"));
            from = end + 1;
        }
        return out.append(html, from, html.length()).toString();
    }

    /** {@code html} with every decimal character reference written as its character, as PHP's {@code chr} does. */
    static String decoded(String html) {
        StringBuilder out = new StringBuilder(html.length());
        int i = 0;
        while (i < html.length()) {
            int end = html.indexOf(';', i);
            if (html.startsWith("&#", i) && end > i + 2 && digits(html, i + 2, end)) {
                out.append((char) Integer.parseInt(html.substring(i + 2, end)));
                i = end + 1;
            } else {
                out.append(html.charAt(i++));
            }
        }
        return out.toString();
    }

    private static boolean digits(String text, int from, int to) {
        if (to - from > 7) {
            return false;
        }
        for (int i = from; i < to; i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }
}
