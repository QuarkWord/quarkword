package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;

/**
 * Bound attributes reach the core renderers as WordPress 7.1.3 hands them over: the image renderer rewrites its
 * {@code wp-image-<id>} class from a bound {@code id} and drops a block whose bound {@code src} is empty, a bound empty
 * caption loses its {@code figcaption}, the button writes a bound empty {@code href}, post-date prints a bound
 * {@code datetime}, and navigation-link escapes a bound {@code url} as it escapes a saved one. The values come from the
 * test source {@code qw-test/echo}; every expected output is WordPress's for the same markup and value, on the main
 * site's default options ({@code date_format} {@code F j, Y}).
 */
class BoundRenderersTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(BoundRenderersTest.class, CoreRenders.class, EchoBindingSource.class);

    /** The saved image every image case binds. */
    static final String FIGURE = "<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
            + " alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>";

    static final String CAPTION = "<figcaption class=\"wp-element-caption\">Old cap</figcaption>";

    /** The saved button every button case binds. */
    static final String BUTTON = "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
            + " href=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div>";

    @Inject
    BlockRendering rendering;

    /** A binding to {@code qw-test/echo} giving {@code json}, a JSON value. */
    static String echo(String json) {
        return "{\"source\":\"qw-test/echo\",\"args\":{\"v\":" + json + "}}";
    }

    /** An image block saved with id 7, binding {@code bindings} (JSON members), holding {@code inner} in its figure. */
    static String image(String bindings, String inner) {
        return "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{" + bindings + "}}} -->"
                + FIGURE + inner + "</figure><!-- /wp:image -->";
    }

    static String image(String bindings) {
        return image(bindings, CAPTION);
    }

    /** A button block binding {@code bindings} (JSON members). */
    static String button(String bindings) {
        return "<!-- wp:button {\"metadata\":{\"bindings\":{" + bindings + "}}} -->" + BUTTON + "<!-- /wp:button -->";
    }

    private String html(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty()).html();
    }

    @Test
    void theImageRendererSeesBoundValues() {
        // every attribute bound: the escaped src, alt and title, the caption through kses, and the class from the id
        assertThat(html(image("\"url\":" + echo("\"https://e.com/a b.png?x=1&y=2\\\"onerror=\"") + ",\"alt\":"
                        + echo("\"\\\"><script>x</script>\"") + ",\"title\":" + echo("\"T 'q'\"") + ",\"caption\":"
                        + echo("\"Cap <b>b</b><script>x</script>\"") + ",\"id\":" + echo("42"))))
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"https://e.com/a%20b.png?x=1&#038;y=2"
                        + "onerror=\" alt=\"&quot;&gt;&lt;script&gt;x&lt;/script&gt;\" class=\"wp-image-42\""
                        + " title=\"T &apos;q&apos;\"/><figcaption class=\"wp-element-caption\">Cap <b>b</b>x"
                        + "</figcaption></figure>");
        // a bound id alone: the renderer rewrites the class
        assertThat(html(image("\"id\":" + echo("\"99\""))))
                .isEqualTo(FIGURE.replace("wp-image-7", "wp-image-99") + CAPTION + "</figure>");
        // several bound attributes: all applied, the caption first
        assertThat(html(image("\"caption\":" + echo("\"C2\"") + ",\"alt\":" + echo("\"A2\"") + ",\"url\":"
                        + echo("\"https://e.com/n.png\""))))
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"https://e.com/n.png\" alt=\"A2\""
                        + " class=\"wp-image-7\" title=\"Old title\"/><figcaption class=\"wp-element-caption\">C2"
                        + "</figcaption></figure>");
    }

    @Test
    void anEmptyBoundCaptionOrSourceIsDropped() {
        // no saved figcaption: nothing to replace; a caption bound to "" is emptied and the renderer cuts it
        assertThat(html(image("\"caption\":" + echo("\"New cap\""), "") + image("\"caption\":" + echo("\"\""))))
                .isEqualTo(FIGURE + "</figure>" + FIGURE + "</figure>");
        // a javascript: url is refused and the saved src stays; "" empties src, so the image renders nothing; a
        // binding without a value keeps the saved src
        assertThat(html(image("\"url\":" + echo("\"javascript:alert(1)\""))
                        + image("\"url\":" + echo("\"\""))
                        + image("\"url\":{\"source\":\"qw-test/echo\"}")))
                .isEqualTo(FIGURE + CAPTION + "</figure>" + FIGURE + CAPTION + "</figure>");
        // the button writes a bound empty href
        assertThat(html(image("\"url\":" + echo("\"\"")) + button("\"url\":" + echo("\"\""))))
                .isEqualTo(BUTTON.replace("http://example.org/old", ""));
        // a bound id with an emptied or empty figcaption: the class is rewritten and the figcaption cut (an id
        // several characters longer makes WordPress cut at stale offsets, a difference: D9)
        assertThat(html(image("\"caption\":" + echo("\"\"") + ",\"id\":" + echo("42"))))
                .isEqualTo(FIGURE.replace("wp-image-7", "wp-image-42") + "</figure>");
        String empty = "<figcaption class=\"wp-element-caption\"></figcaption>";
        assertThat(html(image("\"id\":" + echo("42"), empty) + image("\"id\":" + echo("5"), empty)))
                .isEqualTo(FIGURE.replace("wp-image-7", "wp-image-42") + "</figure>"
                        + FIGURE.replace("wp-image-7", "wp-image-5") + "</figure>");
    }

    @Test
    void postDatePrintsABoundDatetime() {
        assertThat(html("<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":"
                        + echo("\"2020-01-02T03:04:05+00:00\"") + "}}} --><!-- /wp:post-date -->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2020-01-02T03:04:05+00:00\">January 2,"
                        + " 2020</time></div>");
    }

    @Test
    void navigationLinkEscapesABoundUrl() {
        // a date text is no URL esc_url keeps
        assertThat(html("<!-- wp:navigation-link {\"label\":\"Dt\",\"url\":\"http://old/dt\",\"kind\":\"custom\","
                        + "\"metadata\":{\"bindings\":{\"url\":" + echo("\"2024-05-06T07:08:09+00:00\"")
                        + "}}} --><!-- /wp:navigation-link -->"))
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"\"><span"
                        + " class=\"wp-block-navigation-item__label\">Dt</span></a></li>");
    }
}
