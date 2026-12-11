package org.quarkword.it.coreblocks;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

/**
 * The application with WordPress's core block data on its class path: it starts with every core block type
 * registered and the icon library readable, renders core blocks, and stops a block that renders itself at the
 * request's render depth instead of overflowing the stack. The expected values are those of the core data (115 core
 * types in WordPress 7.1.3), of the render parity run (a paragraph renders with its class and queues its style handle,
 * as in WordPress), of the markup comparison (a heading, an icon and a static gallery render as WordPress 7.1.3
 * renders them on a classic theme: the html, the queued styles and the gallery's gap rule), of the singular render
 * parity run (a post title and a time to read) and of the render depth rule
 * (each re-entry costs 32 of the 512 levels, so the block renders 16 times).
 */
@QuarkusTest
class CoreBlocksAppDbTest {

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

    @Test
    void aBlockRenderingItselfStopsAtTheRequestDepth() {
        JsonPath render = ok("/it/core-blocks/render/self");
        assertThat(render.getString("html")).isEqualTo("<div>".repeat(16) + "</div>".repeat(16));
    }

    private static JsonPath ok(String path) {
        return given().get(path).then().statusCode(200).extract().jsonPath();
    }
}
