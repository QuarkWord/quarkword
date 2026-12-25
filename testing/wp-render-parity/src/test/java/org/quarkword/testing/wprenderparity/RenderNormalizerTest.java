package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class RenderNormalizerTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** The render second of the uniqids 5f8e1c2b\u2026. */
    private static final long T = 0x5f8e1c2bL;
    /** The render second of the uniqids 6937a1b2\u2026. */
    private static final long T2 = 0x6937a1b2L;

    private static String plain(String html) {
        return at(html, T);
    }

    private static String at(String html, long renderedAt) {
        return RenderNormalizer.normalize(html, Map.of(), Map.of(), renderedAt);
    }

    @Test
    void uniqidByFirstAppearance() {
        assertThat(plain("a 5f8e1c2b3a4d9 b 5f8e1c2b3a4da a 5f8e1c2b3a4d9"))
                .isEqualTo("a {uniqid:1} b {uniqid:2} a {uniqid:1}");
        assertThat(plain("12 5f8e1c2b3a4d 14 5f8e1c2b3a4d9e")).isEqualTo("12 5f8e1c2b3a4d 14 5f8e1c2b3a4d9e");
    }

    @Test
    void uniqidInAttributesAndJsonStrings() {
        String html = "<figure data-wp-context=\"{&quot;imageId&quot;:&quot;6937a1b2c3d4e&quot;}\""
                + " data-wp-key=\"6937a1b2c3d4e\"></figure><script>"
                + "{\"6937a1b2c3d4f\":{\"galleryId\":\"6937a1b2c3d4e\"}}"
                + "</script>";
        assertThat(at(html, T2))
                .isEqualTo("<figure data-wp-context=\"{&quot;imageId&quot;:&quot;{uniqid:1}&quot;}\""
                        + " data-wp-key=\"{uniqid:1}\"></figure><script>{\"{uniqid:2}\":{\"galleryId\":\"{uniqid:1}\"}}"
                        + "</script>");
    }

    @Test
    void uniqidIsAWholeWordOfLowerCaseHex() {
        // Part of a longer word, upper-case hex, or a letter beyond f: not a uniqid.
        assertThat(plain("x5f8e1c2b3a4d9 5f8e1c2b3a4d9_ 5F8E1C2B3A4D9 5f8e1c2b3a4dg"))
                .isEqualTo("x5f8e1c2b3a4d9 5f8e1c2b3a4d9_ 5F8E1C2B3A4D9 5f8e1c2b3a4dg");
        // Hyphens, quotes and pipes are boundaries.
        assertThat(plain("wp-5f8e1c2b3a4d9-x|5f8e1c2b3a4d9|")).isEqualTo("wp-{uniqid:1}-x|{uniqid:1}|");
    }

    @Test
    void uniqidHasTheShapeOfTheRenderClock() {
        // Within 600 seconds of the render time, and a microsecond of at most 999999 (f423f).
        long second = 0x6b18e6cbL;
        assertThat(at("6b18e6cbeaa86 6b18e6cbf423f", second)).isEqualTo("{uniqid:1} {uniqid:2}");
        assertThat(at("6b18e6cbeaa86", second + 600)).isEqualTo("{uniqid:1}");
        assertThat(at("6b18e6cbeaa86", second - 600)).isEqualTo("{uniqid:1}");
        assertThat(at("6b18e6cbeaa86", second + 601)).isEqualTo("6b18e6cbeaa86");
        assertThat(at("6b18e6cbf4240", second)).isEqualTo("6b18e6cbf4240");
        // A uniqid of digits only, as PHP prints at some seconds, is still one.
        assertThat(at("6937912312345", 0x69379123L)).isEqualTo("{uniqid:1}");
    }

    @Test
    void otherThirteenDigitWordsStayVisible() {
        long now = 1_765_253_554L;
        assertThat(at("ISBN 9780306406157", now)).isEqualTo("ISBN 9780306406157");
        assertThat(at("ISBN 9780306406157", now)).isNotEqualTo(at("ISBN 9780306406158", now));
        assertThat(at("<i data-ms=\"1765000000123\">", now)).isEqualTo("<i data-ms=\"1765000000123\">");
        assertThat(at("<i data-ms=\"1765000000123\">", now)).isNotEqualTo(at("<i data-ms=\"1765000000124\">", now));
    }

    @Test
    void oneNumberingAcrossHtmlStateAndConfig() throws Exception {
        String html = "<figure data-wp-key=\"6937a1b2c3d4e\"></figure>";
        JsonNode rightState = JSON.readTree("{\"metadata\":{\"6937a1b2c3d4e\":{\"alt\":\"x\"}}}");
        JsonNode wrongState = JSON.readTree("{\"metadata\":{\"6937a1b2c3d4f\":{\"alt\":\"x\"}}}");
        JsonNode config = JSON.readTree("{\"imageIds\":[\"6937a1b2c3d4e\"],\"n\":3}");

        RenderNormalizer.Session a = new RenderNormalizer.Session(Map.of(), Map.of(), T2);
        assertThat(a.html(html)).isEqualTo("<figure data-wp-key=\"{uniqid:1}\"></figure>");
        JsonNode a1 = a.json(rightState);
        assertThat(a1.toString()).isEqualTo("{\"metadata\":{\"{uniqid:1}\":{\"alt\":\"x\"}}}");
        assertThat(a.json(config).toString()).isEqualTo("{\"imageIds\":[\"{uniqid:1}\"],\"n\":3}");

        // A state keyed by an id that is not the html's shows as a difference.
        RenderNormalizer.Session b = new RenderNormalizer.Session(Map.of(), Map.of(), T2);
        b.html(html);
        assertThat(b.json(wrongState)).isNotEqualTo(a1);
        assertThat(b.json(wrongState).toString()).isEqualTo("{\"metadata\":{\"{uniqid:2}\":{\"alt\":\"x\"}}}");
    }

    @Test
    void mailtoDecoded() {
        assertThat(plain("<a href=\"mailto:&#97;b@x.test\">&#x61;b@x.test</a>"))
                .isEqualTo("<a href=\"mailto:ab@x.test\">ab@x.test</a>");
        assertThat(plain("<p>&#97;b@x.test</p><a href=\"https://x.test/&#97;\">&#97;</a>"))
                .isEqualTo("<p>&#97;b@x.test</p><a href=\"https://x.test/&#97;\">&#97;</a>");
    }

    @Test
    void mailtoAsWordPressEncodesIt() {
        // The social link's address as WordPress printed it once (zero-padded decimal references, some letters plain).
        String wp = "<li class=\"wp-social-link\"><a href=\"mailto:"
                + "&#097;&#064;&#101;x&#097;m&#112;&#108;e&#046;&#099;o&#109;\""
                + " class=\"wp-block-social-link-anchor\"><svg width=\"24\"><path d=\"M1\"></path></svg>"
                + "<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>";
        RenderNormalizer.Session session = new RenderNormalizer.Session(Map.of(), Map.of(), T);
        assertThat(session.html(wp))
                .isEqualTo("<li class=\"wp-social-link\"><a href=\"mailto:a@example.com\""
                        + " class=\"wp-block-social-link-anchor\"><svg width=\"24\"><path d=\"M1\"></path></svg>"
                        + "<span class=\"wp-block-social-link-label screen-reader-text\">Mail</span></a></li>");
        assertThat(session.mailtoLinks()).isEqualTo(1);
        assertThat(session.encodedAtSigns()).isEqualTo(1);
        // A plain address normalises the same, but the counts tell it apart.
        RenderNormalizer.Session plainSide = new RenderNormalizer.Session(Map.of(), Map.of(), T);
        plainSide.html("<a href=\"mailto:a@example.com\">x</a><a href=\"/\">y</a>");
        assertThat(plainSide.mailtoLinks()).isEqualTo(1);
        assertThat(plainSide.encodedAtSigns()).isZero();
    }

    @Test
    void percentInTheAddressStaysAsWordPressPrintsIt() {
        // Social link hrefs WordPress printed for three addresses holding a percent sign (each one an encoding where
        // the escape's characters came out plain, one where the percent sign was a reference, one where its digits
        // were): all three normalise to the address itself.
        String[][] runs = {
            {"a%41b@x.test", "mailto:a%41&#098;&#064;x&#046;tes&#116;"},
            {"a%41b@x.test", "mailto:&#097;&#037;41&#098;&#064;&#120;.te&#115;t"},
            {"a%41b@x.test", "mailto:a%&#052;&#049;b&#064;x.t&#101;&#115;t"},
            {"a%2Bz@x.test", "mailto:a%2B&#122;&#064;x&#046;tes&#116;"},
            {"a%2Bz@x.test", "mailto:&#097;&#037;2B&#122;&#064;&#120;.te&#115;t"},
            {"a%2Bz@x.test", "mailto:a%&#050;&#066;z&#064;x.t&#101;&#115;t"},
            {"pct%25@x.test", "mailto:pc&#116;%25&#064;&#120;.t&#101;&#115;t"},
            {"pct%25@x.test", "mailto:pc&#116;&#037;25&#064;x.&#116;&#101;s&#116;"},
            {"pct%25@x.test", "mailto:&#112;&#099;t%&#050;&#053;&#064;x.t&#101;st"},
        };
        for (String[] run : runs) {
            assertThat(plain("<a href=\"" + run[1] + "\" class=\"wp-block-social-link-anchor\">"))
                    .as(run[1])
                    .isEqualTo("<a href=\"mailto:" + run[0] + "\" class=\"wp-block-social-link-anchor\">");
        }
    }

    @Test
    void mailtoDetailsOfTheLink() {
        // Single quotes, unquoted values, an upper-case scheme and tag name, an encoded scheme, hex references.
        assertThat(plain("<A class=x HREF='MAILTO:&#x62;'>&#X62;</A>")).isEqualTo("<A class=x HREF='MAILTO:b'>b</A>");
        assertThat(plain("<a href=mailto:&#99;%40d>c</a>")).isEqualTo("<a href=mailto:c%40d>c</a>");
        assertThat(plain("<a href=\"&#109;ailto:&#99;\">x</a>")).isEqualTo("<a href=\"mailto:c\">x</a>");
        // Decoded markup characters, and plain " ' >, come out in one fixed form; plain & and < are kept.
        assertThat(plain("<a href=\"mailto:&#34;&#x26;&#60;&#62;&#39;'>&amp;\">&#38;&#060;'>&#x27;&lt;</a>"))
                .isEqualTo("<a href=\"mailto:&quot;&amp;&lt;&gt;&#039;&#039;&gt;&amp;\">"
                        + "&amp;&lt;&#039;&gt;&#039;&lt;</a>");
        assertThat(plain("<a href='mailto:\"&#39;'>x</a>")).isEqualTo("<a href='mailto:&quot;&#039;'>x</a>");
        // Escapes are kept as written.
        assertThat(plain("<a href=\"mailto:a%20b%0a%7f%41\">x</a>"))
                .isEqualTo("<a href=\"mailto:a%20b%0a%7f%41\">x</a>");
        // A typographic character and its reference compare equal in the link text.
        assertThat(plain("<a href=\"mailto:x\">it&#8217;s</a>")).isEqualTo(plain("<a href=\"mailto:x\">it\u2019s</a>"));
        // Tags inside the link keep their attributes; only text is decoded.
        assertThat(plain("<a href=\"mailto:x\"><span title=\"&#97;\">&#97;</span></a>&#97;"))
                .isEqualTo("<a href=\"mailto:x\"><span title=\"&#97;\">a</span></a>&#97;");
        // A link that is never closed ends at the next link.
        assertThat(plain("<a href=\"mailto:x\">&#97;<a href=\"/y\">&#97;</a>"))
                .isEqualTo("<a href=\"mailto:x\">a<a href=\"/y\">&#97;</a>");
        // Not a link: abbr.
        assertThat(plain("<abbr href=\"mailto:&#97;\">&#97;</abbr>"))
                .isEqualTo("<abbr href=\"mailto:&#97;\">&#97;</abbr>");
    }

    @Test
    void malformedReferencesStayAsTheyAre() {
        assertThat(plain("<a href=\"mailto:&#;&#x;&#97&#1114112;&#xD800;&#123456789;%G1%4\">&#0;&#a;</a>"))
                .isEqualTo("<a href=\"mailto:&#;&#x;&#97&#1114112;&#xD800;&#123456789;%G1%4\">&#0;&#a;</a>");
        // An unterminated tag or attribute value is left alone.
        assertThat(plain("<a href=\"mailto:&#97;")).isEqualTo("<a href=\"mailto:&#97;");
        assertThat(plain("<a href=\"mailto:&#97;\"")).isEqualTo("<a href=\"mailto:&#97;\"");
    }

    @Test
    void anUnterminatedTagIsSkippedAndTheScanGoesOn() {
        assertThat(plain("<a title='x <a href=\"mailto:&#97;\">&#97;</a>"))
                .isEqualTo("<a title='x <a href=\"mailto:a\">a</a>");
        assertThat(plain("<a href=\"mailto:&#97; <p>x</p><a href=mailto:&#98;>&#98;</a>"))
                .isEqualTo("<a href=\"mailto:&#97; <p>x</p><a href=mailto:b>b</a>");
    }

    @Test
    void termAndUserIds() {
        Map<Long, String> terms = Map.of(7L, "news", 2L, "uncategorized", 9L, "cars");
        Map<Long, String> users = Map.of(3L, "bob");
        assertThat(RenderNormalizer.normalize("cat-item-7 post-7", terms, users, T))
                .isEqualTo("cat-item-{T:news} post-7");
        String html = "<li class=\"cat-item cat-item-2 current-cat\"><a href=\"/?cat=2\">x</a></li>"
                + "<li class=\"wp-block-term term-9 post_tag\">"
                + "<a class=\"tag-cloud-link tag-link-9 tag-link-position-1\""
                + " href=\"/?tag_id=9&cat=7&amp;cat=2&#038;author=3\" data-term-id=\"7\" data-x='1'>y</a></li>"
                + "<a href=\"/?author=3\" class=\"author-3 term-7x pre-term-7 cat-item-8\" data-term-id='9'>z</a>";
        assertThat(RenderNormalizer.normalize(html, terms, users, T))
                .isEqualTo("<li class=\"cat-item cat-item-{T:uncategorized} current-cat\">"
                        + "<a href=\"/?cat={T:uncategorized}\">"
                        + "x</a></li><li class=\"wp-block-term term-{T:cars} post_tag\">"
                        + "<a class=\"tag-cloud-link"
                        + " tag-link-{T:cars} tag-link-position-1\" href=\"/?tag_id={T:cars}&cat={T:news}"
                        + "&amp;cat={T:uncategorized}&#038;author={U:bob}\" data-term-id=\"{T:news}\""
                        + " data-x='1'>y</a></li>"
                        + "<a href=\"/?author={U:bob}\" class=\"author-{U:bob} term-7x pre-term-7 cat-item-8\""
                        + " data-term-id='{T:cars}'>z</a>");
    }

    @Test
    void categoryAndTagBodyClasses() {
        Map<Long, String> terms = Map.of(2001L, "news", 2002L, "featured");
        // an archive's body classes name the term by slug and by id
        assertThat(RenderNormalizer.normalize(
                        "<body class=\"archive category category-news category-2001 wp-embed-responsive\">",
                        terms,
                        Map.of(),
                        T))
                .isEqualTo("<body class=\"archive category category-news category-{T:news} wp-embed-responsive\">");
        assertThat(RenderNormalizer.normalize("<body class=\"archive tag tag-featured tag-2002\">", terms, Map.of(), T))
                .isEqualTo("<body class=\"archive tag tag-featured tag-{T:featured}\">");
        // inside a longer name, followed by a letter, or naming no term: kept; tag-link still read as before
        assertThat(RenderNormalizer.normalize(
                        "wp-category-2001 subcategory-2001 category-2001x tag-2001_ category-2003 tag-link-2002",
                        terms,
                        Map.of(),
                        T))
                .isEqualTo("wp-category-2001 subcategory-2001 category-2001x tag-2001_ category-2003"
                        + " tag-link-{T:featured}");
    }

    @Test
    void restAlternateLinksOfTermsAndUsers() {
        Map<Long, String> terms = Map.of(2001L, "news", 2002L, "featured");
        Map<Long, String> users = Map.of(502L, "bob");
        String head = "<link rel=\"alternate\" title=\"JSON\" type=\"application/json\""
                + " href=\"http://example.org/wp-json/wp/v2/categories/2001\" />"
                + "<link rel=\"alternate\" href=\"http://example.org/wp-json/wp/v2/tags/2002\" />"
                + "<link rel=\"alternate\" href=\"http://example.org/?rest_route=/wp/v2/users/502\" />";
        assertThat(RenderNormalizer.normalize(head, terms, users, T))
                .isEqualTo("<link rel=\"alternate\" title=\"JSON\" type=\"application/json\""
                        + " href=\"http://example.org/wp-json/wp/v2/categories/{T:news}\" />"
                        + "<link rel=\"alternate\" href=\"http://example.org/wp-json/wp/v2/tags/{T:featured}\" />"
                        + "<link rel=\"alternate\" href=\"http://example.org/?rest_route=/wp/v2/users/{U:bob}\" />");
        // a post's path, a user id under a term path, more digits or another kind: kept
        String kept = "/wp/v2/posts/2001 /wp/v2/categories/502 /wp/v2/tags/20021 /wp/v2/users/2001"
                + " /wp/v2/categories/2001/x2 /wp/v3/tags/2002 /wp/v2/categories/2001a";
        assertThat(RenderNormalizer.normalize(kept, terms, users, T))
                .isEqualTo("/wp/v2/posts/2001 /wp/v2/categories/502 /wp/v2/tags/20021 /wp/v2/users/2001"
                        + " /wp/v2/categories/{T:news}/x2 /wp/v3/tags/2002 /wp/v2/categories/2001a");
    }

    @Test
    void idsOfOtherKeysAndUnknownIdsAreKept() {
        Map<Long, String> terms = Map.of(7L, "news");
        assertThat(RenderNormalizer.normalize(
                        "?p=7 &page_id=7 ?cat=70 ?cat=07x cat-item-99999999999999999999", terms, Map.of(), T))
                .isEqualTo("?p=7 &page_id=7 ?cat=70 ?cat=07x cat-item-99999999999999999999");
        // A user id where a term id belongs names no term.
        assertThat(RenderNormalizer.normalize("cat-item-501", terms, Map.of(501L, "bob"), T))
                .isEqualTo("cat-item-501");
    }

    @Test
    void refsInTheReplacementsAreNotTakenForUniqids() {
        // A ref that has the shape of a uniqid at the render time.
        long second = 0xa0000000L;
        Map<Long, String> terms = Map.of(7L, "a0000000000aa");
        assertThat(RenderNormalizer.normalize("cat-item-7 a0000000000aa", terms, Map.of(), second))
                .isEqualTo("cat-item-{T:a0000000000aa} {uniqid:1}");
    }

    @Test
    void sideIdsFromTheFixtures() {
        RenderFixtures fixtures = RenderFixtures.load("base");
        Map<String, Long> ids = new HashMap<>(fixtures.fixedIds());
        ids.put("news", 2002L);
        ids.put("bob", 502L);
        ids.put("post-format-aside", 2009L);
        assertThat(RenderNormalizer.normalize(
                        "cat-item-2002 author-502 post-1001 term-2009 term-1001 author-2002", fixtures, ids, T))
                .isEqualTo("cat-item-{T:news} author-{U:bob} post-1001 term-{T:post-format-aside} term-1001"
                        + " author-2002");
    }

    @Test
    void sideIdsAreChecked() {
        RenderFixtures fixtures = RenderFixtures.load("base");
        assertThatThrownBy(() -> RenderNormalizer.session(fixtures, null, Map.of("news", 2002L, "europe", 2002L), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("share the id 2002");
        assertThatThrownBy(() -> RenderNormalizer.session(fixtures, null, Map.of("news", 1001L, "alpha", 1001L), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("share the id 1001");
        assertThatThrownBy(() -> RenderNormalizer.session(fixtures, null, Map.of("ghost", 2003L), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ghost");
        assertThatThrownBy(() -> RenderNormalizer.session(fixtures, null, Map.of("Post-Format-X", 2003L), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Post-Format-X");
        assertThatThrownBy(() -> RenderNormalizer.session(fixtures, null, Map.of("post-format-", 2003L), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("post-format-");
        assertThatThrownBy(() -> new RenderNormalizer.Session(Map.of(5L, "news"), Map.of(5L, "bob"), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("names a term and a user");
        assertThatThrownBy(() -> new RenderNormalizer.Session(Map.of(5L, "news}"), Map.of(), T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("news}");
        // Posts a case writes are known refs.
        RenderCases cases = RenderCases.load("org/quarkword/testing/wprenderparity/kinds-cases.json");
        RenderCase writes = cases.cases().get(3);
        Map<String, Long> ids = new HashMap<>(cases.fixtures().fixedIds());
        ids.put("extra", 1020L);
        assertThat(RenderNormalizer.session(cases.fixtures(), writes, ids, T).html("post-1020"))
                .isEqualTo("post-1020");
        assertThatThrownBy(() -> RenderNormalizer.session(cases.fixtures(), null, ids, T))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("extra");
    }

    // Hostile input: every case below finishes within 10 seconds and allocates at most 200 bytes per input character
    // plus 10 MB.

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    @Test
    void aMillionUniqidsInSixteenMegabytes() {
        StringBuilder sb = new StringBuilder(16_000_000);
        String second = Long.toHexString(T2);
        for (int i = 0; i < 1_000_000; i++) {
            String micro = Integer.toHexString(i);
            sb.append('"')
                    .append(second)
                    .append("0".repeat(5 - micro.length()))
                    .append(micro)
                    .append("\",");
        }
        String html = sb.toString();
        assertThat(html).hasSize(16_000_000);
        String out = bounded("a million uniqids", html.length(), () -> at(html, T2));
        assertThat(out).startsWith("\"{uniqid:1}\",\"{uniqid:2}\",").endsWith("\"{uniqid:1000000}\",");
    }

    @Test
    void sixteenMegabytesOfOneRepeatedUniqidAndIds() {
        String one = "<li class=\"cat-item-7\" data-k=\"6937a1b2c3d4e\">?author=3&#038;cat=7 6937a1b2c3d4f</li>";
        String html = one.repeat(16 * 1024 * 1024 / one.length());
        String out = bounded(
                "16 MB of ids",
                html.length(),
                () -> RenderNormalizer.normalize(html, Map.of(7L, "news"), Map.of(3L, "bob"), T2));
        String expected = "<li class=\"cat-item-{T:news}\" data-k=\"{uniqid:1}\">?author={U:bob}&#038;cat={T:news}"
                + " {uniqid:2}</li>";
        assertThat(out).hasSize(expected.length() * (html.length() / one.length()));
        assertThat(out).startsWith(expected + expected).endsWith(expected);
    }

    @Test
    void malformedMailtoLinks() {
        String[] pieces = {
            "<a href=\"mailto:",
            "<a href=mailto:&#",
            "<a href='mailto:&#x",
            "&#99999999999999999999;",
            "<a ",
            "<a href=\"mailto:x\">&#97",
            "</a",
            "%",
            "%4",
            "<a href=\"mailto:x\">",
            "&#X;",
            "<",
            "\"",
            "'",
            "<a title='",
            "<a title=\"x' ",
            "<a b=\"'\" c='",
            "<a = ",
            "<a x=",
            "<a\t/=/"
        };
        for (String piece : pieces) {
            String html = piece.repeat(8 * 1024 * 1024 / piece.length());
            String out = bounded("repeated " + piece, html.length(), () -> plain(html));
            assertThat(out).hasSizeLessThanOrEqualTo(html.length() * 7);
        }
        // Unterminated tags in front of a real link: the link is still normalised.
        String html = "<a title='".repeat(1_000_000) + "<a href=\"mailto:&#97;\">&#97;</a>";
        String out = bounded("unterminated tags before a link", html.length(), () -> plain(html));
        assertThat(out).endsWith("<a href=\"mailto:a\">a</a>");
        // Many closed mailto links whose every character is encoded.
        String link = "<a href=\"mailto:&#097;&#064;&#98;&#x2e;c\">&#097;&#064;b&#046;c</a>";
        String links = link.repeat(16 * 1024 * 1024 / link.length());
        RenderNormalizer.Session session = new RenderNormalizer.Session(Map.of(), Map.of(), T);
        String normalised = bounded("encoded mailto links", links.length(), () -> session.html(links));
        assertThat(normalised).startsWith("<a href=\"mailto:a@b.c\">a@b.c</a><a href=\"mailto:a@b.c\">");
        assertThat(session.mailtoLinks()).isEqualTo(links.length() / link.length());
        assertThat(session.encodedAtSigns()).isEqualTo(session.mailtoLinks());
    }

    @Test
    void hugeDigitRunsAfterIdPrefixes() {
        String html = "cat-item-" + "9".repeat(16 * 1024 * 1024) + " ?cat=" + "1".repeat(1024 * 1024);
        String out = bounded(
                "huge digit runs",
                html.length(),
                () -> RenderNormalizer.normalize(html, Map.of(9L, "news"), Map.of(), T));
        assertThat(out).isEqualTo(html);
    }

    @Test
    void emptyInteractivityStoresAreDropped() throws Exception {
        ObjectMapper json = new ObjectMapper();
        // WordPress's state after a static gallery on a classic theme: the image namespace read, never written
        assertThat(RenderNormalizer.nonEmptyStores(json.readTree("{\"core/image\":[]}"))
                        .toString())
                .isEqualTo("{}");
        assertThat(RenderNormalizer.nonEmptyStores(json.readTree("{\"a\":{},\"b\":{\"x\":1},\"c\":[],\"d\":[0]}"))
                        .toString())
                .isEqualTo("{\"b\":{\"x\":1},\"d\":[0]}");
    }
}
