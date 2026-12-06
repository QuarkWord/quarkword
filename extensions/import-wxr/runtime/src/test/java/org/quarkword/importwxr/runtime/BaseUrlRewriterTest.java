package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;

class BaseUrlRewriterTest {

    static final String OLD = "http://127.0.0.1:8099/old";
    static final String SITE = "http://example.test";

    /** One recorded case: WordPress's importer ran on {@code input}; {@code difference} names a README row. */
    record Case(
            String name,
            String rule,
            String difference,
            String base,
            String site,
            String input,
            String wordpress,
            String expected) {

        @Override
        public String toString() {
            return (difference == null ? "as WordPress" : difference) + " / " + rule + " / " + name;
        }
    }

    static List<Case> cases() {
        try (InputStream in = BaseUrlRewriterTest.class.getResourceAsStream("/url-rewrite-cases.json")) {
            JsonNode root = new ObjectMapper().readTree(in);
            List<Case> cases = new ArrayList<>();
            for (JsonNode c : root.get("cases")) {
                cases.add(new Case(
                        c.get("name").asText(),
                        c.get("rule").asText(),
                        c.get("difference").isNull()
                                ? null
                                : c.get("difference").asText(),
                        c.get("base").asText(),
                        c.get("site").asText(),
                        c.get("input").asText(),
                        c.get("wordpress").asText(),
                        c.has("expected") ? c.get("expected").asText() : null));
            }
            return cases;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String post100() {
        try (InputStream in = BaseUrlRewriterTest.class.getResourceAsStream("/post-100.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void recordedCase(Case c) {
        String actual = BaseUrlRewriter.rewrite(c.input(), c.base(), c.site());
        if (c.difference() == null) {
            assertThat(actual).as("WordPress's output").isEqualTo(c.wordpress());
        } else {
            assertThat(actual).as("QuarkWord's output, " + c.difference()).isEqualTo(c.expected());
            assertThat(actual).as("differs from WordPress").isNotEqualTo(c.wordpress());
        }
    }

    @Test
    void everyDifferenceLabelIsAReadmeRow() throws IOException {
        String readme = Files.readString(Path.of("../README.md"));
        for (Case c : cases()) {
            if (c.difference() != null) {
                assertThat(readme).as(c.name()).contains("| " + c.difference() + " |");
            }
        }
    }

    @Test
    void everyRuleHasACaseAsWordPressAndEveryDifferenceACase() {
        List<Case> cases = cases();
        assertThat(cases.stream()
                        .filter(c -> c.difference() == null)
                        .map(Case::rule)
                        .distinct())
                .containsExactlyInAnyOrder(
                        "HTML URL attributes",
                        "url() in style attributes",
                        "URLs in text",
                        "block attributes",
                        "a site URL with a path");
        assertThat(cases.stream().map(Case::difference).distinct())
                .contains("D6", "D7", "D8", "D9", "D10", "D11", "D12", "D13", "D14", "D15", "D16", "D17", "D18");
    }

    @Test
    void fixturePost100RewritesToSiteUrl() {
        String in = post100();
        String out = BaseUrlRewriter.rewrite(in, OLD, SITE);

        assertThat(out).contains("<a href=\"http://example.test/?p=104\">page</a>");
        assertThat(out)
                .contains("<!-- wp:image {\"id\":10,\"sizeSlug\":\"medium\","
                        + "\"url\":\"http://example.test/wp-content/uploads/2019/03/photo.png\"} -->");
        assertThat(out).contains("<img src=\"http://example.test/wp-content/uploads/2019/03/photo-300x200.png\"");
        assertThat(out)
                .as("srcset is not rewritten")
                .contains("srcset=\"http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo-300x200.png 300w, "
                        + "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo.png 40w\"");
        assertThat(out).contains("and http://example.test/wp-content/uploads/2019/03/photo2.png and");
        assertThat(out).contains("http://elsewhere.test/a.png");
        assertThat(out).contains("<!-- wp:block {\"ref\":113} /-->\n[gallery ids=\"10,20\"]\n");
        assertThat(out).contains("<script>alert(1)</script><p onclick=\"x()\">kses?</p>");

        String child = BaseUrlRewriter.rewrite("<a href=\"http://127.0.0.1:8099/old-2/x\">x</a>", OLD, SITE);
        assertThat(child)
                .as("a sibling path is not under the base")
                .isEqualTo("<a href=\"http://127.0.0.1:8099/old-2/x\">x</a>");
    }

    @Test
    void noBaseNoChange() {
        String in = post100();
        assertThat(BaseUrlRewriter.rewrite(in, "", SITE)).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite(in, "   ", SITE)).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite(in, null, SITE)).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite(in, "not a url", SITE)).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite(in, "ftp://127.0.0.1/old", SITE)).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite(in, OLD, "/relative")).isSameAs(in);
        assertThat(BaseUrlRewriter.rewrite("", OLD, SITE)).isEmpty();
    }

    @Test
    void closingParenthesisIsNotPartOfTheUrlD8() {
        assertThat(BaseUrlRewriter.rewrite(
                        "<p>(see http://127.0.0.1:8099/old) and (http://127.0.0.1:8099/old/a(b))</p>", OLD, SITE))
                .isEqualTo("<p>(see http://example.test) and (http://example.test/a(b))</p>");
    }

    @Test
    void shortcodeAttributeUrlsEndAtTheirQuoteD9() {
        assertThat(BaseUrlRewriter.rewrite(
                        "[audio src='http://127.0.0.1:8099/old/a.mp3'] [video src=\"//127.0.0.1:8099/old/v.mp4\"]"
                                + " [audio src=http://127.0.0.1:8099/old/b.mp3]",
                        OLD,
                        SITE))
                .isEqualTo("[audio src='http://example.test/a.mp3'] [video src=\"http://example.test/v.mp4\"]"
                        + " [audio src=http://example.test/b.mp3]");
    }

    @Test
    void htmlHeadAndBodyTagsAreNeverRead() {
        String in = "<html manifest=\"" + OLD + "/m\"><head profile=\"" + OLD + "/p\"><body background=\"" + OLD
                + "/b.png\" style=\"background:url(" + OLD + "/c.png)\">";
        assertThat(BaseUrlRewriter.rewrite(in, OLD, SITE)).isEqualTo(in);
        assertThat(BaseUrlRewriter.rewrite(
                        in + "<p style=\"background:url(" + OLD + "/c.png)\">" + OLD + "/t", OLD, SITE))
                .isEqualTo(in + "<p style=\"background:url(&quot;" + SITE + "/c.png&quot;)\">" + SITE + "/t");
    }

    @Test
    void aRelativeResultNeverNamesAnotherHostD18() {
        assertThat(BaseUrlRewriter.rewrite("<a href=\"/old//evil.example/x\">a</a>", OLD, SITE))
                .isEqualTo("<a href=\"http://example.test//evil.example/x\">a</a>");
        assertThat(BaseUrlRewriter.rewrite("<a href=\"/old/\\evil.example/x\">a</a>", OLD, SITE + ":8443"))
                .isEqualTo("<a href=\"http://example.test:8443//evil.example/x\">a</a>");
        // with a site path the result starts with that path, and stays relative
        assertThat(BaseUrlRewriter.rewrite("<a href=\"/old//evil.example/x\">a</a>", OLD, SITE + "/blog"))
                .isEqualTo("<a href=\"/blog//evil.example/x\">a</a>");
    }

    @Test
    void aTextUrlsHostEndsAtPunctuation() {
        String base = "http://old.example.org";
        assertThat(BaseUrlRewriter.rewrite(
                        "<p>见http://old.example.org。好 http://old.example.org… http://old.example.org，x "
                                + "http://old.example.org!x/y http://old.example.org:80. http://old.example.org- z</p>",
                        base,
                        SITE + "/blog"))
                .isEqualTo("<p>见http://example.test/blog/。好 http://example.test/blog/… http://example.test/blog/，x "
                        + "http://example.test/blog/!x/y http://example.test/blog/. http://example.test/blog/- z</p>");
    }

    @Test
    void unchangedBlocksAndTextKeepTheirBytes() {
        String in = "<!-- wp:paragraph   {\"a\" : \"x\"}   -->\n<p>a &amp;&nbsp;b</p>\n<!--   /wp:paragraph   -->"
                + "<!-- wp:image {\"url\":\"http://127.0.0.1:8099/old/a.png\"} /-->";
        assertThat(BaseUrlRewriter.rewrite(in, OLD, SITE))
                .isEqualTo("<!-- wp:paragraph   {\"a\" : \"x\"}   -->\n<p>a &amp;&nbsp;b</p>\n"
                        + "<!--   /wp:paragraph   --><!-- wp:image {\"url\":\"http://example.test/a.png\"} /-->");
    }

    @Test
    void aBlockOpenAtTheEndGetsANewOpenerAndNoCloser() {
        String in = "<!-- wp:group {\"url\":\"http://127.0.0.1:8099/old/g\"} --><p>x</p>"
                + "<!-- wp:image {\"url\":\"/old/i.png\"} /--><p>http://127.0.0.1:8099/old/t</p>";
        assertThat(BaseUrlRewriter.rewrite(in, OLD, SITE))
                .isEqualTo("<!-- wp:group {\"url\":\"http://example.test/g\"} --><p>x</p>"
                        + "<!-- wp:image {\"url\":\"/i.png\"} /--><p>http://example.test/t</p>");
        String untouched = "<!-- wp:group   {\"a\":1} --><p>x</p><!-- wp:image {\"url\":\"/old/i.png\"} /-->";
        assertThat(BaseUrlRewriter.rewrite(untouched, OLD, SITE))
                .isEqualTo("<!-- wp:group   {\"a\":1} --><p>x</p><!-- wp:image {\"url\":\"/i.png\"} /-->");
    }

    @Test
    void invalidBlockAttributesAreLeft() {
        String in = "<!-- wp:image {\"url\":\"http://127.0.0.1:8099/old/a.png\",} /-->";
        assertThat(BaseUrlRewriter.rewrite(in, OLD, SITE)).isEqualTo(in);
    }

    @Test
    void rewriteUrlMovesOneAbsoluteUrl() {
        assertThat(BaseUrlRewriter.rewriteUrl("http://127.0.0.1:8099/old/wp-content/a b.png", OLD, SITE))
                .isEqualTo("http://example.test/wp-content/a%20b.png");
        assertThat(BaseUrlRewriter.rewriteUrl("http://elsewhere.test/a.png", OLD, SITE))
                .isEqualTo("http://elsewhere.test/a.png");
        assertThat(BaseUrlRewriter.rewriteUrl("/old/a.png", OLD, SITE)).isEqualTo("/old/a.png");
        assertThat(BaseUrlRewriter.rewriteUrl("http://127.0.0.1:8099/old/a.png", "", SITE))
                .isEqualTo("http://127.0.0.1:8099/old/a.png");
    }

    @Test
    void ipv6AndPercentEncodedHostsCompareAsParsed() {
        String in = "<a href=\"http://[0:0::1]:8099/old/x\">a</a><a href=\"http://%31%32%37.0.0.1:8099/old/y\">b</a>";
        assertThat(BaseUrlRewriter.rewrite(in, "http://[::1]:8099/old", SITE))
                .isEqualTo("<a href=\"http://example.test/x\">a</a>"
                        + "<a href=\"http://%31%32%37.0.0.1:8099/old/y\">b</a>");
        assertThat(BaseUrlRewriter.rewrite(in, OLD, SITE))
                .isEqualTo("<a href=\"http://[0:0::1]:8099/old/x\">a</a><a href=\"http://example.test/y\">b</a>");
    }

    /** Markup with no attribute values and no quotes holds no URL a rewrite may touch: it comes back byte for byte. */
    @Test
    void markupWithoutUrlsKeepsEveryByte() {
        Gen<String> piece = Gens.elements(
                "<!-- wp:group -->",
                "<!-- /wp:group -->",
                "<!-- wp:image /-->",
                "<!-- wp:core/x {} -->",
                "<!-- /wp:columns -->",
                "<p>",
                "</p>",
                "<script>",
                "</script>",
                "<!--",
                "-->",
                "&amp;",
                "&nbsp;",
                "&",
                "&#",
                "&#x2F;",
                " ",
                "\n",
                "http:",
                "//",
                "127.0.0.1",
                ":8099",
                "/old",
                "/",
                "(",
                ")",
                "[",
                "]",
                "a",
                "é",
                "\u00A0",
                "<",
                ">",
                "url(",
                "style",
                "{",
                "}");
        Gen<String> markup = Gens.lists(piece, 0, 60).map(list -> String.join("", list));
        Properties.check("markup without URL values keeps its bytes", 2000, markup, html -> {
            String out = BaseUrlRewriter.rewrite(html, "http://elsewhere.invalid/old", SITE);
            assertThat(out).isEqualTo(html);
        });
    }

    /** Text URLs: whatever surrounds a URL under the base is kept byte for byte, and the URL itself is replaced. */
    @Test
    void textUrlsReplaceOnlyTheirSpan() {
        Gen<String> around = Gens.elements(
                " ", "&nbsp;", "&amp;", "(", ")", ".", ",", "<b>", "</b>", "\"", "'", "]", "x", "&lt;", "\u00A0", "\n",
                "!");
        Gen<String[]> parts = Gens.lists(around, 0, 4)
                .flatMap(before -> Gens.lists(around, 0, 4)
                        .map(after -> new String[] {String.join("", before), String.join("", after)}));
        Properties.check("text URL spans", 2000, parts, p -> {
            String in = "<p>" + p[0] + " http://127.0.0.1:8099/old/x/y " + p[1] + "</p>";
            String out = BaseUrlRewriter.rewrite(in, OLD, SITE);
            assertThat(out).isEqualTo("<p>" + p[0] + " http://example.test/x/y " + p[1] + "</p>");
        });
    }
}
