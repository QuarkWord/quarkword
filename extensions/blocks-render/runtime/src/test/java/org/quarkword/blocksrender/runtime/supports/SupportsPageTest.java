package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.PageRenders;

/**
 * The block supports' CSS and SVG on a whole classic-theme page (the harness theme {@code quarkword}, a single-post
 * request through WordPress's template loader), placed where WordPress 7.1.3 places them: the stored styles, custom
 * CSS and the duotone handle hoisted into the head by the template buffer, the duotone SVG filters and the bare
 * block-level presets tag in the footer. Each expected page is php's answer through the parity driver's {@code page}
 * function ({@code /supports-cases/pages.jsonl}).
 */
class SupportsPageTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, JsonNode> PAGES = pages();

    private static Map<String, JsonNode> pages() {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        try (InputStream in = SupportsPageTest.class.getResourceAsStream("/supports-cases/pages.jsonl")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    JsonNode rec = JSON.readTree(line);
                    out.put(rec.path("name").asText(), rec);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    /** Our page for the named case's content, and WordPress's. */
    private static String[] page(String name) {
        JsonNode rec = PAGES.get(name);
        ObjectNode in = JSON.createObjectNode();
        in.putObject("post")
                .put("ID", 1)
                .put("post_title", "Hello")
                .put("post_content", rec.path("content").asText());
        return new String[] {PageRenders.page(in), rec.path("page").asText()};
    }

    @Test
    void theStoredStylesPrintInTheHead() {
        // a flex group's container rule in core-block-supports, printed in the head
        String[] page = page("g23");
        assertThat(page[0]).isEqualTo(page[1]);
        assertThat(page[0])
                .contains("<style id=\"core-block-supports-inline-css\">\n"
                        + ".wp-container-core-group-is-layout-d05cb3ef{flex-wrap:nowrap;justify-content:center;}\n"
                        + "/*# sourceURL=core-block-supports-inline-css */\n</style>\n</head>");
    }

    @Test
    void customCssStoredStylesAndDuotoneInTheHeadSvgFiltersInTheFooter() {
        // custom CSS, stored styles and duotone on a full page: the head has wp-block-custom-css,
        // core-block-supports, then the duotone handle with the used presets and the rules; the SVG filters are the
        // only footer output
        String[] page = page("g166");
        assertThat(page[0]).isEqualTo(page[1]);
        String head = page[0].substring(0, page[0].indexOf("</head>"));
        assertThat(head.indexOf("wp-block-custom-css-inline-css"))
                .isLessThan(head.indexOf("core-block-supports-inline-css"));
        assertThat(head.indexOf("core-block-supports-inline-css"))
                .isLessThan(head.indexOf("core-block-supports-duotone-inline-css"));
        String footer = page[0].substring(page[0].indexOf("</article>"));
        assertThat(footer).startsWith("</article><svg ").doesNotContain("<style");
    }

    @Test
    void blockLevelPresetsPrintInTheFooter() {
        // the block-level presets tag: head has it 0 times, footer once
        String[] page = page("g167");
        assertThat(page[0]).isEqualTo(page[1]);
        String head = page[0].substring(0, page[0].indexOf("</head>"));
        String footer = page[0].substring(page[0].indexOf("</article>"));
        assertThat(head).doesNotContain(".wp-settings-49514daa713857c580982cd737d2f60f :root");
        assertThat(footer).startsWith("</article><style>.wp-settings-49514daa713857c580982cd737d2f60f :root{");
    }

    @Test
    void manyRenderTimeSupportsOnAClassicPage() {
        // the ten-support group on the classic page (no section-1 variation there, so no README D33 difference)
        String[] page = page("g160");
        assertThat(page[0]).isEqualTo(page[1]);
    }

    /**
     * No support output closes a style tag: a custom CSS refusal, a state value, layout values and a preset or
     * element value holding {@code </style>}: the page never closes a style element early (every {@code <style} has its own closer and no
     * script appears), with WordPress's bytes.
     */
    @Test
    void noSupportOutputClosesAStyleTag() {
        for (String name : new String[] {
            "hostile-css", "hostile-state", "hostile-layout", "hostile-flex", "hostile-preset", "hostile-elements"
        }) {
            String[] page = page(name);
            assertThat(page[0]).as(name).isEqualTo(page[1]);
            assertThat(page[0]).as(name).doesNotContain("<script").doesNotContain("alert(1)");
            int opened = count(page[0], "<style");
            assertThat(count(page[0], "</style>")).as(name).isEqualTo(opened);
            int from = 0;
            while ((from = page[0].indexOf("<style", from)) >= 0) {
                int close = page[0].indexOf("</style>", from);
                assertThat(page[0].substring(from + 1, close))
                        .as(name)
                        .doesNotContain("</")
                        .doesNotContain("<style")
                        .doesNotContain("<script");
                from = close;
            }
        }
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }
}
