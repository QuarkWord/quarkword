package org.quarkword.it.coreblocks;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.path.json.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The application with WordPress's core block data on its class path: it starts with every core block type
 * registered and the icon library readable, renders core blocks, and stops a block that renders itself at the
 * request's render depth instead of overflowing the stack. The expected values are those of the core data (115 core
 * types in WordPress 7.1.3), of the render parity run (a paragraph renders with its class and queues its style handle,
 * as in WordPress), of the markup comparison (a heading, an icon and a static gallery render as WordPress 7.1.3
 * renders them on a classic theme: the html, the queued styles and the gallery's gap rule), of the singular render
 * parity run (a post title and a time to read), of the base render parity run's full list page (a search title, a tag
 * cloud and a terms query's names and counts, and its site title, menu-less navigation and search on a search
 * results page), of WordPress 7.1.3's runs of block bindings (a paragraph bound to its post's date and one bound to a
 * registered meta key, which also shows that the binding source beans are kept in the native executable) and of the
 * render depth rule (each re-entry costs 32 of the 512 levels, so the block renders 16
 * times). The application has a database of its own, so that the tags the list blocks show are only those the render
 * makes: the render parity run builds its fixtures in the default one.
 */
@QuarkusTest
@TestProfile(CoreBlocksAppDbTest.Profile.class)
class CoreBlocksAppDbTest {

    /** A database of the class's own: a Dev Services database is started for each distinct configuration. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.datasource.\"quarkword\".devservices.db-name", "app");
        }
    }

    @Test
    void startsWithTheCoreData() {
        JsonPath data = ok("/it/core-blocks/data");
        assertThat(data.getBoolean("present")).isTrue();
        assertThat(data.getString("version")).isEqualTo("7.1.3");
        assertThat(data.getInt("blocks")).isEqualTo(115);
        assertThat(data.getInt("registered")).isEqualTo(115);
        assertThat(data.getBoolean("paragraph")).isTrue();
        assertThat(data.getString("icon")).startsWith("<svg").contains("<path");
    }

    @Test
    void rendersACoreBlock() {
        JsonPath render = ok("/it/core-blocks/render/paragraph");
        assertThat(render.getString("html")).isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
        assertThat(render.getList("styles", String.class)).containsExactly("wp-block-paragraph");
    }

    @Test
    void coreContentBlocksRender() {
        JsonPath heading = ok("/it/core-blocks/render/heading");
        assertThat(heading.getString("html")).isEqualTo("<h2 class=\"wp-block-heading\">A heading</h2>");
        assertThat(heading.getList("styles", String.class)).containsExactly("wp-block-heading");

        JsonPath icon = ok("/it/core-blocks/render/icon");
        assertThat(icon.getString("html"))
                .isEqualTo("<div class=\"wp-block-icon\"><svg aria-hidden=\"true\" focusable=\"false\""
                        + " xmlns=\"http://www.w3.org/2000/svg\" viewbox=\"0 0 24 24\">\n\t<path d=\"M20 11.2H6.8l3.7-3.7-1-1L3.9"
                        + " 12l5.6 5.5 1-1-3.7-3.7H20z\" />\n</svg>\n</div>");
        assertThat(icon.getList("styles", String.class)).containsExactly("wp-block-icon");

        JsonPath gallery = ok("/it/core-blocks/render/gallery");
        assertThat(gallery.getString("html"))
                .isEqualTo("<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped"
                        + " wp-block-gallery-1 is-layout-flex wp-block-gallery-is-layout-flex\"><figure"
                        + " class=\"wp-block-image size-large\"><img data-id=\"7\""
                        + " src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\" alt=\"\" class=\"wp-image-7\"/>"
                        + "</figure><figure class=\"wp-block-image size-large\"><img data-id=\"8\""
                        + " src=\"http://example.org/wp-content/uploads/2026/01/a8.jpg\" alt=\"\" class=\"wp-image-8\"/>"
                        + "</figure></figure>");
        assertThat(gallery.getList("styles", String.class)).containsExactly("wp-block-image", "wp-block-gallery");
        assertThat(gallery.getString("supportCss"))
                .isEqualTo(".wp-block-gallery.wp-block-gallery-1{--wp--style--unstable-gallery-gap:var("
                        + " --wp--style--gallery-gap-default, var( --gallery-block--gutter-size, var("
                        + " --wp--style--block-gap, 0.5em ) ) );}");
    }

    /**
     * A post title, a literal post date and a time to read for a post with the singular render parity's main post's
     * title and content: the title and the time to read as WordPress 7.1.3 renders them for that post, the date as it
     * renders that literal on a site in UTC (the markup comparison's case of that literal).
     */
    @Test
    void corePostBlocksRender() {
        JsonPath post = ok("/it/core-blocks/render/post");
        assertThat(post.getString("html"))
                .isEqualTo(
                        "<h2 class=\"wp-block-post-title\">Hello &#8220;World&#8221; &#8212; it&#8217;s <em>here</em>"
                                + "</h2><div class=\"wp-block-post-date\"><time datetime=\"2020-05-06T07:08:09+02:00\">2020-05-06"
                                + " 05:08</time></div><div class=\"wp-block-post-time-to-read\">1\u20132 minutes</div>");
        assertThat(post.getList("styles", String.class))
                .containsExactly("wp-block-post-title", "wp-block-post-date", "wp-block-post-time-to-read");
    }

