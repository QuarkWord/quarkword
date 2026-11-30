package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.OptionStore;
import org.quarkword.core.SiteId;

/**
 * {@code wp_replace_insecure_home_url} and its gate (CC7, CC8; CC-G101, CC-G102, CC-G104). The expected values were
 * recorded with php on WordPress 7.1.3 (render-driver.php {@code insecure_home_url} under {@code with_options}).
 */
class InsecureHomeUrlTest {

    private static final SiteId SITE = SiteId.of(1);

    private static final String MIXED = "http://example.org/x http:\\/\\/example.org\\/y http://example.org.evil.com/"
            + " http://EXAMPLE.org/z //example.org/p https://example.org/ok http://example.org/blogger"
            + " http://example.org/blog/a http:\\/\\/example.org\\/blog\\/q";

    private static InsecureHomeUrl over(Map<String, JsonNode> values) {
        return new InsecureHomeUrl(new OptionStore() {
            @Override
            public Optional<JsonNode> find(SiteId site, String name) {
                return Optional.ofNullable(values.get(name));
            }

            @Override
            public Map<String, JsonNode> autoloaded(SiteId site) {
                return Map.of();
            }
        });
    }

    private static Map<String, JsonNode> site(String home, String siteurl, JsonNode flag) {
        Map<String, JsonNode> values = new HashMap<>();
        values.put("home", TextNode.valueOf(home));
        values.put("siteurl", TextNode.valueOf(siteurl));
        if (flag != null) {
            values.put(InsecureHomeUrl.MIGRATION_REQUIRED, flag);
        }
        return values;
    }

    @Test
    void anHttpSiteKeepsItsLinks() {
        // CC-G101
        String content = "<a href=\"http://example.org/x\">x</a>";
        assertThat(over(site("http://example.org", "http://example.org", TextNode.valueOf("1")))
                        .replace(content, SITE))
                .isEqualTo(content);
    }

    @Test
    void aMigratedSiteUpgradesEveryPrefixWithoutABoundary() {
        // CC-G102: the escaped form too, the look-alike host upgraded, other case and other hosts left alone
        assertThat(over(site("https://example.org", "https://example.org", BooleanNode.TRUE))
                        .replace(MIXED, SITE))
                .isEqualTo("https://example.org/x https:\\/\\/example.org\\/y https://example.org.evil.com/"
                        + " http://EXAMPLE.org/z //example.org/p https://example.org/ok https://example.org/blogger"
                        + " https://example.org/blog/a https:\\/\\/example.org\\/blog\\/q");
        assertThat(over(site("https://example.org", "https://example.org", TextNode.valueOf("1")))
                        .replace(
                                "<a href=\"http://example.org/x\">x</a> <img src=\"http://example.org/wp-content/a.jpg\">",
                                SITE))
                .isEqualTo(
                        "<a href=\"https://example.org/x\">x</a> <img src=\"https://example.org/wp-content/a.jpg\">");
    }

    @Test
    void aHomePathIsPartOfThePrefix() {
        // CC-G104
        assertThat(over(site("https://example.org/blog", "https://example.org/blog", TextNode.valueOf("1")))
                        .replace("http://example.org/blog/a http://example.org/other http://example.org/blogger", SITE))
                .isEqualTo("https://example.org/blog/a http://example.org/other https://example.org/blogger");
        // a stored trailing slash stays part of the prefix
        assertThat(InsecureHomeUrl.replace(MIXED, "https://example.org/blog/", "https://example.org", true))
                .isEqualTo("http://example.org/x http:\\/\\/example.org\\/y http://example.org.evil.com/"
                        + " http://EXAMPLE.org/z //example.org/p https://example.org/ok http://example.org/blogger"
                        + " https://example.org/blog/a https:\\/\\/example.org\\/blog\\/q");
        assertThat(InsecureHomeUrl.replace(MIXED, "https://example.org/", "https://example.org", true))
                .isEqualTo("https://example.org/x https:\\/\\/example.org\\/y http://example.org.evil.com/"
                        + " http://EXAMPLE.org/z //example.org/p https://example.org/ok https://example.org/blogger"
                        + " https://example.org/blog/a https:\\/\\/example.org\\/blog\\/q");
    }

    @Test
    void theEscapedPassRunsOverTheFirstPassResult() {
        assertThat(InsecureHomeUrl.replace(
                        "http:\\/\\/example.org\\/http://example.org/h",
                        "https://example.org",
                        "https://example.org",
                        true))
                .isEqualTo("https:\\/\\/example.org\\/https://example.org/h");
    }

    @Test
    void theGateFollowsWordPress() {
        // WordPress's wp_should_replace_insecure_home_url for these stored values
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org", "https://example.org", true))
                .isTrue();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org", "https://example.org", false))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org/", "https://example.org", true))
                .isTrue();
        assertThat(InsecureHomeUrl.shouldReplace("HTTPS://example.org", "https://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org", "http://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org", "https://www.example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org", "https://EXAMPLE.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org:8443", "https://example.org", true))
                .isTrue();
        assertThat(InsecureHomeUrl.shouldReplace(" https://example.org ", "https://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("//example.org", "https://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://example.org/?a=b", "https://example.org", true))
                .isTrue();
        assertThat(InsecureHomeUrl.shouldReplace("ftp://example.org", "https://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("", "https://example.org", true))
                .isFalse();
        assertThat(InsecureHomeUrl.shouldReplace("https://Example.org", "https://Example.org", true))
                .isTrue();
        // an unset flag, "0" and "" close it; any other text opens it
        assertThat(over(site("https://example.org", "https://example.org", null))
                        .replace(MIXED, SITE))
                .isEqualTo(MIXED);
        assertThat(over(site("https://example.org", "https://example.org", TextNode.valueOf("0")))
                        .replace(MIXED, SITE))
                .isEqualTo(MIXED);
        assertThat(over(site("https://example.org", "https://example.org", TextNode.valueOf("")))
                        .replace(MIXED, SITE))
                .isEqualTo(MIXED);
        assertThat(over(site("https://example.org", "https://example.org", TextNode.valueOf(" ")))
                        .replace("http://example.org/x", SITE))
                .isEqualTo("https://example.org/x");
    }
}
