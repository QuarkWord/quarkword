package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PageNormalizerTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final String H = "http://example.org";

    // The global styles, block style variation and font faces elements, compared, and the open-gap elements, as
    // WordPress 7.1.3 prints them on the default theme's pages at style budget 0 (openings and closings as printed; the
    // text inside is the test's own).
    static final String GLOBAL_STYLES = "<style id=\"global-styles-inline-css\">\n:root{--a:1}\n</style>";
    static final String VARIATION_STYLES =
            "<style id=\"block-style-variation-styles-inline-css\">\n.is-style-x--1{color:red}\n</style>";
    static final String FONTS = "<style class=\"wp-fonts-local\">\n@font-face{font-family:Own}\n</style>";
    static final String IMPORT_MAP = "<script id=\"wp-importmap\" type=\"importmap\">\n{\"imports\":{}}\n</script>";
    static final String MODULE_PRELOAD = "<link rel=\"modulepreload\" href=\"" + H
            + "/wp-includes/js/dist/script-modules/interactivity/index.min.js?ver=efaa5193bbad9c60ffd1\""
            + " id=\"@wordpress/interactivity-js-modulepreload\" fetchpriority=\"low\">";
    static final String MODULE = "<script data-wp-router-options=\"{&quot;loadOnClientNavigation&quot;:true}\""
            + " fetchpriority=\"low\" id=\"@wordpress/block-library/navigation/view-js-module\" src=\"" + H
            + "/wp-includes/js/dist/script-modules/block-library/navigation/view.min.js?ver=1bf28ded04f9f188bdcb\""
            + " type=\"module\"></script>";
    static final String PLAIN_MODULE =
            "<script id=\"qw-own-module-js-module\" src=\"" + H + "/qw-own-module.js?ver=1\" type=\"module\"></script>";
    static final String MODULE_DATA =
            "<script id=\"wp-script-module-data-qw-own-module\" type=\"application/json\">\n{\"x\":1}\n</script>";
    static final String COMMENT_REPLY = "<script async data-wp-strategy=\"async\" fetchpriority=\"low\""
            + " id=\"comment-reply-js\" src=\"" + H + "/wp-includes/js/comment-reply.min.js?ver=7.1.3\"></script>";
    static final String SCRIPT = "<script id=\"qw-own-js\" src=\"" + H + "/qw-own.js?ver=1\"></script>";
    static final String EXTRA = "<script id=\"qw-own-js-extra\">\nvar qwOwn = {\"a\":\"b\"};\n"
            + "//# sourceURL=qw-own-js-extra\n</script>";
    static final String BEFORE =
            "<script id=\"qw-own-js-before\">\nvar qwBefore = 1;\n" + "//# sourceURL=qw-own-js-before\n</script>";
    static final String AFTER =
            "<script id=\"qw-own-js-after\">\nvar qwAfter = 1;\n" + "//# sourceURL=qw-own-js-after\n</script>";

    static final String REST_LINK = "<link rel=\"https://api.w.org/\" href=\"" + H + "/wp-json/\" />";
    static final String SPECULATION = "<script type=\"speculationrules\">\n{\"prefetch\":[]}\n</script>";
    static final String SUPPORTS = "<style id=\"core-block-supports-inline-css\">\n.a{b:c}\n</style>";
    static final String STYLESHEET = "<link rel='stylesheet' id='own-style-css' href='" + H
            + "/wp-content/themes/own/style.css?ver=1' media='all' />";

    @Test
    void removesOnlyTheOpenGapElements() {
        // each element, as printed, goes with the one line feed after it
        for (String gap : List.of(
                IMPORT_MAP,
                MODULE_PRELOAD,
                MODULE,
                PLAIN_MODULE,
                MODULE_DATA,
                COMMENT_REPLY,
                SCRIPT,
                EXTRA,
                BEFORE,
                AFTER)) {
            assertThat(PageNormalizer.withoutOpenGaps("<head>\n" + gap + "\n<meta x>\n"))
                    .as(gap)
                    .isEqualTo("<head>\n<meta x>\n");
            // only one line feed, and none when the text ends with the element
            assertThat(PageNormalizer.withoutOpenGaps("a\n" + gap + "\n\nb"))
                    .as(gap)
                    .isEqualTo("a\n\nb");
            assertThat(PageNormalizer.withoutOpenGaps("a\n" + gap)).as(gap).isEqualTo("a\n");
        }

        // the head of the default theme's front page, in its order: the import map follows the REST link on its line
        String head = "<link rel='stylesheet' id='wp-block-library-css' href='x' media='all' />\n"
                + GLOBAL_STYLES + "\n" + SUPPORTS + "\n" + STYLESHEET + "\n"
                + REST_LINK + IMPORT_MAP + "\n" + MODULE_PRELOAD + "\n" + FONTS + "\n"
                + "<link rel=\"icon\" href=\"" + H + "/i.png\" sizes=\"32x32\" />\n</head>\n";
        assertThat(PageNormalizer.withoutOpenGaps(head))
                .isEqualTo("<link rel='stylesheet' id='wp-block-library-css' href='x' media='all' />\n"
                        + GLOBAL_STYLES + "\n" + SUPPORTS + "\n" + STYLESHEET + "\n"
                        + REST_LINK + FONTS + "\n"
                        + "<link rel=\"icon\" href=\"" + H + "/i.png\" sizes=\"32x32\" />\n</head>\n");
        String foot = "</div>\n" + SPECULATION + "\n" + MODULE + "\n" + COMMENT_REPLY + "\n" + MODULE_DATA
                + "\n</body>\n</html>\n";
        assertThat(PageNormalizer.withoutOpenGaps(foot)).isEqualTo("</div>\n" + SPECULATION + "\n</body>\n</html>\n");

        // the same elements with their attributes in another order, or quoted otherwise
        for (String moved : List.of(
                "<script type=\"importmap\" id=\"wp-importmap\">{}</script>",
                "<link fetchpriority=\"low\" id=\"x-js-modulepreload\" href=\"/m.js\" rel=\"modulepreload\">",
                "<link rel='modulepreload' href='/m.js'>",
                "<script type=\"module\" src=\"/v.js\" id=\"@wordpress/x/view-js-module\"></script>",
                "<script src=\"/c.js\" id=\"comment-reply-js\" async></script>",
                "<script type=\"application/json\" id=\"wp-script-module-data-@wordpress/x\">{}</script>")) {
            assertThat(PageNormalizer.withoutOpenGaps("a" + moved + "\nb"))
                    .as(moved)
                    .isEqualTo("ab");
        }

        // the global styles element and look-alikes are kept byte for byte
        for (String kept : List.of(
                GLOBAL_STYLES,
                "<style id=\"block-style-variation-styles-x\">x</style>",
                "<style id=\"block-style-variation-styles-inline-css-2\">x</style>",
                "<style class=\"wp-fonts-local other\">x</style>",
                "<script type=\"text/javascript\">var a = 'wp-importmap';</script>",
                "<script id=\"wp-importmap\">{}</script>",
                SPECULATION,
                STYLESHEET,
                SUPPORTS,
                "<link rel=\"preload\" href=\"/m.js\" id=\"x-js-modulepreload\">",
                "<script id=\"x-js-module\" src=\"/v.js\"></script>",
                "<script type=\"module\" id=\"x-js-modules\" src=\"/v.js\"></script>",
                "<script id=\"comment-reply-js\">inline</script>",
                "<script id=\"x-js-before-y\">x</script>",
                "<script id=\"script-module-data-x\" type=\"application/json\">{}</script>",
                "<!-- <script id=\"x-js\" src=\"/c.js\"></script> -->",
                "<p>&lt;script id=\"x-js\" src=\"/c.js\"&gt;</p>")) {
            String page = "a\n" + kept + "\nb";
            assertThat(PageNormalizer.withoutOpenGaps(page)).as(kept).isEqualTo(page);
        }
        // the text of a script or style that stays is never read for elements
        String inside = "<script type=\"text/template\"><script id=\"x-js\" src=\"/c.js\"></script>\n</script>";
        assertThat(PageNormalizer.withoutOpenGaps(inside)).isEqualTo(inside);
        // an element that never closes stays
        String open = "a\n<script type=\"importmap\" id=\"wp-importmap\">x";
        assertThat(PageNormalizer.withoutOpenGaps(open)).isEqualTo(open);
        String unterminated = "a\n<script id=\"x-js\" src=\"/c.js";
        assertThat(PageNormalizer.withoutOpenGaps(unterminated)).isEqualTo(unterminated);

        // a page with none of them is unchanged
        String none = "<!DOCTYPE html>\n<html>\n<head>\n" + STYLESHEET + "\n</head>\n\n<body class=\"home\">\n"
                + SPECULATION + "\n</body>\n</html>\n";
        assertThat(PageNormalizer.withoutOpenGaps(none)).isSameAs(none);

        // the list: the elements of the one slice, in their order, each with its identifying attributes
        assertThat(PageNormalizer.GAPS)
                .extracting(PageNormalizer.Gap::tag, PageNormalizer.Gap::identifying, PageNormalizer.Gap::slice)
                .containsExactly(
                        tuple("script", Map.of("id", "wp-importmap", "type", "importmap"), "M3j"),
                        tuple("link", Map.of("rel", "modulepreload"), "M3j"),
                        tuple("script", Map.of("type", "module", "id", "*-js-module"), "M3j"),
                        tuple("script", Map.of("id", "wp-script-module-data-*"), "M3j"),
                        tuple("script", Map.of("id", "*-js", "src", "*"), "M3j"),
                        tuple("script", Map.of("id", "*-js-before|*-js-after|*-js-extra"), "M3j"));

        // ten thousand elements in a 4 MiB page, within the bound
        StringBuilder big = new StringBuilder();
        StringBuilder rest = new StringBuilder();
        String filler = "<p class=\"x\">" + "y".repeat(400) + "</p>\n";
        for (int i = 0; i < 10_000; i++) {
            big.append(i % 2 == 0 ? COMMENT_REPLY : IMPORT_MAP).append('\n').append(filler);
            rest.append(filler);
        }
        assertThat(big.length()).isGreaterThan(4 << 20);
        String expected = rest.toString();
        assertTimeoutPreemptively(
                LIMIT,
                () -> assertThat(PageNormalizer.withoutOpenGaps(big.toString())).isEqualTo(expected));
    }

    @Test
    void globalStylesElementIsCompared() {
        // the theme.json global styles print on every page kind, so both sides keep the element, byte for byte
        for (String element : List.of(
                GLOBAL_STYLES,
                "<style media=\"all\" id=\"global-styles-inline-css\">x</style>",
                "<STYLE ID=\"global-styles-inline-css\">x</style>")) {
            String page = "<head>\n" + element + "\n<meta x>\n";
            assertThat(PageNormalizer.withoutOpenGaps(page)).as(element).isSameAs(page);
        }
        // the open gaps around it still go, the element and its line feed stay
        String head = "<link rel='stylesheet' id='wp-block-library-css' href='x' media='all' />\n" + GLOBAL_STYLES
                + "\n" + VARIATION_STYLES + "\n" + SUPPORTS + "\n" + MODULE_PRELOAD + "\n</head>\n";
        assertThat(PageNormalizer.withoutOpenGaps(head))
                .isEqualTo("<link rel='stylesheet' id='wp-block-library-css' href='x' media='all' />\n" + GLOBAL_STYLES
                        + "\n" + VARIATION_STYLES + "\n" + SUPPORTS + "\n</head>\n");
        assertThat(PageNormalizer.GAPS).noneMatch(gap -> gap.identifying().containsValue("global-styles-inline-css"));
    }

    @Test
    void variationStylesElementIsCompared() {
        // the block style variation instances print on every page kind, so both sides keep the element, byte for byte
        for (String element : List.of(
                VARIATION_STYLES,
                "<style media=\"all\" id=\"block-style-variation-styles-inline-css\">x</style>",
                "<STYLE ID=\"block-style-variation-styles-inline-css\">x</style>")) {
            String page = "<head>\n" + element + "\n<meta x>\n";
            assertThat(PageNormalizer.withoutOpenGaps(page)).as(element).isSameAs(page);
        }
        // in the default theme's head order: the module preload after it still goes, the element and its line feed stay
        String head = GLOBAL_STYLES + "\n" + VARIATION_STYLES + "\n" + SUPPORTS + "\n" + MODULE_PRELOAD + "\n</head>\n";
        assertThat(PageNormalizer.withoutOpenGaps(head))
                .isEqualTo(GLOBAL_STYLES + "\n" + VARIATION_STYLES + "\n" + SUPPORTS + "\n</head>\n");
        assertThat(PageNormalizer.GAPS)
                .noneMatch(gap -> gap.identifying().containsValue("block-style-variation-styles-inline-css"));
    }

    @Test
    void fontFacesElementIsCompared() {
        // the font faces print on every page kind, so both sides keep the element, byte for byte, however written
        for (String element : List.of(
                FONTS,
                "<style class='wp-fonts-local'>x</style>",
                "<style media=\"all\" class=\"wp-fonts-local\">x</style>",
                "<STYLE CLASS=\"wp-fonts-local\">x</style>")) {
            String page = "<head>\n" + element + "\n<meta x>\n";
            assertThat(PageNormalizer.withoutOpenGaps(page)).as(element).isSameAs(page);
        }
        // on the line of the REST API link, between the module preload and the site icon: the open gaps around it
        // still go, the element and its line feed stay
        String head = REST_LINK + IMPORT_MAP + "\n" + MODULE_PRELOAD + "\n" + FONTS + "\n"
                + "<link rel=\"icon\" href=\"" + H + "/i.png\" sizes=\"32x32\" />\n</head>\n";
        assertThat(PageNormalizer.withoutOpenGaps(head))
                .isEqualTo(REST_LINK + FONTS + "\n" + "<link rel=\"icon\" href=\"" + H
                        + "/i.png\" sizes=\"32x32\" />\n</head>\n");
        String sameLine = REST_LINK + FONTS + "\n</head>\n";
        assertThat(PageNormalizer.withoutOpenGaps(sameLine)).isSameAs(sameLine);
        assertThat(PageNormalizer.GAPS).noneMatch(gap -> gap.identifying().containsValue("wp-fonts-local"));
        assertThat(PageNormalizer.GAPS).extracting(PageNormalizer.Gap::slice).containsOnly("M3j");
    }

    @Test
    void splitsHeadAndBody() {
        String page = "<!DOCTYPE html>\n<head>\n<title>T</title>\n</head>\n\n<body>\nx\n</body>\n";
        assertThat(PageNormalizer.head(page)).isEqualTo("<!DOCTYPE html>\n<head>\n<title>T</title>\n</head>\n");
        assertThat(PageNormalizer.body(page)).isEqualTo("\n<body>\nx\n</body>\n");
        // without the line feed after </head>
        assertThat(PageNormalizer.head("<head></head><body>")).isEqualTo("<head></head>");
        assertThat(PageNormalizer.body("<head></head><body>")).isEqualTo("<body>");
        // a page without </head> is all body
        assertThat(PageNormalizer.head("<body>x</body>")).isEmpty();
        assertThat(PageNormalizer.body("<body>x</body>")).isEqualTo("<body>x</body>");
        assertThat(PageNormalizer.head("")).isEmpty();
        assertThat(PageNormalizer.body("")).isEmpty();
        // two: the first one ends the head
        String two = "<head>a</head>\nb</head>\nc";
        assertThat(PageNormalizer.head(two)).isEqualTo("<head>a</head>\n");
        assertThat(PageNormalizer.body(two)).isEqualTo("b</head>\nc");
    }
}
