package org.quarkword.theme.runtime.footer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.runtime.configuration.ConfigurationException;
import org.junit.jupiter.api.Test;

/**
 * The speculation rules as WordPress prints them for a site at {@code http://example.org} (and installed under a path)
 * with pretty permalinks, the configured mode and eagerness, and the refusal of a value WordPress does not take.
 */
class SpeculationRulesTest {

    static final String H = "http://example.org";

    static String themes(String theme) {
        return H + "/wp-content/themes/" + theme;
    }

    @Test
    void defaultRule() {
        assertThat(SpeculationRules.printed(
                        H + "/",
                        H,
                        themes("qwcanvas"),
                        themes("qwcanvas"),
                        SpeculationRules.mode("auto"),
                        SpeculationRules.eagerness("auto")))
                .isEqualTo("<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\",\"where\":"
                        + "{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
                        + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\","
                        + "\"/wp-content/themes/qwcanvas/*\",\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":"
                        + "\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},"
                        + "\"eagerness\":\"conservative\"}]}\n</script>\n");
    }

    @Test
    void childThemePaths() {
        assertThat(SpeculationRules.printed(
                        H + "/", H, themes("qwcanvaskid"), themes("qwcanvas"), "prefetch", "conservative"))
                .contains("\"/wp-content/plugins/*\",\"/wp-content/themes/qwcanvaskid/*\","
                        + "\"/wp-content/themes/qwcanvas/*\",\"/*\\\\?(.+)\"]");
    }

    @Test
    void prerenderModerate() {
        assertThat(SpeculationRules.printed(
                        H + "/",
                        H,
                        themes("qwcanvas"),
                        themes("qwcanvas"),
                        SpeculationRules.mode("prerender"),
                        SpeculationRules.eagerness("moderate")))
                .isEqualTo("<script type=\"speculationrules\">\n{\"prerender\":[{\"source\":\"document\",\"where\":"
                        + "{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
                        + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\","
                        + "\"/wp-content/themes/qwcanvas/*\",\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":"
                        + "\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":{\"selector_matches\":\".no-prerender, .no-prerender a\"}},"
                        + "{\"not\":{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},"
                        + "\"eagerness\":\"moderate\"}]}\n</script>\n");
        // prerender with WordPress's default eagerness, prefetch with an eager one
        assertThat(SpeculationRules.printed(
                        H + "/",
                        H,
                        themes("qwcanvas"),
                        themes("qwcanvas"),
                        SpeculationRules.mode("prerender"),
                        SpeculationRules.eagerness("auto")))
                .startsWith("<script type=\"speculationrules\">\n{\"prerender\":[")
                .endsWith("\"eagerness\":\"conservative\"}]}\n</script>\n");
        assertThat(SpeculationRules.printed(
                        H + "/",
                        H,
                        themes("qwcanvas"),
                        themes("qwcanvas"),
                        SpeculationRules.mode("prefetch"),
                        SpeculationRules.eagerness("eager")))
                .startsWith("<script type=\"speculationrules\">\n{\"prefetch\":[")
                .endsWith("{\"not\":{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},"
                        + "\"eagerness\":\"eager\"}]}\n</script>\n");
    }

    @Test
    void immediateRefused() {
        assertThatThrownBy(() -> SpeculationRules.eagerness("immediate"))
                .isInstanceOf(ConfigurationException.class)
                .hasMessage("quarkword.theme.speculation.eagerness must be auto, conservative, moderate or eager, not"
                        + " immediate");
        assertThatThrownBy(() -> SpeculationRules.mode("immediate"))
                .isInstanceOf(ConfigurationException.class)
                .hasMessage("quarkword.theme.speculation.mode must be auto, prefetch or prerender, not immediate");
        assertThatThrownBy(() -> SpeculationRules.eagerness("Moderate")).isInstanceOf(ConfigurationException.class);
    }

    @Test
    void pathsOfASiteUnderAPath() {
        // the characters URL patterns read specially are escaped; a path holding a colon is wrapped in braces
        String colon = H + "/a:b";
        assertThat(SpeculationRules.printed(
                        colon + "/",
                        colon,
                        colon + "/wp-content/themes/qwcanvas",
                        colon + "/wp-content/themes/qwcanvas",
                        "prefetch",
                        "conservative"))
                .contains("{\"href_matches\":\"{/a\\\\:b}/*\"},{\"not\":{\"href_matches\":[\"{/a\\\\:b}/wp-*.php\","
                        + "\"{/a\\\\:b}/wp-admin/*\",\"{/a\\\\:b/wp-content/uploads}/*\",\"{/a\\\\:b/wp-content}/*\","
                        + "\"{/a\\\\:b/wp-content/plugins}/*\",\"{/a\\\\:b/wp-content/themes/qwcanvas}/*\","
                        + "\"{/a\\\\:b}/*\\\\?(.+)\"]}}");
        String star = H + "/a*b";
        assertThat(SpeculationRules.printed(
                        star + "/",
                        star,
                        star + "/wp-content/themes/qwcanvas",
                        star + "/wp-content/themes/qwcanvas",
                        "prefetch",
                        "conservative"))
                .contains("\"/a\\\\*b/wp-*.php\",\"/a\\\\*b/wp-admin/*\",\"/a\\\\*b/wp-content/uploads/*\"");
        String all = H + "/p!$&'()*+,;=:@[]^_`{|}~.-\"<>\\x";
        assertThat(SpeculationRules.printed(
                        all + "/",
                        all,
                        all + "/wp-content/themes/qwcanvas",
                        all + "/wp-content/themes/qwcanvas",
                        "prefetch",
                        "conservative"))
                .contains(
                        "\"{/p!$&'\\\\(\\\\)\\\\*\\\\+,;=\\\\:@[]^_`\\\\{|\\\\}~.-\\\"\\u003C\\u003E\\\\\\\\x}/wp-*.php\"");
        // a path whose URL holds a query stops at it: the file paths are all that path, listed once
        String query = H + "/a/b?q";
        assertThat(SpeculationRules.printed(
                        query + "/",
                        query,
                        query + "/wp-content/themes/qwcanvas",
                        query + "/wp-content/themes/qwcanvas",
                        "prefetch",
                        "conservative"))
                .contains("[\"/a/b/wp-*.php\",\"/a/b/wp-admin/*\",\"/a/b/*\",\"/a/b/*\\\\?(.+)\"]");
        String other = H + "/\u00e9";
        assertThat(SpeculationRules.printed(
                        other + "/",
                        other,
                        other + "/wp-content/themes/qwcanvas",
                        other + "/wp-content/themes/qwcanvas",
                        "prefetch",
                        "conservative"))
                .contains("{\"href_matches\":\"/\\u00e9/*\"}");
    }
}
