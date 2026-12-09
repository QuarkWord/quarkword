package org.quarkword.persistence.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * WordPress's per-option sanitizing on write. The expected values were read from WordPress 7.1.3 run as a black box
 * (its settings route on a single site, the stored option read back); the parity run compares many more.
 */
class OptionSanitizingTest {

    @Test
    void sanitizationOutcomes() {
        assertThat(kept("blogname", "A & B <i>\"x\" 'y' &amp;"))
                .isEqualTo("A &amp; B &lt;i&gt;&quot;x&quot; &#039;y&#039; &amp;");
        assertThat(kept("date_format", "<b>F j, Y</b>")).isEqualTo("F j, Y");
        assertThat(kept("posts_per_page", 0)).isEqualTo(1);
        assertThat(kept("posts_per_page", -5)).isEqualTo(5);
        assertThat(kept("posts_per_page", -1)).isEqualTo(-1);
        assertThat(kept("start_of_week", -3)).isEqualTo(3);
        assertThat(rejected("timezone_string", "Mars/Base")).isTrue();
        assertThat(kept("timezone_string", "Europe/Paris")).isEqualTo("Europe/Paris");
        assertThat(rejected("WPLANG", "fr_FR")).isTrue();
        assertThat(rejected("admin_email", "nope")).isTrue();
        assertThat(rejected("siteurl", "ftp://x.test")).isTrue();
    }

    @Test
    void titlesAndTaglinesAreHtmlEscapedWithoutEncodingReferencesTwice() {
        assertThat(kept("blogname", "  Tom's  <b>x</b> \u00e9 &amp; &nbsp; &foo; \n"))
                .isEqualTo("  Tom&#039;s  &lt;b&gt;x&lt;/b&gt; \u00e9 &amp; &nbsp; &amp;foo; \n");
        assertThat(kept("blogdescription", "\"q\" 'a' <p>&copy;"))
                .isEqualTo("&quot;q&quot; &#039;a&#039; &lt;p&gt;&copy;");
        assertThat(kept("blogdescription", " a\tb ")).isEqualTo(" a\tb ");
    }

    @Test
    void dateAndTimeFormatsLoseTagsAsPhpStripsThem() {
        assertThat(kept("date_format", "  <b>Y</b>  m\n d ")).isEqualTo("  Y  m\n d ");
        assertThat(kept("date_format", "a<b")).isEqualTo("a");
        assertThat(kept("date_format", "<script>x</script>Y")).isEqualTo("xY");
        assertThat(kept("time_format", " <i>g</i>:i ")).isEqualTo(" g:i ");
    }

    @Test
    void identifiersAreAbsoluteIntegers() {
        assertThat(kept("start_of_week", 9)).isEqualTo(9);
        assertThat(kept("start_of_week", 0)).isEqualTo(0);
        assertThat(kept("default_category", -7)).isEqualTo(7);
        assertThat(kept("page_on_front", -2)).isEqualTo(2);
        assertThat(kept("page_for_posts", -3)).isEqualTo(3);
        assertThat(kept("site_icon", -4)).isEqualTo(4);
        assertThat(kept("start_of_week", "12")).isEqualTo(12);
        // the site logo has no sanitizing of its own
        assertThat(kept("site_logo", -5)).isEqualTo(-5);
        assertThat(kept("posts_per_page", -2)).isEqualTo(2);
        assertThat(kept("posts_per_page", -1000)).isEqualTo(1000);
        assertThat(kept("posts_per_page", 1000)).isEqualTo(1000);
    }

    @Test
    void commentAndPingStatusesCloseOnZeroOrEmpty() {
        assertThat(kept("default_comment_status", "0")).isEqualTo("closed");
        assertThat(kept("default_ping_status", "")).isEqualTo("closed");
        assertThat(kept("default_ping_status", "open")).isEqualTo("open");
        assertThat(kept("default_comment_status", "closed")).isEqualTo("closed");
    }

    @Test
    void timeZonesMustBeKnownIdentifiersExactlyAsWritten() {
        for (String zone :
                new String[] {"", "UTC", "Etc/UTC", "GMT", "EST5EDT", "US/Eastern", "Europe/Kiev", "Europe/Kyiv"}) {
            assertThat(kept("timezone_string", zone)).as(zone).isEqualTo(zone);
        }
        for (String zone : new String[] {"europe/paris", " Europe/Paris", "Europe/Paris ", "UTC+2", "SystemV/EST5"}) {
            assertThat(rejected("timezone_string", zone)).as(zone).isTrue();
        }
    }

    @Test
    void onlyAnEmptyLanguageIsKept() {
        assertThat(kept("WPLANG", "")).isEqualTo("");
        // PHP's empty("0"): kept like ""
        assertThat(kept("WPLANG", "0")).isEqualTo("0");
        assertThat(rejected("WPLANG", "en_US")).isTrue();
    }

    @Test
    void siteUrlsMustNameAnHttpAddressAndAreSanitizedAsUrls() {
        assertThat(kept("siteurl", "http://Example.test/a/")).isEqualTo("http://Example.test/a/");
        assertThat(kept("siteurl", " http://y.test ")).isEqualTo("http://y.test%20");
        assertThat(kept("siteurl", "HTTP://z.test")).isEqualTo("http://z.test");
        assertThat(kept("siteurl", "https://b.test/?q=a b&c=<d>")).isEqualTo("https://b.test/?q=a%20b&c=d");
        // a REST write's URL format adds the scheme first; the option write itself asks for one
        for (String url : new String[] {"", "/rel", "javascript:alert(1)", "ftp://x.test", "x.test", "http://\nx"}) {
            assertThat(rejected("siteurl", url)).as(url).isTrue();
        }
    }