    /**
     * The search title, the tag cloud and a terms query of the tags, on a search that found nothing, over tags given
     * to 3, 1 and 2 published posts: the html WordPress 7.1.3 renders for the base render parity's tags with those
     * counts on the full list page (its search case for the title, its pretty-link case for the tags), with this
     * site's address and tag ids.
     */
    @Test
    void coreListBlocksRender() {
        JsonPath lists = ok("/it/core-blocks/render/lists");
        String home = "http://localhost";
        String html = "<h1 class=\"wp-block-query-title\">Search results for: &#8220;nothing-matches&#8221;</h1>"
                + "<p class=\"wp-block-tag-cloud\">" + cloudLink(lists, home, "Cars", 1, "22pt", 3) + "\n"
                + cloudLink(lists, home, "Food", 2, "8pt", 1) + "\n" + cloudLink(lists, home, "Paint", 3, "16.4pt", 2)
                + "</p><div class=\"wp-block-terms-query is-layout-flow wp-block-terms-query-is-layout-flow\"><ul"
                + " class=\"wp-block-term-template is-layout-flow wp-block-term-template-is-layout-flow\">"
                + termItem(lists, home, "Cars", 3) + termItem(lists, home, "Food", 1)
                + termItem(lists, home, "Paint", 2)
                + "</ul></div>";
        assertThat(lists.getString("html")).isEqualTo(html);
        assertThat(lists.getList("styles", String.class))
                .containsExactly(
                        "wp-block-query-title",
                        "wp-block-tag-cloud",
                        "wp-block-term-name",
                        "wp-block-term-count",
                        "wp-block-term-template",
                        "wp-block-terms-query");
    }

    private static String cloudLink(JsonPath lists, String home, String name, int position, String size, int count) {
        String slug = name.toLowerCase(java.util.Locale.ROOT);
        return "<a href=\"" + home + "/tag/" + slug + "/\" class=\"tag-cloud-link tag-link-" + tagId(lists, name)
                + " tag-link-position-" + position + "\" style=\"font-size: " + size + ";\" aria-label=\"" + name + " ("
                + count + (count == 1 ? " item" : " items") + ")\">" + name + "<span class=\"tag-link-count\"> ("
                + count
                + ")</span></a>";
    }

    private static String termItem(JsonPath lists, String home, String name, int count) {
        String slug = name.toLowerCase(java.util.Locale.ROOT);
        return "<li class=\"wp-block-term term-" + tagId(lists, name) + " post_tag taxonomy-post_tag\"><p"
                + " class=\"wp-block-term-name\"><a href=\"" + home + "/tag/" + slug + "/\">" + name + "</a></p><div"
                + " class=\"wp-block-term-count\">(" + count + ")</div></li>";
    }

    private static long tagId(JsonPath lists, String name) {
        return lists.getLong("tags." + name);
    }

    /**
     * A site title, a navigation without a menu and a search, on a search that found nothing, over one published page:
     * the html WordPress 7.1.3 renders for the same markup on the base render parity's search results page (its
     * {@code page-site-search} case), with this site's address and name and its one page, which the navigation's
     * fallback lists without children (so it queues no view module).
     */
    @Test
    void coreSiteBlocksRender() {
        JsonPath site = ok("/it/core-blocks/render/site");
        String home = "http://localhost";
        String html =
                "<h1 class=\"wp-block-site-title\"><a href=\"" + home + "\" target=\"_self\" rel=\"home\">QuarkWord</a>"
                        + "</h1><nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"><ul"
                        + " class=\"wp-block-navigation__container wp-block-navigation\"><ul class=\"wp-block-page-list\"><li"
                        + " class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a"
                        + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"" + home
                        + "/sample-page/\">Sample Page</a></li></ul></ul></nav><form role=\"search\" method=\"get\" action=\""
                        + home
                        + "/\" class=\"wp-block-search__button-outside wp-block-search__text-button wp-block-search\" ><label"
                        + " class=\"wp-block-search__label\" for=\"wp-block-search__input-1\" >Search</label><div"
                        + " class=\"wp-block-search__inside-wrapper\" ><input class=\"wp-block-search__input\""
                        + " id=\"wp-block-search__input-1\" placeholder=\"\" value=\"nothing-matches\" type=\"search\" name=\"s\""
                        + " required /><button aria-label=\"Search\" class=\"wp-block-search__button wp-element-button\""
                        + " type=\"submit\" >Search</button></div></form>";
        assertThat(site.getString("html")).isEqualTo(html);
        assertThat(site.getList("styles", String.class))
                .containsExactly("wp-block-site-title", "wp-block-page-list", "wp-block-navigation", "wp-block-search");
    }

    /**
     * A paragraph bound to its post's {@code core/post-data} date and one bound to a {@code core/post-meta} key
     * registered for every type and shown in REST, for a published post dated 2024-05-06 07:08:09 UTC whose key holds
     * "Every": the html WordPress 7.1.3 renders for the same bindings on a site in UTC.
     */
    @Test
    void boundParagraphRendersInNative() {
        JsonPath bound = ok("/it/core-blocks/render/bound");
        assertThat(bound.getString("html"))
                .isEqualTo("<p class=\"wp-block-paragraph\">2024-05-06T07:08:09+00:00</p>"
                        + "<p class=\"wp-block-paragraph\">Every</p>");
        assertThat(bound.getList("styles", String.class)).containsExactly("wp-block-paragraph");
    }

    @Test
    void aBlockRenderingItselfStopsAtTheRequestDepth() {
        JsonPath render = ok("/it/core-blocks/render/self");
        assertThat(render.getString("html")).isEqualTo("<div>".repeat(16) + "</div>".repeat(16));
    }

    private static JsonPath ok(String path) {
        return given().get(path).then().statusCode(200).extract().jsonPath();
    }
}
