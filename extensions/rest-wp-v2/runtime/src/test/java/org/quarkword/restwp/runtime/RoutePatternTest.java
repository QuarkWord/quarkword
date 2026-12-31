package org.quarkword.restwp.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RoutePatternTest {

    @Test
    void parsesWordPressGroupsAndMatchesCaseInsensitively() {
        RoutePattern item = RoutePattern.parse("wp/v2", "/categories/(?P<id>[\\d]+)");
        assertThat(item.key()).isEqualTo("/wp/v2/categories/(?P<id>[\\d]+)");
        assertThat(item.template()).isEqualTo("/wp/v2/categories/{id}");
        assertThat(item.match("/WP/V2/Categories/12")).contains(Map.of("id", "12"));
        assertThat(item.match("/wp/v2/categories/x")).isEmpty();
        RoutePattern word = RoutePattern.parse("wp/v2", "/types/(?P<type>[\\w-]+)");
        assertThat(word.match("/wp/v2/types/wp-block_x")).contains(Map.of("type", "wp-block_x"));
        assertThat(word.match("/wp/v2/types/a/b")).isEmpty();
        assertThat(word.match("/wp/v2/types/caf" + new String(Character.toChars(0xE9))))
                .isEmpty();
        assertThatThrownBy(() -> RoutePattern.parse("wp/v2", "/x/(?P<id>.+)"))
                .hasMessage("unsupported route pattern: /x/(?P<id>.+)");
    }

    @Test
    void keysJoinNamespaceAndPatternAsWordPressDoes() {
        assertThat(RoutePattern.parse("", "/").key()).isEqualTo("/");
        assertThat(RoutePattern.parse("wp/v2", "").key()).isEqualTo("/wp/v2");
        assertThat(RoutePattern.parse("/qw-test/v1/", "items/").key()).isEqualTo("/qw-test/v1/items");
        assertThat(RoutePattern.parse("wp/v2", "/users/me").match("/wp/v2/users/me"))
                .contains(Map.of());
    }

    @Test
    void literalsFoldOnlyAsciiCase() {
        RoutePattern settings = RoutePattern.parse("wp/v2", "/settings");
        assertThat(settings.match("/WP/V2/SETTINGS")).isPresent();
        // U+017F LATIN SMALL LETTER LONG S upper-cases to 'S' in Java, never in a route expression
        assertThat(settings.match("/wp/v2/" + new String(Character.toChars(0x17F)) + "ettings"))
                .isEmpty();
        // U+212A KELVIN SIGN lower-cases to 'k'
        RoutePattern kind = RoutePattern.parse("wp/v2", "/kind");
        assertThat(kind.match("/wp/v2/" + new String(Character.toChars(0x212A)) + "ind"))
                .isEmpty();
        RoutePattern digits = RoutePattern.parse("wp/v2", "/posts/(?P<id>[\\d]+)");
        // ARABIC-INDIC DIGIT ONE is a digit to Java, not to [\d]
        assertThat(digits.match("/wp/v2/posts/" + new String(Character.toChars(0x661))))
                .isEmpty();
    }

    @Test
    void theWholePathMustMatchExceptOneFinalLineFeed() {
        RoutePattern types = RoutePattern.parse("wp/v2", "/types");
        assertThat(types.match("/wp/v2/types/x")).isEmpty();
        assertThat(types.match("x/wp/v2/types")).isEmpty();
        assertThat(types.match("/wp/v2/type")).isEmpty();
        // as PCRE's $ without the D modifier
        assertThat(types.match("/wp/v2/types\n")).isPresent();
        assertThat(types.match("/wp/v2/types\n\n")).isEmpty();
        RoutePattern item = RoutePattern.parse("wp/v2", "/posts/(?P<id>[\\d]+)");
        assertThat(item.match("/wp/v2/posts/5\n")).contains(Map.of("id", "5"));
        assertThat(item.match("/wp/v2/posts/")).isEmpty();
    }

    @Test
    void groupsGiveBackCharactersForTheRestOfThePattern() {
        RoutePattern suffix = RoutePattern.parse("x", "/(?P<a>[\\w-]+)-end");
        assertThat(suffix.match("/x/a-b-end")).contains(Map.of("a", "a-b"));
        assertThat(suffix.match("/x/-end")).isEmpty();
        RoutePattern nested = RoutePattern.parse("wp/v2", "/posts/(?P<parent>[\\d]+)/revisions/(?P<id>[\\d]+)");
        assertThat(nested.template()).isEqualTo("/wp/v2/posts/{parent}/revisions/{id}");
        assertThat(nested.match("/wp/v2/posts/3/revisions/41")).contains(Map.of("parent", "3", "id", "41"));
        assertThat(nested.match("/wp/v2/posts/3/revisions/41").orElseThrow().keySet())
                .containsExactly("parent", "id");
    }

    @Test
    void twoGroupsInOneSegmentAreRefusedAsTheirMatchingCouldBeQuadratic() {
        for (String pattern : new String[] {
            "/(?P<a>[\\w-]+)-(?P<b>[\\d]+)/end", "/x/(?P<a>[\\d]+)(?P<b>[\\d]+)", "/(?P<a>[\\w-]+)_v(?P<b>[\\w-]+)"
        }) {
            assertThatThrownBy(() -> RoutePattern.parse("x", pattern))
                    .as(pattern)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("unsupported route pattern: " + pattern
                            + " (two groups in one path segment could make matching take quadratic time)");
        }
        // one group per segment, as every WordPress route has
        assertThat(RoutePattern.parse("x", "/(?P<a>[\\w-]+)/v/(?P<b>[\\d]+)").template())
                .isEqualTo("/x/{a}/v/{b}");
    }

    @Test
    void everyOtherExpressionIsRefused() {
        for (String pattern : new String[] {
            "/x/(?P<id>[\\d]*)",
            "/x/(?P<id>[a-z]+)",
            "/x/(?P<id>[\\d]+",
            "/x/(\\d+)",
            "/x.y",
            "/x?",
            "/x/(?P<1d>[\\d]+)",
            "/x/(?P<id>[\\d]+)/(?P<id>[\\d]+)",
            "/x|y",
            "/x/[\\d]+",
            "/x/(?P<>[\\d]+)",
            "/x y"
        }) {
            assertThatThrownBy(() -> RoutePattern.parse("wp/v2", pattern))
                    .as(pattern)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("unsupported route pattern: " + pattern);
        }
    }

    /** WordPress's route key of {@code /wp/v2/themes/{stylesheet}}, as its index prints it. */
    static final String STYLESHEET = "/themes/(?P<stylesheet>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)";

    @Test
    void blockTypeNamespaces() {
        RoutePattern namespace = RoutePattern.parse("wp/v2", "/block-types/(?P<namespace>[a-zA-Z0-9_-]+)");
        assertThat(namespace.key()).isEqualTo("/wp/v2/block-types/(?P<namespace>[a-zA-Z0-9_-]+)");
        assertThat(namespace.template()).isEqualTo("/wp/v2/block-types/{namespace}");
        assertThat(namespace.match("/wp/v2/block-types/core")).contains(Map.of("namespace", "core"));
        assertThat(namespace.match("/wp/v2/block-types/My_ns-2")).contains(Map.of("namespace", "My_ns-2"));
        assertThat(namespace.match("/wp/v2/block-types/a/b")).isEmpty();
        assertThat(namespace.match("/wp/v2/block-types/a.b")).isEmpty();
        assertThat(namespace.match("/wp/v2/block-types/")).isEmpty();
        RoutePattern item =
                RoutePattern.parse("wp/v2", "/block-types/(?P<namespace>[a-zA-Z0-9_-]+)/(?P<name>[a-zA-Z0-9_-]+)");
        assertThat(item.match("/wp/v2/block-types/core/paragraph"))
                .contains(Map.of("namespace", "core", "name", "paragraph"));
        assertThat(item.match("/wp/v2/block-types/core/paragraph").orElseThrow().keySet())
                .containsExactly("namespace", "name");
    }

    @Test
    void twoSegmentNames() {
        RoutePattern renderer = RoutePattern.parse("wp/v2", "/block-renderer/(?P<name>[a-z0-9-]+/[a-z0-9-]+)");
        assertThat(renderer.key()).isEqualTo("/wp/v2/block-renderer/(?P<name>[a-z0-9-]+/[a-z0-9-]+)");
        assertThat(renderer.template()).isEqualTo("/wp/v2/block-renderer/{name}");
        assertThat(renderer.match("/wp/v2/block-renderer/core/archives")).contains(Map.of("name", "core/archives"));
        // the route expressions are case-insensitive, their classes included
        assertThat(renderer.match("/wp/v2/block-renderer/Core/Archives")).contains(Map.of("name", "Core/Archives"));
        assertThat(renderer.match("/wp/v2/block-renderer/qw-it/notice-2")).contains(Map.of("name", "qw-it/notice-2"));
        assertThat(renderer.match("/wp/v2/block-renderer/core/archives\n")).contains(Map.of("name", "core/archives"));
        for (String name : new String[] {"core", "core/a/b", "core/a_b", "/core/", "core/", "/core", "core//a"}) {
            assertThat(renderer.match("/wp/v2/block-renderer/" + name)).as(name).isEmpty();
        }
        RoutePattern below = RoutePattern.parse("x", "/(?P<name>[a-z0-9-]+/[a-z0-9-]+)/end");
        assertThat(below.template()).isEqualTo("/x/{name}/end");
        assertThat(below.match("/x/a/b/end")).contains(Map.of("name", "a/b"));
        assertThat(below.match("/x/a/end")).isEmpty();
        assertThat(below.match("/x/a/b/c/end")).isEmpty();
    }

    @Test
    void stylesheets() {
        RoutePattern theme = RoutePattern.parse("wp/v2", STYLESHEET);
        assertThat(theme.key()).isEqualTo("/wp/v2" + STYLESHEET);
        assertThat(theme.template()).isEqualTo("/wp/v2/themes/{stylesheet}");
        assertThat(theme.match("/wp/v2/themes/quarkword")).contains(Map.of("stylesheet", "quarkword"));
        assertThat(theme.match("/wp/v2/themes/parent/child")).contains(Map.of("stylesheet", "parent/child"));
        String other = "a b.%20_" + new String(Character.toChars(0xE9)) + "\\";
        assertThat(theme.match("/wp/v2/themes/" + other)).contains(Map.of("stylesheet", other));
        // a final line feed is a character of the group, which the greedy class takes before the end matches
        assertThat(theme.match("/wp/v2/themes/quarkword\n")).contains(Map.of("stylesheet", "quarkword\n"));
        for (String stylesheet :
                new String[] {"a/b/c", "a:b", "a*b", "a<b", "a>b", "a?b", "a\"b", "a|b", "", "a/", "/a", "a//b", "a/b:c"
                }) {
            assertThat(theme.match("/wp/v2/themes/" + stylesheet))
                    .as(stylesheet)
                    .isEmpty();
        }
        RoutePattern below =
                RoutePattern.parse("x", "/s/(?P<stylesheet>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)/v");
        assertThat(below.match("/x/s/a/v")).contains(Map.of("stylesheet", "a"));
        assertThat(below.match("/x/s/a/b/v")).contains(Map.of("stylesheet", "a/b"));
        assertThat(below.match("/x/s/a/b/c/v")).isEmpty();
        assertThat(below.match("/x/s/v")).isEmpty();
    }

    @Test
    void groupsOverSeveralSegmentsFillTheirSegments() {
        for (String pattern : new String[] {
            "/x/a(?P<name>[a-z0-9-]+/[a-z0-9-]+)",
            "/x/(?P<name>[a-z0-9-]+/[a-z0-9-]+)b",
            "/x/(?P<s>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)-v",
            "/x/(?P<s>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)/(?P<t>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)"
        }) {
            assertThatThrownBy(() -> RoutePattern.parse("wp/v2", pattern))
                    .as(pattern)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("unsupported route pattern: " + pattern);
        }
    }

    @Test
    void longSegmentsStayLinear() {
        String run = "a".repeat(2000);
        RoutePattern renderer = RoutePattern.parse("wp/v2", "/block-renderer/(?P<name>[a-z0-9-]+/[a-z0-9-]+)");
        RoutePattern theme = RoutePattern.parse("wp/v2", STYLESHEET);
        RoutePattern namespace = RoutePattern.parse("wp/v2", "/block-types/(?P<namespace>[a-zA-Z0-9_-]+)");
        String[][] cases = {
            {"/wp/v2/block-renderer/" + run + "/" + run, "renderer"},
            {"/wp/v2/block-renderer/" + run + "/" + run + "/" + run, "renderer"},
            {"/wp/v2/block-renderer/" + run + "_", "renderer"},
            {"/wp/v2/themes/" + run + "/" + run, "theme"},
            {"/wp/v2/themes/" + run + "/" + run + "/" + run, "theme"},
            {"/wp/v2/themes/" + run + ":", "theme"},
            {"/wp/v2/block-types/" + run, "namespace"},
            {"/wp/v2/block-types/" + run + ".", "namespace"}
        };
        for (String[] path : cases) {
            RoutePattern pattern = switch (path[1]) {
                case "renderer" -> renderer;
                case "theme" -> theme;
                default -> namespace;
            };
            long[] examined = new long[1];
            pattern.match(path[0], examined);
            // a bound on the characters looked at, not on wall time (which this host's load makes unreliable)
            assertThat(examined[0]).as(path[0]).isLessThanOrEqualTo(3L * path[0].length());
        }
    }

    @Test
    void matchingIsLinearInThePath() {
        int n = 1_000_000;
        RoutePattern suffix = RoutePattern.parse("x", "/(?P<a>[\\w-]+)-end");
        String run = "-".repeat(n);
        String matching = "/x/" + run + "-end";
        long[] examined = new long[1];
        assertThat(suffix.match(matching, examined)).contains(Map.of("a", run));
        assertThat(examined[0]).isLessThanOrEqualTo(3L * matching.length());
        String failing = "/x/" + run;
        long[] failed = new long[1];
        assertThat(suffix.match(failing, failed)).isEmpty();
        assertThat(failed[0]).isLessThanOrEqualTo(3L * failing.length());
        RoutePattern digits = RoutePattern.parse("x", "/(?P<a>[\\d]+)");
        String lineFeeds = "/x/" + "1".repeat(n) + "\n\n";
        long[] digitsExamined = new long[1];
        assertThat(digits.match(lineFeeds, digitsExamined)).isEmpty();
        assertThat(digitsExamined[0]).isLessThanOrEqualTo(3L * lineFeeds.length());
        String id = "1".repeat(n);
        assertThat(digits.match("/x/" + id + "\n")).contains(Map.of("a", id));
    }

    @Test
    void globalStylesIdsTakeAnyNumberOfSegments() {
        RoutePattern item = RoutePattern.parse("wp/v2", "/global-styles/(?P<id>[\\/\\d+]+)");
        assertThat(item.key()).isEqualTo("/wp/v2/global-styles/(?P<id>[\\/\\d+]+)");
        assertThat(item.template()).isEqualTo("/wp/v2/global-styles/{id}");
        // WordPress matches these and refuses them as no integer afterwards
        for (String id : new String[] {"32", "032", "32/", "1+32", "7/32", "//32", "+", "/"}) {
            assertThat(item.match("/wp/v2/global-styles/" + id)).as(id).contains(Map.of("id", id));
        }
        assertThat(item.match("/wp/v2/global-styles/32\n")).contains(Map.of("id", "32"));
        for (String id : new String[] {"", "abc", "3a", "5/revisions", "themes/qwrest", "3 2", "3%2B2", "\u0663"}) {
            assertThat(item.match("/wp/v2/global-styles/" + id)).as(id).isEmpty();
        }
        assertThat(item.match("/wp/v2/global-styles")).isEmpty();
    }

    @Test
    void variationsStylesheetsTakeAnyNumberOfSegments() {
        RoutePattern variations = RoutePattern.parse(
                "wp/v2", "/global-styles/themes/(?P<stylesheet>[\\/\\s%\\w\\.\\(\\)\\[\\]\\@_\\-]+)/variations");
        assertThat(variations.template()).isEqualTo("/wp/v2/global-styles/themes/{stylesheet}/variations");
        for (String stylesheet : new String[] {
            "qwrest", "a/b", "a/b/c", "a%20b(c)[d]@e.f", "a b\tc", "a_b-c", "/", "a//b", "%71wrest", "qwrest%zz"
        }) {
            assertThat(variations.match("/wp/v2/global-styles/themes/" + stylesheet + "/variations"))
                    .as(stylesheet)
                    .contains(Map.of("stylesheet", stylesheet));
        }
        assertThat(variations.match("/WP/V2/Global-Styles/Themes/qwrest/VARIATIONS"))
                .contains(Map.of("stylesheet", "qwrest"));
        assertThat(variations.match("/wp/v2/global-styles/themes/qwrest/variations\n"))
                .contains(Map.of("stylesheet", "qwrest"));
        for (String stylesheet :
                new String[] {"", "a:b", "a*b", "a<b", "a?b", "a\"b", "a|b", "a+b", "caf\u00e9", "a~b"}) {
            assertThat(variations.match("/wp/v2/global-styles/themes/" + stylesheet + "/variations"))
                    .as(stylesheet)
                    .isEmpty();
        }
        assertThat(variations.match("/wp/v2/global-styles/themes/qwrest")).isEmpty();
        assertThat(variations.match("/wp/v2/global-styles/themes/qwrest/variations/x"))
                .isEmpty();
    }

    @Test
    void aPatternHoldsOneGroupOfVaryingWidth() {
        for (String pattern : new String[] {
            "/x/(?P<a>[\\/\\d+]+)/(?P<b>[\\/\\d+]+)",
            "/x/(?P<a>[\\/\\d+]+)/(?P<s>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)",
            "/x/a(?P<a>[\\/\\d+]+)",
            "/x/(?P<a>[\\/\\d+]+)b"
        }) {
            assertThatThrownBy(() -> RoutePattern.parse("wp/v2", pattern))
                    .as(pattern)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        RoutePattern withPair = RoutePattern.parse("x", "/(?P<n>[a-z0-9-]+/[a-z0-9-]+)/(?P<id>[\\/\\d+]+)");
        assertThat(withPair.match("/x/a/b/1/2")).contains(Map.of("n", "a/b", "id", "1/2"));
        assertThat(withPair.match("/x/a/b")).isEmpty();
    }

    @Test
    void groupsOfAnyWidthStayLinear() {
        int n = 200_000;
        RoutePattern item = RoutePattern.parse("wp/v2", "/global-styles/(?P<id>[\\/\\d+]+)");
        RoutePattern variations = RoutePattern.parse(
                "wp/v2", "/global-styles/themes/(?P<stylesheet>[\\/\\s%\\w\\.\\(\\)\\[\\]\\@_\\-]+)/variations");
        String[] paths = {
            "/wp/v2/global-styles/" + "1/".repeat(n),
            "/wp/v2/global-styles/" + "/".repeat(n) + "a",
            "/wp/v2/global-styles/themes/" + "a/".repeat(n) + "variations",
            "/wp/v2/global-styles/themes/" + "a/".repeat(n) + "variation",
            "/wp/v2/global-styles/themes/" + "/".repeat(n) + "variations"
        };
        for (String path : paths) {
            long[] examined = new long[1];
            (path.contains("themes") ? variations : item).match(path, examined);
            assertThat(examined[0]).as(path.substring(0, 40)).isLessThanOrEqualTo(3L * path.length());
        }
    }

    @Test
    void templateIdsTakeAThemeNameThenTheirLastPart() {
        String group = "(?P<id>([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)";
        RoutePattern item = RoutePattern.parse("wp/v2", "/templates/" + group);
        assertThat(item.key()).isEqualTo("/wp/v2/templates/" + group);
        assertThat(item.template()).isEqualTo("/wp/v2/templates/{id}");
        // the ids WordPress's item route takes (php run of the route with these paths)
        for (String id : new String[] {
            "qwrest//single",
            "qwrest/single",
            "qwrest",
            "qwrest/",
            "qw",
            "qwrest//%2e%2e/x",
            "../templates//index",
            "qwrest//a%00b",
            "qwrest//header",
            "a//b//c",
            "qwrest/a+b",
            "a+b//single",
            "qwrest%2f%2fsingle",
            "qwrest/%2fsingle",
            "qwrest//single//x",
            "qwrest/x/single",
            "qw.rest//single",
            "qwrest//%01",
            "lookup",
            "qwrest//%",
            "qwrest//%zz",
            "qwrest//%e2%82%ac",
            "qwrest///single",
            "x" + "/".repeat(2000) + "y",
            "qwrest//" + "a/".repeat(1000) + "b",
            "qwrest//" + "a".repeat(3000),
            "qwrest\n//single",
            "qw\u0000rest//single"
        }) {
            assertThat(item.match("/wp/v2/templates/" + id)).as(id).contains(Map.of("id", id));
        }
        // like the expression's $, the end matches before one final line feed, which the id never ends with
        assertThat(item.match("/wp/v2/templates/qwrest//single\n")).contains(Map.of("id", "qwrest//single"));
        // and the ids it does not take: a name ending in another character, an empty theme name, a refused character
        for (String id : new String[] {
            "q",
            "qwrest//../../etc/passwd",
            "//single",
            "/qwrest//single",
            "qwrest//a b",
            "qwrest:x//single",
            "qwrest//sin.gle",
            "qwrest//caf\u00e9",
            "qwrest//single ",
            "qwrest//a\u0000b",
            "qwrest//a\u0001b",
            "qwrest//single\n\n",
            "qwrest//sin\ngle",
            "qwrest//single\t",
            "qwrest//single\r",
            "",
            "qw|rest//x"
        }) {
            assertThat(item.match("/wp/v2/templates/" + id)).as(id).isEmpty();
        }
        // a literal after the id: the id takes every segment but the last
        RoutePattern revisions =
                RoutePattern.parse("wp/v2", "/templates/" + group.replace("<id>", "<parent>") + "/revisions");
        assertThat(revisions.match("/wp/v2/templates/qwrest//single/revisions"))
                .contains(Map.of("parent", "qwrest//single"));
        assertThat(revisions.match("/wp/v2/templates/a.b./revisions")).isEmpty();
        long[] examined = new long[1];
        String longest = "/wp/v2/templates/" + "a/".repeat(200_000) + ".";
        assertThat(item.match(longest, examined)).isEmpty();
        assertThat(examined[0]).isLessThanOrEqualTo(4L * longest.length());
    }
}