    @Test
    void adminEmailMustBeAnAddress() {
        assertThat(kept("admin_email", "x@example.com")).isEqualTo("x@example.com");
        assertThat(kept("admin_email", "b..c@example.com")).isEqualTo("b..c@example.com");
        assertThat(rejected("admin_email", "a@b")).isTrue();
    }

    @Test
    void otherOptionsAreKeptAsGiven() {
        assertThat(kept("show_on_front", "foo")).isEqualTo("foo");
        assertThat(kept("default_post_format", "aside")).isEqualTo("aside");
        assertThat(kept("app_anything", "<b>")).isEqualTo("<b>");
    }

    /* Values recorded with PHP 8.4 on WordPress 7.1.3 (sanitize_option). */
    @Test
    void theRestOfWordPressRulesApply() {
        assertThat(kept("comments_per_page", "12abc")).isEqualTo(12);
        assertThat(kept("comments_per_page", "-5")).isEqualTo(5);
        assertThat(kept("comments_per_page", "1e3")).isEqualTo(1000);
        assertThat(kept("comments_per_page", "Tom & Jerry")).isEqualTo(0);
        assertThat(kept("fileupload_maxk", "-5")).isEqualTo(5);
        assertThat(kept("gmt_offset", "1e3")).isEqualTo("13");
        assertThat(kept("gmt_offset", "12abc")).isEqualTo("");
        assertThat(kept("permalink_structure", "<script>x</script>A & \"B\"")).isEqualTo("scriptx/scriptA%20&%20B");
        assertThat(kept("permalink_structure", "Tom & Jerry")).isEqualTo("Tom%20&%20Jerry");
        assertThat(rejected("permalink_structure", "a<b")).isTrue();
        assertThat(kept("category_base", "a<b")).isEqualTo("ab");
        assertThat(kept("blog_charset", "<script>x</script>A & \"B\"")).isEqualTo("scriptxscriptAB");
        assertThat(kept("moderation_keys", "a\n b \na\n\nc ")).isEqualTo("a\nb\nc");
        assertThat(kept("mailserver_url", "<b>a</b> & b")).isEqualTo("a &amp; b");
        assertThat(kept("admin_email", " user@example.com")).isEqualTo("user@example.com");
        assertThat(kept("new_admin_email", "x@ex.test<script>")).isEqualTo("x@ex.testscript");
        assertThat(rejected("new_admin_email", "x@ex..test")).isTrue();
    }

    @Test
    void aRoleTheSiteLacksBecomesSubscriber() {
        Predicate<String> roles = Set.of("editor", "subscriber")::contains;
        assertThat(OptionSanitizing.stored("default_role", TextNode.valueOf("nope"), roles))
                .contains(TextNode.valueOf("subscriber"));
        assertThat(OptionSanitizing.stored("default_role", TextNode.valueOf("editor"), roles))
                .contains(TextNode.valueOf("editor"));
        // a site without a subscriber role keeps any value
        assertThat(OptionSanitizing.stored("default_role", TextNode.valueOf("nope"), "editor"::equals))
                .contains(TextNode.valueOf("nope"));
    }

    @Test
    void emptyValuesThatAreNotTextAreKeptAsWordPressKeepsThem() {
        for (JsonNode empty : List.of(BooleanNode.FALSE, NullNode.getInstance())) {
            assertThat(OptionSanitizing.stored("default_ping_status", empty)).contains(empty);
            assertThat(OptionSanitizing.stored("timezone_string", empty)).contains(empty);
            assertThat(OptionSanitizing.stored("WPLANG", empty)).contains(empty);
        }
        assertThat(OptionSanitizing.stored("timezone_string", IntNode.valueOf(0)))
                .contains(IntNode.valueOf(0));
        assertThat(OptionSanitizing.stored("default_comment_status", IntNode.valueOf(0)))
                .contains(TextNode.valueOf("closed"));
    }

    /*
     * WordPress's database drops the bytes of a text that are not UTF-8 and keeps the rest ("a\xED\xA0\x80b" is
     * stored as "ab", "A & \xC3(" as "A &amp; ("); a lone surrogate stands for such bytes here.
     */
    @Test
    void invalidPartsOfATextAreDroppedAndTheRestKept() {
        assertThat(kept("blogname", "a\ud800b")).isEqualTo("ab");
        assertThat(kept("blogname", "A & \udc00(")).isEqualTo("A &amp; (");
        assertThat(kept("date_format", "a\ud800b")).isEqualTo("ab");
        assertThat(kept("blogdescription", "\ud83d\ude00\ud83d")).isEqualTo("\ud83d\ude00");
        assertThat(kept("moderation_keys", "a\udfff")).isEqualTo("a");
    }

    private static Object kept(String option, Object value) {
        Optional<JsonNode> result = OptionSanitizing.stored(option, node(value));
        assertThat(result).as("%s %s", option, value).isPresent();
        JsonNode kept = result.get();
        if (kept.isIntegralNumber() && kept.canConvertToInt()) {
            return kept.intValue();
        }
        return kept.isTextual() ? kept.textValue() : kept;
    }

    private static boolean rejected(String option, Object value) {
        return OptionSanitizing.stored(option, node(value)).isEmpty();
    }

    private static JsonNode node(Object value) {
        if (value instanceof Integer number) {
            return IntNode.valueOf(number);
        }
        return TextNode.valueOf((String) value);
    }
}
