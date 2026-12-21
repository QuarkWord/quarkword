package org.quarkword.core.theme;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.TemplateNames.DefaultTemplateType;
import org.quarkword.core.theme.TemplateNames.TemplatePartArea;

/**
 * WordPress 7.1.3's template name rules: {@code validate_file}, the slug of a template list entry, and the default
 * template types and template part areas.
 */
class TemplateNamesTest {

    @Test
    void validateFileAsWordPress() {
        // the values of WordPress's validate_file from its php run
        Object[][] validate = {
            {"", 0},
            {"header", 0},
            {"../header", 1},
            {"../", 1},
            {"a/../b", 1},
            {"header/..", 0},
            {"header/../", 0},
            {"..header", 0},
            {"header..", 0},
            {"c:header", 2},
            {"C:x", 2},
            {"a\\..\\b", 1},
            {"..\\x", 1},
            {"x/..", 0},
            {"../a/../b", 1},
            {"./x", 0},
            {"/abs", 0},
            {"a:b", 2},
            {"a..//", 0},
            {"x//../", 0},
            {"php://x", 0},
            {"../..", 1},
            {"..../", 0},
            {"....//", 0},
            {"a/..\\\\", 0},
            {"\\\\\\\\..\\\\", 0},
            {":x", 0},
            {"x:", 2},
            {".../", 0},
            {"a/.../b", 1},
            {"a\u0000../b", 1},
            {"a..\\\\", 0},
            // wp_normalize_path keeps a leading pair of slashes, and a pair after a line feed
            {"//:x", 0},
            {"///:x", 0},
            {"\\\\:x", 0},
            {"a//:x", 0},
            {"\n//../x", 1},
            {"x\n//..//", 0},
            {"//../x", 1},
            {"/:x", 2},
            {"\\\\\\\\..", 0},
            {"a///..//", 0}
        };
        for (Object[] row : validate) {
            assertThat(TemplateNames.validateFile((String) row[0]))
                    .as("validate_file %s", row[0])
                    .isEqualTo(row[1]);
        }
    }

    @Test
    void slugOfAListEntryAsWordPress() {
        // the slugs WordPress asks the block templates for, entry by entry
        String[][] slugs = {
            {"page-templates/classic-tpl.php", "page-templates/classic-tpl"},
            {"templates/index.html", "templates/index"},
            {"page-other.php", "page-other"},
            {"page-\u65e5\u672c.php", "page-\u65e5\u672c"},
            {"page-%e6%97%a5%e6%9c%ac.php", "page-%e6%97%a5%e6%9c%ac"},
            {"page-no-title", "page-no-title"},
            {"tpl-posts.PHP", "tpl-posts.PHP"},
            {"tpl-posts.HTML", "tpl-posts.HTML"},
            {"tpl-posts.php.html", "tpl-posts.php"},
            {"tpl-posts.html.php", "tpl-posts.html"},
            {"tpl-posts.phpx", "tpl-posts.phpx"},
            {"tpl-posts.", "tpl-posts."},
            {"sub/x.htm", "sub/x.htm"},
            {".php", ""},
            {".php\n", "\n"},
            {"tpl-posts.php\n", "tpl-posts\n"},
            {"tpl-posts.html\n", "tpl-posts\n"},
            // only before one final line feed
            {"tpl-posts.php\n\n", "tpl-posts.php\n\n"}
        };
        for (String[] row : slugs) {
            assertThat(TemplateNames.slugOf(row[0])).as("slug of %s", row[0]).isEqualTo(row[1]);
        }
        assertThat(TemplateNames.slugOf(null)).isEmpty();
    }

    @Test
    void defaultTemplateTypesAsWordPress() {
        // WordPress's default template types in its order: the sixteen types, then one per post format
        assertThat(TemplateNames.defaultTypes().keySet())
                .containsExactly(
                        "index",
                        "home",
                        "front-page",
                        "singular",
                        "single",
                        "page",
                        "archive",
                        "author",
                        "category",
                        "taxonomy",
                        "date",
                        "tag",
                        "attachment",
                        "search",
                        "privacy-policy",
                        "404",
                        "taxonomy-post_format-post-format-standard",
                        "taxonomy-post_format-post-format-aside",
                        "taxonomy-post_format-post-format-chat",
                        "taxonomy-post_format-post-format-gallery",
                        "taxonomy-post_format-post-format-link",
                        "taxonomy-post_format-post-format-image",
                        "taxonomy-post_format-post-format-quote",
                        "taxonomy-post_format-post-format-status",
                        "taxonomy-post_format-post-format-video",
                        "taxonomy-post_format-post-format-audio");
        // the titles WordPress gives the theme files of these slugs
        assertThat(TemplateNames.defaultTypes().get("index").title()).isEqualTo("Index");
        assertThat(TemplateNames.defaultTypes().get("single").title()).isEqualTo("Single Posts");
        assertThat(TemplateNames.defaultTypes().get("page").title()).isEqualTo("Pages");
        assertThat(TemplateNames.defaultTypes().get("archive").title()).isEqualTo("All Archives");
        assertThat(TemplateNames.defaultTypes().get("404").title()).isEqualTo("Page: 404");
        assertThat(TemplateNames.defaultTypes().get("taxonomy-post_format-post-format-aside"))
                .isEqualTo(new DefaultTemplateType(
                        "taxonomy-post_format-post-format-aside",
                        "Post Format: Aside",
                        "Displays the Aside post format archive."));
        assertThat(TemplateNames.defaultTypes().get("custom")).isNull();
    }

    @Test
    void defaultTemplatePartAreasAsWordPress() {
        List<TemplatePartArea> areas = TemplateNames.defaultPartAreas();
        assertThat(areas)
                .extracting(
                        TemplatePartArea::area,
                        TemplatePartArea::label,
                        TemplatePartArea::icon,
                        TemplatePartArea::areaTag)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("uncategorized", "General", "layout", "div"),
                        org.assertj.core.groups.Tuple.tuple("header", "Header", "header", "header"),
                        org.assertj.core.groups.Tuple.tuple("footer", "Footer", "footer", "footer"),
                        org.assertj.core.groups.Tuple.tuple(
                                "navigation-overlay", "Navigation Overlay", "navigation-overlay", "div"));
        assertThat(areas.get(0).description())
                .isEqualTo("General templates often perform a specific role like displaying post content, and are not"
                        + " tied to any particular area.");
    }
}
