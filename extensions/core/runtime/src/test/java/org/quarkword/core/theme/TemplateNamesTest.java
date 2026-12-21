package org.quarkword.core.theme;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** WordPress 7.1.3's template name rules: {@code validate_file} and the slug of a template list entry. */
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
}
