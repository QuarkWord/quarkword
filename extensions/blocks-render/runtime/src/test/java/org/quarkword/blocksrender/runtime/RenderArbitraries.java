package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.random.RandomGenerator;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Generators of the render parity tier's generated families: block trees over the harness block types, classic text
 * (texturize, autop and smilies material), the driver's test shortcodes and the core ones, image and iframe tags over
 * the attachment fixtures of {@code render-fixtures.json}, URLs alone on a line for autoembed, and the case inputs of
 * each driver function built from them. The pieces are the shapes WordPress and QuarkWord are known to agree on: the
 * generators leave out the inputs of the README's deliberate differences (oversized inputs, PHP type errors, the
 * core blocks whose renderers the core blocks module provides, {@code playlist}, attribute JSON that lib-wp-blocks
 * writes differently).
 */
final class RenderArbitraries {

    private RenderArbitraries() {}

    /** The {@code the_content} callbacks the chain families leave out: the content tags (D21) and the attachment. */
    static final List<String> CONTENT_REMOVE =
            List.of("prepend_attachment", "wp_replace_insecure_home_url", "wp_filter_content_tags");

    /** The callbacks a generated excerpt runs without (autoembed would ask the network). */
    static final List<String> EXCERPT_REMOVE = List.of(
            "run_shortcode",
            "autoembed",
            "prepend_attachment",
            "wp_replace_insecure_home_url",
            "wp_filter_content_tags");

    /** Canned oEmbed answers of four allow-listed providers, as the embed cases give them. */
    static final ObjectNode CANNED_HTTP = cannedHttp();

    private static ObjectNode cannedHttp() {
        ObjectNode http = OracleJson.MAPPER.createObjectNode();
        http.putArray("youtube.com/oembed")
                .add(200)
                .add("{\"type\":\"video\",\"version\":\"1.0\",\"title\":\"My \\\"Video\\\"\",\"provider_name\":"
                        + "\"YouTube\",\"width\":500,\"height\":281,\"html\":\"<iframe width=\\\"500\\\" height=\\\"281\\\""
                        + " src=\\\"https://www.youtube.com/embed/abc123?feature=oembed\\\" frameborder=\\\"0\\\""
                        + " allow=\\\"autoplay\\\" allowfullscreen></iframe>\"}");
        http.putArray("flickr.com/services/oembed")
                .add(200)
                .add("{\"type\": \"photo\", \"url\": \"https://live.staticflickr.com/1/a.jpg\", \"width\": \"1024\","
                        + " \"height\": 768, \"title\": \"Sun & sea\"}");
        http.putArray("scribd.com/services/oembed").add(200).add("{\"type\": \"link\", \"title\": \"A <doc>\"}");
        http.putArray("vimeo.com/api/oembed")
                .add(200)
                .add(
                        "{\"type\": \"video\", \"title\": \"Vim\", \"html\": \"<iframe src=\\\"https://player.vimeo.com/video/1"
                                + "\\\" width=\\\"500\\\" height=\\\"281\\\" title=\\\"Already titled\\\"\\nframeborder="
                                + "\\\"0\\\"></iframe>\"}");
        return http;
    }

    // --- the pieces ------------------------------------------------------------------------------------------------

    /** Words and punctuation wptexturize, convert_chars, capital_P_dangit and the smilies care about. */
    static final List<String> WORDS = List.of(
            "word",
            "Hello",
            "it's",
            "'tis",
            "\"quoted\"",
            "'single'",
            "--",
            "---",
            "...",
            "(c)",
            "(tm)",
            "1x2",
            "9'",
            "10\"",
            "Wordpress",
            "WordPress",
            "R&D",
            "&amp;",
            "&#038;",
            "&nbsp;",
            "&hellip;",
            "&notanentity;",
            "a < b",
            "b > a",
            ":)",
            ":-(",
            ";)",
            ":mrgreen:",
            "8-)",
            ":?:",
            ":!:",
            "été",
            " ",
            "😀",
            "''",
            "``",
            "x=y",
            "[",
            "]",
            "&");

    /** Inline and block markup. */
    static final List<String> TAGS = List.of(
            "<em>",
            "</em>",
            "<strong>s</strong>",
            "<a href=\"http://example.org/x?a=1&b=2\">link</a>",
            "<pre>a \"b\"\n\nc</pre>",
            "<code>'c' -- x</code>",
            "<div>",
            "</div>",
            "<br />",
            "<br>",
            "<!-- note -->",
            "<h2>Head \"x\"</h2>",
            "<blockquote>",
            "</blockquote>",
            "<p>",
            "</p>",
            "<ul>\n<li>a</li>\n<li>'b'</li>\n</ul>",
            "<script>x = \"y\" -- 1;</script>",
            "<style>a{b:c}</style>",
            "<span class=\"x\">s</span>",
            "<textarea>\"t\"</textarea>",
            "<kbd>--</kbd>",
            "<table><tr><td>c</td></tr></table>",
            "<hr />",
            "<sup data-fn=\"ab\" class=\"fn\"><a href=\"#ab\" id=\"ab-link\">1</a></sup>");

    /** Separators between pieces. */
    static final List<String> SEPARATORS = List.of(" ", " ", " ", "\n", "\n\n", "", "\t", "\r\n");

    /** The test shortcodes render-driver.php registers (u, q, qt, blk, wp, n), escaped, unknown and unclosed ones. */
    static final List<String> TEST_SHORTCODES = List.of(
            "[u p=\"a\"]",
            "[u]",
            "[q]",
            "[qt]quote 'x'[/qt]",
            "[blk]in block[/blk]",
            "[blk]\n\ntext\n\n[/blk]",
            "[wp]",
            "[n][wp] x[/n]",
            "[[u]]",
            "[nope]",
            "[u p='b'/]",
            "[/qt]",
            "[qt]");

    /** Core shortcodes whose output needs no attachment of the fixtures. */
    static final List<String> CORE_SHORTCODES = List.of(
            "[caption width=\"300\"]<img src=\"http://example.org/a.jpg\" width=\"300\" height=\"200\" /> Cap 'x'[/caption]",
            "[caption id=\"attachment_9\" align=\"alignleft\" width=\"300\"]<img class=\"size-medium wp-image-9\" src=\""
                    + "http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"Alt\" width=\"300\" "
                    + "height=\"200\" /> My caption[/caption]",
            "[caption width=\"0\"]<img src=\"x.jpg\" />[/caption]",
            "[audio src=\"http://example.org/a.mp3\"]",
            "[audio src=\"http://example.org/a.ogg\" loop=\"on\"]",
            "[video src=\"http://example.org/v.mp4\" width=\"640\" height=\"360\"]",
            "[video src=\"https://www.youtube.com/watch?v=abc123\"]",
            "[embed]https://www.youtube.com/watch?v=abc123[/embed]",
            "[embed width=\"300\"]https://pages.example/x[/embed]",
            "[embed]https://vimeo.com/1[/embed]",
            "[embed]http://example.org/song.mp3[/embed]");

    /** URLs autoembed sees when one is alone on its line or in a paragraph. */
    static final List<String> URL_LINES = List.of(
            "\nhttps://www.youtube.com/watch?v=abc123\n",
            "\nhttps://pages.example/page\n",
            "\nhttp://example.org/song.mp3\n",
            "\n<p>https://vimeo.com/1</p>\n",
            "\nhttps://www.flickr.com/photos/a/1/\n",
            "\n  https://www.scribd.com/doc/1/x  \n",
            "\nsee https://www.youtube.com/watch?v=abc123 here\n");

    /** Image and iframe tags over the attachment fixtures, and loose ones. */
    static final List<String> MEDIA_TAGS = List.of(
            "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" alt=\"\" width=\"300\" height=\"200\""
                    + " class=\"wp-image-9\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\" alt=\"\" width=\"1024\""
                    + " height=\"683\" class=\"wp-image-9\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\" alt=\"\" class=\"wp-image-9\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\" style=\"width: 150px;\""
                    + " class=\"wp-image-9\">",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/tall-200x300.png\" alt=\"\" width=\"200\" height=\"300\""
                    + " class=\"wp-image-10\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/pic-768x512.webp\" alt=\"\" width=\"768\""
                    + " height=\"512\" class=\"wp-image-11\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/anim.gif\" alt=\"\" width=\"600\" height=\"400\""
                    + " class=\"wp-image-12\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/tiny.jpg\" class=\"wp-image-16\">",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/huge-1024x512.jpg\" alt=\"\" width=\"1024\""
                    + " height=\"512\" class=\"wp-image-19\" />",
            "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-300x200.jpg\" width=\"300\" height=\"200\""
                    + " class=\"wp-image-999\">",
            "<img src=\"http://e.org/1.jpg\" width=\"400\" height=\"300\">",
            "<img src=\"http://e.org/2.jpg\" width=\"40\" height=\"30\">",
            "<img src=\"http://e.org/3.jpg\" width=\"400\" height=\"300\" loading=\"eager\">",
            "<img src=\"http://e.org/4.jpg\" width=\"400\" height=\"300\" fetchpriority=\"high\">",
            "<img src=\"http://e.org/5.jpg\">",
            "<iframe src=\"https://e.org/a\" width=\"560\" height=\"315\"></iframe>",
            "<iframe src=\"https://e.org/b\" loading=\"eager\"></iframe>");

    /** The test filters of test-blocks.php a do_blocks case may add. */
    static final List<String> TEST_FILTERS = List.of(
            "pre",
            "pre-empty",
            "data",
            "data-inner",
            "data-provider",
            "context",
            "context-top",
            "output",
            "output-dyn",
            "named");

    /** The hooked test types of test-blocks.php an apply_block_hooks case may register. */
    static final List<String> HOOKED_TYPES =
            List.of("hooked", "single", "first", "before", "sep", "single2", "pc", "pc2", "m0", "mnull", "marr");

    // --- text ------------------------------------------------------------------------------------------------------

    /** Classic text: words, markup and the given extra pieces, joined by separators. */
    static Gen<String> classicText(int maxPieces, List<List<String>> extras) {
        return random -> {
            int pieces = random.nextInt(1, maxPieces + 1);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < pieces; i++) {
                if (i > 0) {
                    out.append(pick(random, SEPARATORS));
                }
                int kind = random.nextInt(10);
                if (kind < 5 || extras.isEmpty() && kind < 8) {
                    out.append(pick(random, WORDS));
                } else if (kind < 8) {
                    out.append(pick(random, TAGS));
                } else {
                    out.append(pick(random, extras.isEmpty() ? TAGS : pick(random, extras)));
                }
            }
            return out.toString();
        };
    }

    /** Inline text for a paragraph: words and inline markup only, on one line. */
    static Gen<String> inline() {
        return random -> {
            int pieces = random.nextInt(1, 6);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < pieces; i++) {
                if (i > 0) {
                    out.append(' ');
                }
                out.append(
                        random.nextInt(4) == 0
                                ? pick(
                                        random,
                                        List.of(
                                                "<em>e</em>",
                                                "<strong>s</strong>",
                                                "<a href=\"http://example.org/\">l</a>",
                                                "<code>c</code>",
                                                "<br>"))
                                : pick(random, WORDS));
            }
            return out.toString();
        };
    }

    // --- block trees -----------------------------------------------------------------------------------------------

    /** Which block types a tree may hold. */
    enum Palette {
        /** The harness types the do_blocks harness pipeline renders, which has no block supports. */
        PIPELINE,
        /** The harness types through the content chain, whose pipeline has block visibility. */
        CHAIN,
        /** The block-hooks pass, which renders nothing: core containers and odd delimiters too. */
        HOOKS,
        /** The blocks generated excerpts keep or flatten. */
        EXCERPT,
        /** A page with every block support. */
        PAGE
    }

    /** A document of top-level blocks and free text. */
    static Gen<String> blocks(Palette palette, int maxTop, int maxDepth) {
        return random -> {
            int top = random.nextInt(1, maxTop + 1);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < top; i++) {
                if (random.nextInt(4) == 0) {
                    out.append(pick(random, List.of("\n\n", "free text ", "\n", "<p>loose</p>\n", " ")));
                }
                block(random, palette, maxDepth, out);
                if (random.nextBoolean()) {
                    out.append(pick(random, List.of("\n\n", "\n", "")));
                }
            }
            return out.toString();
        };
    }

    private static void block(RandomGenerator random, Palette palette, int depth, StringBuilder out) {
        if (palette == Palette.PAGE) {
            // the page's pipeline knows the supports' types, not the harness's test types
            if (random.nextInt(5) < 3) {
                paragraph(random, palette, out);
            } else {
                container(random, palette, depth, out);
            }
            return;
        }
        int kind = random.nextInt(palette == Palette.PIPELINE || palette == Palette.CHAIN ? 12 : 14);
        boolean canNest = depth > 1;
        switch (kind) {
            case 0, 1, 2 -> paragraph(random, palette, out);
            case 3 ->
                out.append(pick(
                        random,
                        List.of(
                                "<!-- wp:test/dyn /-->",
                                "<!-- wp:test/dyn {\"label\":\"x\"} /-->",
                                "<!-- wp:test/dyn --><em>saved</em><!-- /wp:test/dyn -->",
                                "<!-- wp:test/dyn {\"label\":\"<b>&\"} /-->")));
            case 4 ->
                out.append("<!-- wp:test/static --><p>static ")
                        .append(inline().next(random))
                        .append("</p><!-- /wp:test/static -->");
            case 5 -> {
                if (canNest) {
                    out.append("<!-- wp:test/provider {\"x\":\"v")
                            .append(random.nextInt(9))
                            .append("\",\"n\":")
                            .append(random.nextInt(5))
                            .append("} --><div class=\"p\">");
                    int inner = random.nextInt(1, 4);
                    for (int i = 0; i < inner; i++) {
                        if (random.nextBoolean()) {
                            out.append("<!-- wp:test/consumer /-->");
                        } else {
                            block(random, palette, depth - 1, out);
                        }
                    }
                    out.append("</div><!-- /wp:test/provider -->");
                } else {
                    out.append("<!-- wp:test/consumer /-->");
                }
            }
            case 6 ->
                out.append(pick(
                        random,
                        List.of(
                                "<!-- wp:test/attrs /-->",
                                "<!-- wp:test/attrs {\"s\":\"x\",\"i\":\"7\",\"b\":true} /-->",
                                "<!-- wp:test/attrs {\"i\":2,\"n\":3,\"e\":\"b\",\"e_nodef\":1,\"o\":{\"k\":2}} /-->",
                                "<!-- wp:test/attrs {\"arr\":[1,\"a\"],\"nul\":null,\"multi\":null,\"strlen\":\"a\"} /-->",
                                "<!-- wp:test/attrs {\"objstrict\":{\"a\":1},\"notype\":[1]} /-->",
                                "<!-- wp:test/attrs {\"unknown\":\"kept\",\"b\":\"false\"} /-->")));
            case 7 ->
                out.append(pick(
                        random,
                        List.of(
                                "<!-- wp:test/enq {\"out\":\"enqueued\"} /-->",
                                "<!-- wp:test/enq {\"out\":\" \"} /-->",
                                "<!-- wp:test/int /-->",
                                "<!-- wp:test/null /-->",
                                "<!-- wp:test/false /-->")));
            case 8 ->
                out.append(pick(
                        random,
                        List.of(
                                "<!-- wp:acme/unknown {\"a\":1} --><div>u</div><!-- /wp:acme/unknown -->",
                                "<!-- wp:acme/void /-->",
                                "<!-- wp:paragraph",
                                "<!-- /wp:paragraph -->",
                                "<!-- wp:test/dyn {bad json} /-->",
                                "<!--wp:paragraph--><p>tight</p><!--/wp:paragraph-->",
                                "<!-- wp:core/paragraph --><p>prefixed</p><!-- /wp:core/paragraph -->")));
            case 9 -> {
                if (canNest) {
                    out.append("<!-- wp:test/dyn --><section>");
                    block(random, palette, depth - 1, out);
                    out.append("</section><!-- /wp:test/dyn -->");
                } else {
                    paragraph(random, palette, out);
                }
            }
            case 10 -> out.append("<!-- wp:test/skip --><i>skipped</i><!-- /wp:test/skip -->");
            case 11 ->
                out.append(
                        "<!-- wp:test/provider2 {\"x\":\"q\"} --><!-- wp:test/consumer /--><!-- /wp:test/provider2 -->");
            default -> container(random, palette, depth, out);
        }
    }

    private static void paragraph(RandomGenerator random, Palette palette, StringBuilder out) {
        String attrs = switch (random.nextInt(8)) {
            case 0 -> " {\"className\":\"c\"}";
            case 1 ->
                switch (palette) {
                    case PAGE -> " {\"style\":{\"color\":{\"text\":\"#112233\"}}}";
                    // the do_blocks harness pipeline has no block supports, block visibility included
                    case PIPELINE -> "";
                    default -> " {\"metadata\":{\"blockVisibility\":false}}";
                };
            case 2 -> palette == Palette.PAGE ? " {\"style\":{\"typography\":{\"fontSize\":\"20px\"}}}" : "";
            default -> "";
        };
        String newline = random.nextBoolean() ? "\n" : "";
        out.append("<!-- wp:paragraph")
                .append(attrs)
                .append(" -->")
                .append(newline)
                .append("<p")
                .append(attrs.contains("className") ? " class=\"c\"" : "")
                .append(">")
                .append(inline().next(random))
                .append("</p>")
                .append(newline)
                .append("<!-- /wp:paragraph -->");
    }

    /** The containers and other core blocks of the palettes that render them. */
    private static void container(RandomGenerator random, Palette palette, int depth, StringBuilder out) {
        switch (palette) {
            case HOOKS -> {
                switch (random.nextInt(4)) {
                    case 0 ->
                        out.append("<!-- wp:heading --><h2 class=\"wp-block-heading\">H</h2><!-- /wp:heading -->");
                    case 1 -> out.append("<!-- wp:test/hooked /-->");
                    default -> {
                        out.append("<!-- wp:group --><div class=\"wp-block-group\">");
                        if (depth > 1) {
                            block(random, palette, depth - 1, out);
                        }
                        out.append("</div><!-- /wp:group -->");
                    }
                }
            }
            case EXCERPT -> {
                // the heading as saved, its class written: WordPress's heading callback then adds nothing, as here
                switch (random.nextInt(6)) {
                    case 0 -> paragraph(random, palette, out);
                    case 1 -> out.append("<!-- wp:more --><!--more--><!-- /wp:more -->");
                    case 2 ->
                        out.append("<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"x.jpg\" alt=\"\"/>"
                                + "</figure><!-- /wp:image -->");
                    case 3 ->
                        out.append("<!-- wp:heading --><h2 class=\"wp-block-heading\">H</h2><!-- /wp:heading -->");
                    default -> wrapper(random, depth, out);
                }
            }
            case PAGE -> {
                switch (random.nextInt(6)) {
                    case 0 ->
                        out.append(
                                "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} --><div class=\"wp-block-group\">");
                    case 1 ->
                        out.append("<!-- wp:group {\"layout\":{\"type\":\"flex\",\"flexWrap\":\"nowrap\"}} -->"
                                + "<div class=\"wp-block-group\">");
                    case 2 ->
                        out.append(
                                "<!-- wp:group {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#ff0000\"}}}}} -->"
                                        + "<div class=\"wp-block-group\">");
                    case 3 -> {
                        out.append(
                                "<!-- wp:image {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|grayscale\"}}} -->"
                                        + "<figure class=\"wp-block-image\"><img src=\"https://example.org/a.jpg\" alt=\"\"/>"
                                        + "</figure><!-- /wp:image -->");
                        return;
                    }
                    case 4 -> {
                        out.append(
                                "<!-- wp:paragraph {\"style\":{\"css\":\"color:blue\"}} --><p>css</p><!-- /wp:paragraph -->");
                        return;
                    }
                    default -> out.append("<!-- wp:group --><div class=\"wp-block-group\">");
                }
                if (depth > 1) {
                    int inner = random.nextInt(1, 3);
                    for (int i = 0; i < inner; i++) {
                        block(random, palette, depth - 1, out);
                    }
                }
                out.append("</div><!-- /wp:group -->");
            }
            default -> paragraph(random, palette, out);
        }
    }

    /**
     * A wrapper block of generated excerpts ({@code core/group}, {@code core/columns}, {@code core/column}) holding
     * paragraphs or another wrapper: never empty, as WordPress renders an empty wrapper whole, with the layout support
     * the harness pipeline lacks (README D1).
     */
    private static void wrapper(RandomGenerator random, int depth, StringBuilder out) {
        String name = pick(random, List.of("group", "columns", "column"));
        out.append("<!-- wp:")
                .append(name)
                .append(" --><div class=\"wp-block-")
                .append(name)
                .append("\">");
        int inner = random.nextInt(1, 3);
        for (int i = 0; i < inner; i++) {
            if (depth > 1 && random.nextInt(3) == 0) {
                wrapper(random, depth - 1, out);
            } else {
                paragraph(random, Palette.EXCERPT, out);
            }
        }
        out.append("</div><!-- /wp:").append(name).append(" -->");
    }

    /** Content mixing blocks, classic text, shortcodes and URLs, as a post's content can. */
    static Gen<String> content(Palette palette, boolean embeds) {
        Gen<String> blocks = blocks(palette, 3, 3);
        Gen<String> text = classicText(
                8, embeds ? List.of(TEST_SHORTCODES, CORE_SHORTCODES, URL_LINES) : List.of(TEST_SHORTCODES));
        return random -> {
            int parts = random.nextInt(1, 4);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts; i++) {
                if (i > 0) {
                    out.append(pick(random, List.of("\n\n", "\n", "")));
                }
                out.append(random.nextInt(3) == 0 ? text.next(random) : blocks.next(random));
            }
            return out.toString();
        };
    }

    // --- the families ----------------------------------------------------------------------------------------------

    /** {@code do_blocks} and {@code render_block}: harness block trees, a post or none, some test filters. */
    static Gen<ObjectNode> blocksCase(boolean renderBlock) {
        Gen<String> tree = blocks(Palette.PIPELINE, renderBlock ? 1 : 4, 4);
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            String content = tree.next(random);
            if (renderBlock) {
                // render_block renders the first parsed block: start with a delimiter
                content = content.stripLeading();
                if (!content.startsWith("<!-- wp:")) {
                    content = "<!-- wp:test/dyn /-->" + content;
                }
            }
            in.put("content", content);
            post(random, in);
            ArrayNode filters = in.putArray("filters");
            for (String name : TEST_FILTERS) {
                if (random.nextInt(8) == 0) {
                    filters.add(name);
                }
            }
            return in;
        };
    }

    /** {@code apply_block_hooks}: block trees with core containers, a post of each wrapper type or none, hooked types. */
    static Gen<ObjectNode> blockHooksCase() {
        Gen<String> tree = blocks(Palette.HOOKS, 4, 4);
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put("content", random.nextInt(8) == 0 ? classicText(4, List.of()).next(random) : tree.next(random));
            int post = random.nextInt(5);
            if (post > 0) {
                ObjectNode row = in.putObject("post");
                row.put("ID", 105);
                row.put("post_type", pick(random, List.of("post", "page", "wp_block", "wp_navigation")));
                if (random.nextInt(4) == 0) {
                    in.putObject("meta")
                            .putArray("_wp_ignored_hooked_blocks")
                            .add(pick(random, List.of("[\"test/hooked\"]", "[\"test/first\",\"test/pc\"]", "[]")));
                }
            } else {
                in.putNull("post");
            }
            ArrayNode types = in.putArray("types");
            for (String name : HOOKED_TYPES) {
                if (random.nextInt(4) == 0) {
                    types.add(name);
                }
            }
            return in;
        };
    }

    /** {@code the_content} with canned oEmbed answers: mixed content of the post 7 or of no post. */
    static Gen<ObjectNode> contentCase() {
        Gen<String> content = content(Palette.CHAIN, true);
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put("content", content.next(random));
            if (random.nextInt(4) == 0) {
                in.putNull("post");
            } else {
                in.put("post", 7);
            }
            strings(in.putArray("remove"), CONTENT_REMOVE);
            in.set("http", random.nextInt(4) == 0 ? OracleJson.MAPPER.createObjectNode() : CANNED_HTTP.deepCopy());
            return in;
        };
    }

    /** {@code the_title}: classic text with markup and shortcodes. */
    static Gen<ObjectNode> titleCase() {
        Gen<String> text = classicText(6, List.of(TEST_SHORTCODES));
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put("title", text.next(random));
            if (random.nextBoolean()) {
                in.put("post", 7);
            } else {
                in.putNull("post");
            }
            return in;
        };
    }

    /** {@code get_the_excerpt} and {@code the_excerpt}: a manual or a generated excerpt of mixed content. */
    static Gen<ObjectNode> excerptCase() {
        Gen<String> content = random -> {
            String body = content(Palette.EXCERPT, false).next(random);
            return switch (random.nextInt(6)) {
                case 0 -> body + "\n<!--more-->\n" + classicText(4, List.of()).next(random);
                case 1 -> body + "<!--more Read on-->" + body;
                case 2 ->
                    body + "\n<!--nextpage-->\n" + classicText(3, List.of()).next(random);
                default -> body;
            };
        };
        Gen<String> text = classicText(6, List.of(TEST_SHORTCODES));
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put(
                    "excerpt",
                    switch (random.nextInt(5)) {
                        case 0 -> text.next(random);
                        case 1 -> " \n ";
                        default -> "";
                    });
            in.put("content", content.next(random));
            if (random.nextInt(6) == 0) {
                in.putNull("post");
            } else {
                in.putObject("post").put("ID", 7001).put("post_type", "post");
            }
            Integer length = pick(random, Arrays.asList(null, null, 1, 3, 10, 55));
            if (length == null) {
                in.putNull("excerpt_length");
            } else {
                in.put("excerpt_length", length);
            }
            strings(in.putArray("remove"), EXCERPT_REMOVE);
            strings(in.putArray("remove_excerpt"), List.of("wp_replace_insecure_home_url", "wp_filter_content_tags"));
            return in;
        };
    }

    /** {@code excerpt_remove_blocks}: the blocks a generated excerpt keeps, flattens or drops. */
    static Gen<ObjectNode> excerptBlocksCase() {
        Gen<String> tree = blocks(Palette.EXCERPT, 4, 4);
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put("content", tree.next(random));
            if (random.nextInt(4) == 0) {
                in.putNull("post");
            } else {
                in.putObject("post").put("ID", 7001).put("post_type", "post");
            }
            return in;
        };
    }

    /** {@code content_tags}: image and iframe tags over the fixtures in text, in the loop or not. */
    static Gen<ObjectNode> contentTagsCase() {
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            int tags = random.nextInt(1, 7);
            StringBuilder content = new StringBuilder();
            for (int i = 0; i < tags; i++) {
                content.append(pick(random, List.of("", "<p>", "text ", "\n\n", "<figure>")));
                content.append(pick(random, MEDIA_TAGS));
                content.append(pick(random, List.of("", "</p>", " text", "\n", "</figure>")));
            }
            in.put("content", content.toString());
            in.put("loop", random.nextInt(3) != 0);
            in.put("filter", pick(random, List.of("the_content", "the_content", "the_excerpt")));
            Integer threshold = pick(random, Arrays.asList(null, null, 0, 1, 2, 5));
            if (threshold == null) {
                in.putNull("threshold");
            } else {
                in.put("threshold", threshold);
            }
            in.put("lazy", random.nextInt(6) != 0);
            return in;
        };
    }

    /** {@code do_shortcode}: captions, galleries and players over the fixtures, in the loop of a post or not. */
    static Gen<ObjectNode> shortcodeCase() {
        List<String> media = List.of(
                "[gallery]",
                "[gallery ids=\"9,10\"]",
                "[gallery ids=\"21,22,23\" columns=\"2\" link=\"file\"]",
                "[gallery ids=\"23, 21\" orderby=\"title\" order=\"DESC\" size=\"medium\"]",
                "[gallery id=\"4\" link=\"none\"]",
                "[gallery id=\"20\" exclude=\"22\" columns=\"0\"]",
                "[gallery id=\"24\"]",
                "[gallery include=\"9,11,12\" itemtag=\"div\" icontag=\"span\" captiontag=\"p\"]",
                "[audio]",
                "[audio src=\"http://example.org/wp-content/uploads/2026/11/song.mp3\" autoplay=\"1\"]",
                "[video]",
                "[video src=\"http://example.org/v.mp4\" width=\"1200\" height=\"600\" poster=\"p.jpg\"]",
                "[video src=\"https://vimeo.com/1\" loop=\"true\"]");
        Gen<String> text = classicText(4, List.of(CORE_SHORTCODES.subList(0, 7), media));
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            StringBuilder content = new StringBuilder();
            int parts = random.nextInt(1, 4);
            for (int i = 0; i < parts; i++) {
                content.append(random.nextBoolean() ? pick(random, media) : text.next(random))
                        .append(pick(random, SEPARATORS));
            }
            in.put("content", content.toString());
            // not the protected post 24 as the current post: QuarkWord does not check it again (README D32)
            Integer post = pick(random, Arrays.asList(null, 4, 5, 6, 7, 20));
            if (post == null) {
                in.putNull("post");
            } else {
                in.put("post", post);
            }
            in.put("loop", random.nextInt(3) != 0);
            if (random.nextInt(3) == 0) {
                in.put("content_width", pick(random, List.of(300, 640)));
            }
            if (random.nextInt(8) == 0) {
                in.put("postpass", "pw");
            }
            if (random.nextInt(4) == 0) {
                in.put("chain", true);
                strings(in.putArray("remove"), List.of("run_shortcode", "autoembed", "prepend_attachment"));
            }
            return in;
        };
    }

    /** {@code wp_replace_insecure_home_url} under the options of a site before and after a move to HTTPS. */
    static Gen<ObjectNode> insecureCase() {
        List<String> pieces = List.of(
                "<a href=\"http://example.org/x\">x</a>",
                "http://example.org",
                "http://example.org/blog/a",
                "{\"u\":\"http:\\/\\/example.org\\/y\"}",
                "http://example.org.evil.com/",
                "http://EXAMPLE.org/z",
                "https://example.org/ok",
                "http://other.org/",
                "<img src=\"http://example.org/wp-content/a.jpg\">",
                "http:\\/\\/example.org\\/blog");
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            ObjectNode options = in.putObject("options");
            String host = random.nextInt(5) == 0 ? "example.org/blog" : "example.org";
            String slash = pick(random, List.of("", "", "/", "\\"));
            options.put("home", pick(random, List.of("https://", "https://", "http://")) + host + slash);
            options.put("siteurl", pick(random, List.of("https://", "https://", "http://")) + host + slash);
            if (random.nextInt(4) != 0) {
                options.put("https_migration_required", pick(random, List.of("1", "1", "", "0")));
            }
            in.put("fn", "insecure_home_url");
            StringBuilder content = new StringBuilder();
            int parts = random.nextInt(1, 6);
            for (int i = 0; i < parts; i++) {
                content.append(pick(random, pieces)).append(pick(random, SEPARATORS));
            }
            in.putObject("in").put("content", content.toString());
            return in;
        };
    }

    /** Galleries of the fixtures a page shows: another post's, a protected post's (24, password {@code pw}), a list. */
    static final List<String> PAGE_GALLERIES = List.of(
            "[gallery id=\"24\"]",
            "[gallery id=\"20\" link=\"file\"]",
            "[gallery ids=\"9,10\" size=\"medium\"]",
            "[gallery id=\"26\"]");

    /** {@code page}: a single post's page with every block support, embeds, images, a password and HTTPS. */
    static Gen<ObjectNode> pageCase() {
        Gen<String> content = random -> {
            StringBuilder out = new StringBuilder();
            int parts = random.nextInt(1, 4);
            for (int i = 0; i < parts; i++) {
                switch (random.nextInt(6)) {
                    case 0 ->
                        out.append(classicText(6, List.of(TEST_SHORTCODES, CORE_SHORTCODES, URL_LINES))
                                .next(random));
                    case 1 -> out.append("<p>").append(pick(random, MEDIA_TAGS)).append("</p>\n\n");
                    case 2 -> out.append(pick(random, PAGE_GALLERIES)).append("\n\n");
                    default -> out.append(blocks(Palette.PAGE, 3, 3).next(random));
                }
                out.append(pick(random, List.of("\n\n", "\n", "")));
            }
            return out.toString();
        };
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            ObjectNode post = in.putObject("post");
            post.put("ID", 1);
            post.put("post_title", "Hello");
            post.put("post_content", content.next(random));
            if (random.nextInt(4) == 0) {
                in.put("secure", true);
            }
            if (random.nextInt(3) == 0) {
                in.set("http", CANNED_HTTP.deepCopy());
            }
            if (random.nextInt(4) == 0) {
                in.put("postpass", pick(random, List.of("pw", "wrong")));
            }
            return in;
        };
    }

    // --- the full chains (the formatting chains with blocks) ---------------------------------------------------------

    /** A text for the full chains: classic text with the test shortcodes and smilies, and a block or two. */
    static Gen<String> chainText() {
        Gen<String> text = classicText(12, List.of(TEST_SHORTCODES));
        Gen<String> blocks = blocks(Palette.CHAIN, 2, 2);
        return random -> switch (random.nextInt(4)) {
            case 0 -> blocks.next(random) + "\n\n" + text.next(random);
            case 1 -> text.next(random) + "\n\n" + blocks.next(random);
            default -> text.next(random);
        };
    }

    /**
     * One text through the four chains, as WordPress's default filters run them: {@code the_content} of the post 7,
     * {@code the_title}, and {@code the_excerpt} of {@code get_the_excerpt} for an ad-hoc post whose content is the
     * text, generated (no excerpt) and manual (the text as its excerpt).
     */
    static List<RecordedRenderCase> chainCases(String id, String text) {
        ObjectNode content = OracleJson.MAPPER.createObjectNode();
        content.put("content", text);
        content.put("post", 7);
        strings(content.putArray("remove"), CONTENT_REMOVE);
        content.putObject("http");
        ObjectNode title = OracleJson.MAPPER.createObjectNode();
        title.put("title", text);
        title.put("post", 7);
        ObjectNode generated = excerptInput("", text);
        ObjectNode manual = excerptInput(text, text);
        return List.of(
                new RecordedRenderCase(id + "-content", id + "-content", "the_content", content, null, true),
                new RecordedRenderCase(id + "-title", id + "-title", "the_title", title, null, true),
                new RecordedRenderCase(id + "-generated", id + "-generated", "the_excerpt", generated, null, true),
                new RecordedRenderCase(id + "-manual", id + "-manual", "the_excerpt", manual, null, true));
    }

    private static ObjectNode excerptInput(String excerpt, String content) {
        ObjectNode in = OracleJson.MAPPER.createObjectNode();
        in.put("excerpt", excerpt);
        in.put("content", content);
        in.putObject("post").put("ID", 7001).put("post_type", "post");
        in.putNull("excerpt_length");
        strings(in.putArray("remove"), EXCERPT_REMOVE);
        strings(in.putArray("remove_excerpt"), List.of("wp_replace_insecure_home_url", "wp_filter_content_tags"));
        return in;
    }

    // --- shrinking -------------------------------------------------------------------------------------------------

    /** The text a shrinking round cuts: the case's content, title or post content. */
    static String text(RecordedRenderCase c) {
        ObjectNode in = c.in();
        return switch (c.fn()) {
            case "the_title" -> in.path("title").asText("");
            case "page" -> in.path("post").path("post_content").asText("");
            case "with_options" -> in.path("in").path("content").asText("");
            case ReaderCases.RENDER -> in.path("markup").asText("");
            default -> in.path("content").asText("");
        };
    }

    /** The case with {@link #text} replaced. */
    static RecordedRenderCase withText(RecordedRenderCase c, String text) {
        ObjectNode in = c.in().deepCopy();
        switch (c.fn()) {
            case "the_title" -> in.put("title", text);
            case "page" -> ((ObjectNode) in.get("post")).put("post_content", text);
            case "with_options" -> ((ObjectNode) in.get("in")).put("content", text);
            case ReaderCases.RENDER -> in.put("markup", text);
            default -> in.put("content", text);
        }
        return new RecordedRenderCase(c.id(), c.request(), c.fn(), in, null, true, c.theme());
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    private static void post(RandomGenerator random, ObjectNode in) {
        switch (random.nextInt(4)) {
            case 0 -> in.putNull("post");
            case 1 -> in.putObject("post").put("ID", 7001).put("post_type", "page");
            default -> in.put("post", 7);
        }
    }

    private static void strings(ArrayNode array, List<String> values) {
        values.forEach(array::add);
    }

    static <T> T pick(RandomGenerator random, List<T> values) {
        return values.get(random.nextInt(values.size()));
    }

    // --- the block-supports families -------------------------------------------------------------------------------

    /** The themes the supports_render families run on: classic and block themes, custom breakpoints, a shipped one. */
    static final List<String> SUPPORTS_THEMES =
            List.of("classic", "block", "viewport", "twentytwentyfive", "qwclassic");

    /** The supports_render themes of the layout family: the supports themes and the layout-specific fixtures. */
    static final List<String> LAYOUT_THEMES =
            List.of("classic", "block", "viewport", "twentytwentyfive", "qwclassic", "gapfalse", "nolayout");

    /** The supports_render themes of the typography family: the fluid ones first. */
    static final List<String> TYPOGRAPHY_THEMES =
            List.of("twentytwentyfive", "block", "fluid2", "fluidwide", "classic", "viewport");

    /** The key under which a supports generator names the case's theme; the parity test moves it to the case. */
    static final String CASE_THEME = "qwCaseTheme";

    /** What a supports_render family puts into its posts. */
    enum SupportsMix {
        /** Every support, on every core block type. */
        CONTENT,
        /** Containers nested deep: layouts of every type, child layouts, gaps and the responsive overrides. */
        LAYOUT,
        /** Typography, fluid font sizes included, on text blocks. */
        TYPOGRAPHY,
        /** Colours, element styles and states. */
        COLOURS,
        /** Block-level presets, block visibility and duotone. */
        PRESETS
    }

    /** The preset slugs of one theme fixture, by kind. */
    private record ThemePresets(
            List<String> colors,
            List<String> gradients,
            List<String> fontSizes,
            List<String> fontFamilies,
            List<String> spacing,
            List<String> duotone,
            List<String> shadows) {}

    private static final Map<String, ThemePresets> THEME_PRESETS = new ConcurrentHashMap<>();

    private static ThemePresets presets(String theme) {
        return THEME_PRESETS.computeIfAbsent(theme, t -> {
            JsonNode s = ThemeFixture.load(t).globalSettings().settings();
            return new ThemePresets(
                    slugs(s.at("/color/palette")),
                    slugs(s.at("/color/gradients")),
                    slugs(s.at("/typography/fontSizes")),
                    slugs(s.at("/typography/fontFamilies")),
                    slugs(s.at("/spacing/spacingSizes")),
                    slugs(s.at("/color/duotone")),
                    slugs(s.at("/shadow/presets")));
        });
    }

    /** The slugs of a preset list by origin, without repeats; a made-up one when the theme has none. */
    private static List<String> slugs(JsonNode byOrigin) {
        List<String> out = new ArrayList<>();
        byOrigin.forEach(origin -> origin.forEach(entry -> {
            String slug = entry.path("slug").asText("");
            if (!slug.isEmpty() && !out.contains(slug)) {
                out.add(slug);
            }
        }));
        if (out.isEmpty()) {
            out.add("missing");
        }
        return out;
    }

    /** One generated post: the random source, the theme's presets, the family's mix and a block budget. */
    private static final class Post {
        final RandomGenerator random;
        final ThemePresets presets;
        final SupportsMix mix;
        int budget;
        /** The slugs of block-level presets in scope, which the inner blocks may name. */
        final List<String> localColors = new ArrayList<>();

        Post(RandomGenerator random, String theme, SupportsMix mix, int budget) {
            this.random = random;
            this.presets = presets(theme);
            this.mix = mix;
            this.budget = budget;
        }

        boolean chance(int percent) {
            return random.nextInt(100) < percent;
        }

        <T> T pick(List<T> values) {
            return values.get(random.nextInt(values.size()));
        }

        /** A theme slug of the kind, now and then one the theme does not have. */
        String slug(List<String> slugs) {
            return chance(10) ? pick(List.of("brand", "x-large-2", "accent-9")) : pick(slugs);
        }

        /** Whether this post's mix draws a feature: often in its own family, sometimes in the others. */
        boolean wants(SupportsMix family, int percent) {
            return mix == SupportsMix.CONTENT || mix == family ? chance(percent) : chance(percent / 4);
        }
    }

    // values as the block editor writes them

    private static String colorValue(Post p) {
        if (!p.localColors.isEmpty() && p.chance(15)) {
            return "var:preset|color|" + p.pick(p.localColors);
        }
        return p.chance(45)
                ? "var:preset|color|" + p.slug(p.presets.colors())
                : p.pick(List.of(
                        "#1e1e1e",
                        "#ff0000",
                        "#f0f0f0",
                        "#11223344",
                        "rgb(10, 20, 30)",
                        "rgba(0,0,0,0.5)",
                        "red",
                        "transparent",
                        "currentColor",
                        "hsl(120, 50%, 40%)"));
    }

    private static String gradientValue(Post p) {
        return p.chance(50)
                ? "var:preset|gradient|" + p.slug(p.presets.gradients())
                : p.pick(List.of(
                        "linear-gradient(135deg,rgb(6,147,227) 0%,rgb(155,81,224) 100%)",
                        "radial-gradient(rgb(255,105,0) 0%,rgb(207,46,46) 100%)",
                        "linear-gradient(90deg,#fff 0%,#000 100%)"));
    }

    private static String spaceValue(Post p) {
        return p.chance(45)
                ? "var:preset|spacing|" + p.slug(p.presets.spacing())
                : p.pick(List.of("0", "10px", "1.5rem", "2em", "5vw", "24px", "0px", "clamp(1rem, 2vw, 3rem)", "4%"));
    }

    private static String lengthValue(Post p) {
        return p.pick(List.of("1px", "2px", "3px", "0.5em", "4px", "1rem", "0"));
    }

    private static String fontSizeValue(Post p) {
        return p.pick(List.of(
                "14px",
                "18px",
                "1.25rem",
                "2em",
                "32px",
                "0.9rem",
                "48px",
                "3.5rem",
                "100%",
                "clamp(1.5rem, 3vw, 2rem)",
                "12px",
                "2.25rem",
                "16px",
                "72px"));
    }

    /** One side map of a box: a single value or some of top, right, bottom and left. */
    private static JsonNode box(Post p) {
        if (p.chance(25)) {
            return TextNode.valueOf(spaceValue(p));
        }
        ObjectNode box = OracleJson.MAPPER.createObjectNode();
        for (String side : List.of("top", "right", "bottom", "left")) {
            if (p.chance(65)) {
                box.put(side, spaceValue(p));
            }
        }
        if (box.isEmpty()) {
            box.put("top", spaceValue(p));
        }
        return box;
    }

    /** The colour part of a style and the colour preset attributes. */
    private static void colors(Post p, ObjectNode attrs, ObjectNode style, boolean gradients) {
        ObjectNode color = OracleJson.MAPPER.createObjectNode();
        if (p.chance(50)) {
            if (p.chance(50)) {
                attrs.put("textColor", p.slug(p.presets.colors()));
            } else {
                color.put("text", colorValue(p));
            }
        }
        if (p.chance(45)) {
            if (gradients && p.chance(25)) {
                if (p.chance(50)) {
                    attrs.put("gradient", p.slug(p.presets.gradients()));
                } else {
                    color.put("gradient", gradientValue(p));
                }
            } else if (p.chance(50)) {
                attrs.put("backgroundColor", p.slug(p.presets.colors()));
            } else {
                color.put("background", colorValue(p));
            }
        }
        if (!color.isEmpty()) {
            style.set("color", color);
        }
    }

    /** The typography part of a style and the font preset attributes. */
    private static void typography(Post p, ObjectNode attrs, ObjectNode style, boolean textBlock) {
        ObjectNode typography = OracleJson.MAPPER.createObjectNode();
        if (p.chance(55)) {
            if (p.chance(35)) {
                attrs.put("fontSize", p.slug(p.presets.fontSizes()));
            } else {
                typography.put("fontSize", fontSizeValue(p));
            }
        }
        if (p.chance(25)) {
            if (p.chance(50)) {
                attrs.put("fontFamily", p.slug(p.presets.fontFamilies()));
            } else {
                typography.put(
                        "fontFamily",
                        p.chance(50) ? "var:preset|font-family|" + p.slug(p.presets.fontFamilies()) : "Georgia, serif");
            }
        }
        if (p.chance(30)) {
            typography.put("lineHeight", p.pick(List.of("1.5", "1.2", "2", "1")));
        }
        if (p.chance(20)) {
            typography.put("letterSpacing", p.pick(List.of("1px", "0.05em", "-0.02em")));
        }
        if (p.chance(20)) {
            typography.put("textTransform", p.pick(List.of("uppercase", "lowercase", "capitalize", "none")));
        }
        if (p.chance(15)) {
            typography.put("textDecoration", p.pick(List.of("underline", "line-through", "none")));
        }
        if (p.chance(20)) {
            typography.put("fontStyle", p.pick(List.of("italic", "normal")));
            typography.put("fontWeight", p.pick(List.of("700", "300", "bold", "400")));
        }
        if (textBlock && p.chance(25)) {
            typography.put("textAlign", p.pick(List.of("left", "center", "right")));
        }
        if (textBlock && p.chance(8)) {
            typography.put("writingMode", p.pick(List.of("vertical-rl", "horizontal-tb")));
        }
        if (textBlock && p.chance(8)) {
            typography.put("textColumns", p.pick(List.of("2", "3")));
        }
        if (textBlock && p.chance(8)) {
            typography.put("textIndent", p.pick(List.of("1em", "2rem")));
        }
        if (!typography.isEmpty()) {
            style.set("typography", typography);
        }
    }

    /** A border style and the border colour preset attribute. */
    private static void border(Post p, ObjectNode attrs, ObjectNode style) {
        ObjectNode border = OracleJson.MAPPER.createObjectNode();
        if (p.chance(60)) {
            if (p.chance(40)) {
                attrs.put("borderColor", p.slug(p.presets.colors()));
            } else {
                border.put("color", colorValue(p));
            }
            border.put("width", lengthValue(p));
            if (p.chance(60)) {
                border.put("style", p.pick(List.of("solid", "dashed", "dotted")));
            }
        } else {
            for (String side : List.of("top", "right", "bottom", "left")) {
                if (p.chance(45)) {
                    ObjectNode s = border.putObject(side);
                    s.put("color", colorValue(p));
                    s.put("width", lengthValue(p));
                    if (p.chance(40)) {
                        s.put("style", p.pick(List.of("solid", "dashed")));
                    }
                }
            }
        }
        if (p.chance(50)) {
            if (p.chance(60)) {
                border.put("radius", p.pick(List.of("4px", "8px", "50%", "1rem")));
            } else {
                ObjectNode radius = border.putObject("radius");
                for (String corner : List.of("topLeft", "topRight", "bottomLeft", "bottomRight")) {
                    if (p.chance(60)) {
                        radius.put(corner, p.pick(List.of("4px", "12px", "0")));
                    }
                }
            }
        }
        if (!border.isEmpty()) {
            style.set("border", border);
        }
    }

    /** Padding and margin. */
    private static void spacing(Post p, ObjectNode style, boolean margin) {
        ObjectNode spacing = style.get("spacing") instanceof ObjectNode o ? o : OracleJson.MAPPER.createObjectNode();
        if (p.chance(55)) {
            spacing.set("padding", box(p));
        }
        if (margin && p.chance(35)) {
            spacing.set("margin", box(p));
        }
        if (!spacing.isEmpty()) {
            style.set("spacing", spacing);
        }
    }

    /** A block gap: one value, or the row and column gaps. */
    private static JsonNode gap(Post p) {
        if (p.chance(60)) {
            return TextNode.valueOf(spaceValue(p));
        }
        ObjectNode gap = OracleJson.MAPPER.createObjectNode();
        if (p.chance(80)) {
            gap.put("top", spaceValue(p));
        }
        if (p.chance(80)) {
            gap.put("left", spaceValue(p));
        }
        return gap;
    }

    /** Link, heading and button element styles, with their pseudo-class states. */
    private static ObjectNode elements(Post p) {
        ObjectNode elements = OracleJson.MAPPER.createObjectNode();
        for (String element : List.of("link", "heading", "h2", "h3", "button", "caption")) {
            if (!p.chance(element.equals("link") ? 70 : 20)) {
                continue;
            }
            ObjectNode e = elements.putObject(element);
            ObjectNode color = e.putObject("color");
            color.put("text", colorValue(p));
            if (!element.equals("link") && p.chance(30)) {
                color.put("background", colorValue(p));
            }
            if ((element.equals("link") || element.equals("button")) && p.chance(45)) {
                e.putObject(p.pick(List.of(":hover", ":focus", ":active", ":visited")))
                        .putObject("color")
                        .put("text", colorValue(p));
            }
            if (element.equals("heading") && p.chance(20)) {
                e.putObject("typography").put("fontWeight", "700");
            }
        }
        if (elements.isEmpty()) {
            elements.putObject("link").putObject("color").put("text", colorValue(p));
        }
        return elements;
    }

    /** A block's own state styles: pseudo-classes, now and then under a breakpoint. */
    private static void states(Post p, ObjectNode style) {
        int count = p.random.nextInt(1, 3);
        for (int i = 0; i < count; i++) {
            ObjectNode state = OracleJson.MAPPER.createObjectNode();
            ObjectNode color = state.putObject("color");
            color.put(p.chance(60) ? "text" : "background", colorValue(p));
            if (p.chance(25)) {
                state.putObject("border").put("color", colorValue(p));
            }
            if (p.chance(15)) {
                state.putObject("typography").put("textDecoration", "underline");
            }
            String pseudo = p.pick(List.of(":hover", ":focus", ":focus-visible", ":active"));
            if (p.chance(25)) {
                String breakpoint = p.pick(List.of("@mobile", "@tablet"));
                ObjectNode at = style.get(breakpoint) instanceof ObjectNode o ? o : style.putObject(breakpoint);
                at.set(pseudo, state);
            } else {
                style.set(pseudo, state);
            }
        }
    }

    /** A child's own layout inside a flex or grid parent, at the base and now and then per breakpoint. */
    private static void childLayout(Post p, ObjectNode style, String parentType) {
        ObjectNode layout = OracleJson.MAPPER.createObjectNode();
        if ("grid".equals(parentType)) {
            if (p.chance(60)) {
                layout.put("columnSpan", p.random.nextInt(1, 4));
            }
            if (p.chance(30)) {
                layout.put("rowSpan", p.random.nextInt(1, 3));
            }
            if (p.chance(20)) {
                layout.put("columnStart", p.random.nextInt(1, 4));
                layout.put("rowStart", p.random.nextInt(1, 3));
            }
        } else {
            String stretch = p.pick(List.of("fit", "fill", "fixed"));
            layout.put("selfStretch", stretch);
            if ("fixed".equals(stretch)) {
                layout.put("flexSize", p.pick(List.of("200px", "30%", "10rem")));
            }
        }
        if (!layout.isEmpty() && p.chance(80)) {
            style.set("layout", layout);
        }
        if (p.wants(SupportsMix.LAYOUT, 30)) {
            ObjectNode at = style.putObject(p.pick(List.of("@mobile", "@tablet")));
            ObjectNode responsive = at.putObject("layout");
            if ("grid".equals(parentType)) {
                responsive.put("columnSpan", p.random.nextInt(1, 3));
            } else {
                responsive.put("selfStretch", p.pick(List.of("fit", "fill")));
            }
        }
    }

    /** A container's layout attribute; null for none (the type's default). */
    private static ObjectNode layout(Post p, List<String> types) {
        ObjectNode layout = OracleJson.MAPPER.createObjectNode();
        String type = p.pick(types);
        switch (type) {
            case "constrained" -> {
                layout.put("type", "constrained");
                if (p.chance(35)) {
                    layout.put("contentSize", p.pick(List.of("640px", "40rem", "800px", "50%")));
                }
                if (p.chance(25)) {
                    layout.put("wideSize", p.pick(List.of("1200px", "80rem")));
                }
                if (p.chance(20)) {
                    layout.put("justifyContent", p.pick(List.of("left", "center", "right")));
                }
            }
            case "flex" -> {
                layout.put("type", "flex");
                if (p.chance(50)) {
                    layout.put(
                            "justifyContent", p.pick(List.of("left", "center", "right", "space-between", "stretch")));
                }
                if (p.chance(35)) {
                    layout.put("orientation", p.pick(List.of("horizontal", "vertical")));
                }
                if (p.chance(30)) {
                    layout.put("flexWrap", p.pick(List.of("wrap", "nowrap")));
                }
                if (p.chance(30)) {
                    layout.put(
                            "verticalAlignment",
                            p.pick(List.of("top", "center", "bottom", "stretch", "space-between")));
                }
            }
            case "grid" -> {
                layout.put("type", "grid");
                if (p.chance(55)) {
                    layout.put("columnCount", p.random.nextInt(1, 5));
                }
                if (p.chance(45)) {
                    layout.put("minimumColumnWidth", p.pick(List.of("12rem", "200px", "10em")));
                }
                if (p.chance(15)) {
                    layout.put("rowCount", p.random.nextInt(1, 4));
                }
            }
            case "default" -> layout.put("type", "default");
            case "inherit" -> layout.put("inherit", true);
            default -> {
                return null;
            }
        }
        return layout;
    }

    /** A responsive layout override of a container: its own layout keys and gap per breakpoint. */
    private static void responsiveLayout(Post p, ObjectNode style, ObjectNode layout) {
        if (layout == null || !p.wants(SupportsMix.LAYOUT, 30)) {
            return;
        }
        String type = layout.path("type").asText("");
        ObjectNode at = style.get("@mobile") instanceof ObjectNode o
                ? o
                : style.putObject(p.pick(List.of("@mobile", "@tablet")));
        if ("flex".equals(type)) {
            ObjectNode own = at.putObject("layout");
            own.put("orientation", p.pick(List.of("horizontal", "vertical")));
            if (p.chance(40)) {
                own.put("justifyContent", p.pick(List.of("left", "center", "right")));
            }
        } else if ("grid".equals(type)) {
            at.putObject("layout").put("columnCount", p.random.nextInt(1, 3));
        }
        if (p.chance(50)) {
            at.putObject("spacing").set("blockGap", gap(p));
        }
    }

    /** The block visibility metadata. */
    private static void visibility(Post p, ObjectNode attrs) {
        ObjectNode metadata = attrs.get("metadata") instanceof ObjectNode o ? o : attrs.putObject("metadata");
        if (p.chance(20)) {
            metadata.put("blockVisibility", false);
            return;
        }
        ObjectNode viewport = metadata.putObject("blockVisibility").putObject("viewport");
        for (String size : List.of("mobile", "tablet", "desktop")) {
            if (p.chance(45)) {
                viewport.put(size, p.chance(85) ? false : true);
            }
        }
        if (viewport.isEmpty()) {
            viewport.put(p.pick(List.of("mobile", "tablet", "desktop")), false);
        }
    }

    /** Custom CSS of a block, nested rules and custom properties included. */
    private static String customCss(Post p) {
        return p.pick(List.of(
                "color: red;",
                "padding: 1em;\nborder: 1px solid #ccc;",
                "& a { color: blue; }",
                "--my-gap: 2px;\ngap: var(--my-gap);",
                "&:hover { opacity: .8; }",
                "& > p { margin: 0; }\n& p + p { margin-top: 1em; }",
                "@media (max-width: 600px) { & { display: block; } }",
                "font-weight: 600"));
    }

    /** Block-level presets of a container that supports them, whose slugs the inner blocks may then name. */
    private static ObjectNode blockSettings(Post p) {
        ObjectNode settings = OracleJson.MAPPER.createObjectNode();
        if (p.chance(70)) {
            ArrayNode palette = settings.putObject("color").putObject("palette").putArray("custom");
            int count = p.random.nextInt(1, 3);
            for (int i = 0; i < count; i++) {
                String slug = p.pick(List.of("brand", "brand-2", "accent", "local"));
                palette.addObject()
                        .put("slug", slug)
                        .put("color", p.pick(List.of("#123456", "#abcdef", "rgb(1, 2, 3)", "orange")))
                        .put("name", "Name " + slug);
                p.localColors.add(slug);
            }
        }
        if (p.chance(40)) {
            settings.putObject("typography")
                    .putObject("fontSizes")
                    .putArray("custom")
                    .addObject()
                    .put("slug", p.pick(List.of("huge", "tiny")))
                    .put("size", p.pick(List.of("4rem", "10px", "2.5em")))
                    .put("name", "Size");
        }
        if (p.chance(30)) {
            settings.putObject("spacing")
                    .putObject("spacingSizes")
                    .putArray("custom")
                    .addObject()
                    .put("slug", p.pick(List.of("s", "xl")))
                    .put("size", p.pick(List.of("8px", "3rem")))
                    .put("name", "Space");
        }
        if (settings.isEmpty()) {
            settings.putObject("color")
                    .putObject("palette")
                    .putArray("custom")
                    .addObject()
                    .put("slug", "brand")
                    .put("color", "#123456")
                    .put("name", "Brand");
            p.localColors.add("brand");
        }
        return settings;
    }

    /** The duotone of an image or a cover: a preset, a colour pair or unset. */
    private static JsonNode duotone(Post p) {
        if (p.chance(50)) {
            return TextNode.valueOf("var:preset|duotone|" + p.slug(p.presets.duotone()));
        }
        if (p.chance(15)) {
            return TextNode.valueOf("unset");
        }
        ArrayNode colors = OracleJson.MAPPER.createArrayNode();
        colors.add(p.pick(List.of("#000000", "#111111", "rgb(0, 0, 255)", "#f00")));
        colors.add(p.pick(List.of("#ffffff", "#eeeeee", "red", "#00ff0080")));
        return colors;
    }

    /** The classes the editor writes for a block's preset attributes and colour, border and font sizes. */
    private static List<String> savedClasses(ObjectNode attrs, ObjectNode style) {
        List<String> classes = new ArrayList<>();
        JsonNode color = style.path("color");
        if (attrs.has("textColor")) {
            classes.add("has-" + attrs.get("textColor").asText() + "-color");
        }
        if (attrs.has("backgroundColor")) {
            classes.add("has-" + attrs.get("backgroundColor").asText() + "-background-color");
        }
        if (attrs.has("gradient")) {
            classes.add("has-" + attrs.get("gradient").asText() + "-gradient-background");
        }
        if (attrs.has("textColor") || color.has("text")) {
            classes.add("has-text-color");
        }
        if (attrs.has("backgroundColor") || attrs.has("gradient") || color.has("background") || color.has("gradient")) {
            classes.add("has-background");
        }
        if (style.path("elements").path("link").has("color")) {
            classes.add("has-link-color");
        }
        if (attrs.has("borderColor")) {
            classes.add("has-border-color");
            classes.add("has-" + attrs.get("borderColor").asText() + "-border-color");
        }
        if (attrs.has("fontSize")) {
            classes.add("has-" + attrs.get("fontSize").asText() + "-font-size");
        }
        if (attrs.has("fontFamily")) {
            classes.add("has-" + attrs.get("fontFamily").asText() + "-font-family");
        }
        if (style.path("typography").path("textAlign").isTextual()) {
            classes.add("has-text-align-"
                    + style.path("typography").path("textAlign").asText());
        }
        if (attrs.has("align")) {
            classes.add("align" + attrs.get("align").asText());
        }
        if (attrs.has("className")) {
            classes.add(attrs.get("className").asText());
        }
        return classes;
    }

    /** The inline style the editor writes: what the style engine makes of the serialised supports. */
    private static String savedStyle(ObjectNode style) {
        ObjectNode serialised = OracleJson.MAPPER.createObjectNode();
        for (String key : List.of("color", "typography", "border", "spacing", "dimensions", "shadow")) {
            if (style.has(key)) {
                serialised.set(key, style.get(key).deepCopy());
            }
        }
        if (serialised.get("spacing") instanceof ObjectNode spacing) {
            spacing.remove("blockGap");
        }
        if (serialised.get("dimensions") instanceof ObjectNode dimensions) {
            dimensions.remove("aspectRatio");
        }
        return StyleEngine.getStyles(serialised).css();
    }

    /** The opening tag of a saved block: the classes and the style the editor writes, and the anchor. */
    private static String openTag(String tag, String baseClass, ObjectNode attrs, ObjectNode style, List<String> more) {
        List<String> classes = new ArrayList<>();
        if (!baseClass.isEmpty()) {
            classes.add(baseClass);
        }
        classes.addAll(more);
        classes.addAll(savedClasses(attrs, style));
        StringBuilder out = new StringBuilder("<").append(tag);
        if (attrs.has("anchor")) {
            out.append(" id=\"").append(attrs.get("anchor").asText()).append('"');
        }
        if (!classes.isEmpty()) {
            out.append(" class=\"").append(String.join(" ", classes)).append('"');
        }
        String css = savedStyle(style);
        if (!css.isEmpty()) {
            out.append(" style=\"").append(css).append('"');
        }
        return out.append('>').toString();
    }

    /** The block comment's attributes as WordPress serialises them (serialize_block_attributes). */
    static String delimiterAttributes(ObjectNode attrs) {
        if (attrs.isEmpty()) {
            return "";
        }
        String json = attrs.toString()
                .replace("--", "\\u002d\\u002d")
                .replace("<", "\\u003c")
                .replace(">", "\\u003e")
                .replace("&", "\\u0026")
                .replace("\\\"", "\\u0022");
        return " " + json;
    }

    private static void open(StringBuilder out, String name, ObjectNode attrs) {
        out.append("<!-- wp:").append(name).append(delimiterAttributes(attrs)).append(" -->");
    }

    private static void close(StringBuilder out, String name) {
        out.append("<!-- /wp:").append(name).append(" -->");
    }

    /** The supports every block may carry: anchor, class names, visibility, custom CSS and states. */
    private static void common(Post p, ObjectNode attrs, ObjectNode style, List<String> styleNames) {
        if (p.chance(10)) {
            attrs.put("anchor", p.pick(List.of("intro", "part-2", "top")));
        }
        if (p.chance(20)) {
            List<String> names = new ArrayList<>();
            if (!styleNames.isEmpty() && p.chance(50)) {
                names.add("is-style-" + p.pick(styleNames));
            }
            if (p.chance(60) || names.isEmpty()) {
                names.add(p.pick(List.of("my-class", "is-style-fancy", "featured", "x y")));
            }
            attrs.put("className", String.join(" ", names));
        }
        if (p.wants(SupportsMix.PRESETS, 12)) {
            visibility(p, attrs);
        }
        if (p.wants(SupportsMix.CONTENT, 10)) {
            style.put("css", customCss(p));
        }
        if (p.wants(SupportsMix.COLOURS, 15)) {
            states(p, style);
        }
    }

    private static void finish(ObjectNode attrs, ObjectNode style) {
        if (!style.isEmpty()) {
            attrs.set("style", style);
        }
    }

    /** One block of a generated post, under a parent of the given layout type. */
    private static void supportsBlock(Post p, int depth, String parentType, StringBuilder out) {
        p.budget--;
        boolean nest = depth > 1 && p.budget > 0;
        int kind = p.random.nextInt(100);
        if (p.mix == SupportsMix.LAYOUT) {
            kind = nest ? p.random.nextInt(40, 100) : p.random.nextInt(0, 40);
        } else if (p.mix == SupportsMix.TYPOGRAPHY) {
            kind = p.random.nextInt(0, 100) < 80 ? p.random.nextInt(0, 45) : p.random.nextInt(45, 100);
        }
        if (kind < 30) {
            paragraph(p, parentType, out);
        } else if (kind < 42) {
            heading(p, parentType, out);
        } else if (kind < 48) {
            image(p, parentType, out);
        } else if (kind < 54 && nest) {
            quote(p, depth, parentType, out);
        } else if (kind < 60 && nest) {
            cover(p, depth, parentType, out);
        } else if (kind < 68 && nest) {
            buttons(p, parentType, out);
        } else if (kind < 78 && nest) {
            columns(p, depth, parentType, out);
        } else if (nest) {
            group(p, depth, parentType, out);
        } else {
            paragraph(p, parentType, out);
        }
    }

    private static void inner(Post p, int depth, String layoutType, int max, StringBuilder out) {
        int count = p.random.nextInt(1, max + 1);
        for (int i = 0; i < count && (i == 0 || p.budget > 0); i++) {
            supportsBlock(p, depth - 1, layoutType, out);
        }
    }

    private static String sampleText(Post p) {
        return p.pick(List.of(
                "Hello world",
                "A <a href=\"https://example.org/\">link</a> here",
                "<strong>Bold</strong> and <em>italic</em>",
                "Text with a <mark class=\"has-inline-color has-vivid-red-color\">mark</mark>",
                "Line<br>break",
                "It's \"quoted\""));
    }

    private static void textSupports(Post p, ObjectNode attrs, ObjectNode style, String parentType) {
        if (p.wants(SupportsMix.COLOURS, 50)) {
            colors(p, attrs, style, true);
        }
        if (p.wants(SupportsMix.TYPOGRAPHY, 55)) {
            typography(p, attrs, style, true);
        }
        if (p.wants(SupportsMix.CONTENT, 25)) {
            spacing(p, style, true);
        }
        if (p.wants(SupportsMix.CONTENT, 10)) {
            border(p, attrs, style);
        }
        if (p.wants(SupportsMix.COLOURS, 15)) {
            style.set("elements", elements(p));
        }
        if (("flex".equals(parentType) || "grid".equals(parentType)) && p.wants(SupportsMix.LAYOUT, 60)) {
            childLayout(p, style, parentType);
        }
    }

    private static void paragraph(Post p, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        textSupports(p, attrs, style, parentType);
        common(p, attrs, style, List.of());
        if (p.chance(8)) {
            attrs.put("align", p.pick(List.of("wide", "full")));
        }
        if (p.chance(5)) {
            attrs.put("dropCap", true);
        }
        finish(attrs, style);
        open(out, "paragraph", attrs);
        out.append(openTag("p", "", attrs, style, attrs.has("dropCap") ? List.of("has-drop-cap") : List.of()))
                .append(sampleText(p))
                .append("</p>");
        close(out, "paragraph");
    }

    private static void heading(Post p, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        int level = p.pick(List.of(2, 2, 1, 3, 4));
        if (level != 2) {
            attrs.put("level", level);
        }
        textSupports(p, attrs, style, parentType);
        common(p, attrs, style, List.of());
        finish(attrs, style);
        open(out, "heading", attrs);
        out.append(openTag("h" + level, "wp-block-heading", attrs, style, List.of()))
                .append(p.pick(List.of("Heading", "Chapter <em>one</em>", "Q&amp;A")))
                .append("</h")
                .append(level)
                .append('>');
        close(out, "heading");
    }

    private static void image(Post p, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        if (p.chance(25)) {
            attrs.put("align", p.pick(List.of("left", "center", "right", "wide", "full")));
        }
        attrs.put("sizeSlug", p.pick(List.of("large", "full", "medium")));
        if (p.wants(SupportsMix.PRESETS, 35)) {
            style.putObject("color").set("duotone", duotone(p));
        }
        if (p.wants(SupportsMix.CONTENT, 20)) {
            ObjectNode border = style.putObject("border");
            border.put("radius", p.pick(List.of("8px", "50%")));
            if (p.chance(40)) {
                border.put("width", "2px");
                border.put("color", colorValue(p));
            }
        }
        if (p.wants(SupportsMix.CONTENT, 15)) {
            style.putObject("spacing").set("margin", box(p));
        }
        if (("flex".equals(parentType) || "grid".equals(parentType)) && p.wants(SupportsMix.LAYOUT, 40)) {
            childLayout(p, style, parentType);
        }
        common(p, attrs, style, List.of("rounded", "default"));
        finish(attrs, style);
        List<String> figure = new ArrayList<>();
        figure.add("size-" + attrs.get("sizeSlug").asText());
        if (style.path("border").size() > 0) {
            figure.add("has-custom-border");
        }
        // the image's border and colours are serialised on the img, not the figure
        ObjectNode figureStyle = style.deepCopy();
        figureStyle.remove("border");
        figureStyle.remove("color");
        open(out, "image", attrs);
        out.append(openTag("figure", "wp-block-image", attrs, figureStyle, figure));
        String border = style.has("border")
                ? StyleEngine.getStyles(OracleJson.MAPPER.createObjectNode().set("border", style.get("border")))
                        .css()
                : "";
        out.append("<img src=\"https://example.org/wp-content/uploads/a.jpg\" alt=\"")
                .append(p.pick(List.of("", "An image")))
                .append('"');
        if (!border.isEmpty()) {
            out.append(" style=\"").append(border).append('"');
        }
        out.append("/>");
        if (p.chance(30)) {
            out.append("<figcaption class=\"wp-element-caption\">Caption</figcaption>");
        }
        out.append("</figure>");
        close(out, "image");
    }

    private static void quote(Post p, int depth, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        if (p.wants(SupportsMix.COLOURS, 40)) {
            colors(p, attrs, style, true);
        }
        if (p.wants(SupportsMix.TYPOGRAPHY, 35)) {
            typography(p, attrs, style, false);
        }
        if (p.wants(SupportsMix.CONTENT, 25)) {
            spacing(p, style, true);
        }
        if (p.wants(SupportsMix.CONTENT, 15)) {
            border(p, attrs, style);
        }
        if (p.wants(SupportsMix.CONTENT, 10)) {
            style.putObject("dimensions").put("minHeight", p.pick(List.of("200px", "30vh")));
        }
        if (p.wants(SupportsMix.CONTENT, 10)) {
            background(p, style);
        }
        if (p.wants(SupportsMix.COLOURS, 15)) {
            style.set("elements", elements(p));
        }
        if (("flex".equals(parentType) || "grid".equals(parentType)) && p.wants(SupportsMix.LAYOUT, 40)) {
            childLayout(p, style, parentType);
        }
        common(p, attrs, style, List.of("default"));
        finish(attrs, style);
        open(out, "quote", attrs);
        out.append(openTag("blockquote", "wp-block-quote", attrs, style, List.of()));
        inner(p, Math.min(depth, 2), "default", 2, out);
        if (p.chance(50)) {
            out.append("<cite>Someone</cite>");
        }
        out.append("</blockquote>");
        close(out, "quote");
    }

    /** A background image, its size, position and repeat. */
    private static void background(Post p, ObjectNode style) {
        ObjectNode background = style.putObject("background");
        ObjectNode image = background.putObject("backgroundImage");
        image.put(
                "url",
                p.pick(List.of(
                        "https://example.org/wp-content/uploads/bg.jpg",
                        "https://example.org/a b.png",
                        "https://example.org/x.webp?v=1")));
        if (p.chance(50)) {
            image.put("id", 9);
            image.put("source", "file");
            image.put("title", "bg");
        }
        if (p.chance(50)) {
            background.put("backgroundSize", p.pick(List.of("cover", "contain", "50%", "auto")));
        }
        if (p.chance(40)) {
            background.put("backgroundPosition", p.pick(List.of("50% 50%", "0% 100%")));
        }
        if (p.chance(30)) {
            background.put("backgroundRepeat", p.pick(List.of("no-repeat", "repeat")));
        }
        if (p.chance(15)) {
            background.put("backgroundAttachment", "fixed");
        }
    }

    private static void containerSupports(Post p, ObjectNode attrs, ObjectNode style, String parentType, boolean gaps) {
        if (p.wants(SupportsMix.COLOURS, 40)) {
            colors(p, attrs, style, true);
        }
        if (p.wants(SupportsMix.TYPOGRAPHY, 20)) {
            typography(p, attrs, style, false);
        }
        if (p.wants(SupportsMix.CONTENT, 35)) {
            spacing(p, style, true);
        }
        if (gaps && p.wants(SupportsMix.LAYOUT, 35)) {
            ObjectNode spacing = style.get("spacing") instanceof ObjectNode o ? o : style.putObject("spacing");
            spacing.set("blockGap", gap(p));
        }
        if (p.wants(SupportsMix.CONTENT, 15)) {
            border(p, attrs, style);
        }
        if (p.wants(SupportsMix.COLOURS, 25)) {
            style.set("elements", elements(p));
        }
        if (p.wants(SupportsMix.CONTENT, 8)) {
            style.put("shadow", p.chance(60) ? "var:preset|shadow|" + p.slug(p.presets.shadows()) : "2px 2px 4px #000");
        }
        if (("flex".equals(parentType) || "grid".equals(parentType)) && p.wants(SupportsMix.LAYOUT, 50)) {
            childLayout(p, style, parentType);
        }
    }

    private static void group(Post p, int depth, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        String tag = p.chance(70) ? "div" : p.pick(List.of("section", "main", "aside", "header", "footer"));
        if (!"div".equals(tag)) {
            attrs.put("tagName", tag);
        }
        ObjectNode layout = p.wants(SupportsMix.LAYOUT, 80)
                ? layout(p, List.of("constrained", "constrained", "flex", "flex", "grid", "default", "inherit", "none"))
                : null;
        if (layout != null) {
            attrs.set("layout", layout);
        }
        if (p.wants(SupportsMix.PRESETS, 20)) {
            attrs.set("settings", blockSettings(p));
        }
        containerSupports(p, attrs, style, parentType, true);
        if (p.wants(SupportsMix.CONTENT, 10)) {
            style.putObject("dimensions").put("minHeight", p.pick(List.of("50vh", "300px")));
        }
        if (p.wants(SupportsMix.CONTENT, 8)) {
            background(p, style);
        }
        if (p.wants(SupportsMix.CONTENT, 5)) {
            style.putObject("position").put("type", "sticky").put("top", "0px");
        }
        responsiveLayout(p, style, layout);
        if (p.chance(15)) {
            attrs.put("align", p.pick(List.of("wide", "full")));
        }
        common(p, attrs, style, List.of());
        finish(attrs, style);
        String type = layout == null ? "default" : layout.path("type").asText("default");
        open(out, "group", attrs);
        out.append(openTag(tag, "wp-block-group", attrs, style, List.of()));
        inner(p, depth, type, 3, out);
        out.append("</").append(tag).append('>');
        close(out, "group");
    }

    private static void columns(Post p, int depth, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        List<String> more = new ArrayList<>();
        if (p.chance(20)) {
            String align = p.pick(List.of("top", "center", "bottom"));
            attrs.put("verticalAlignment", align);
            more.add("are-vertically-aligned-" + align);
        }
        if (p.chance(15)) {
            attrs.put("isStackedOnMobile", false);
            more.add("is-not-stacked-on-mobile");
        }
        containerSupports(p, attrs, style, parentType, true);
        if (p.chance(15)) {
            attrs.put("align", p.pick(List.of("wide", "full")));
        }
        common(p, attrs, style, List.of());
        finish(attrs, style);
        open(out, "columns", attrs);
        out.append(openTag("div", "wp-block-columns", attrs, style, more));
        int count = p.random.nextInt(1, 4);
        for (int i = 0; i < count; i++) {
            column(p, depth - 1, out);
        }
        out.append("</div>");
        close(out, "columns");
    }

    private static void column(Post p, int depth, StringBuilder out) {
        p.budget--;
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        List<String> more = new ArrayList<>();
        if (p.chance(30)) {
            attrs.put("width", p.pick(List.of("33.33%", "66.66%", "250px", "50%")));
        }
        if (p.chance(15)) {
            String align = p.pick(List.of("top", "center", "bottom", "stretch"));
            attrs.put("verticalAlignment", align);
            more.add("is-vertically-aligned-" + align);
        }
        ObjectNode layout =
                p.wants(SupportsMix.LAYOUT, 25) ? layout(p, List.of("constrained", "default", "flex")) : null;
        if (layout != null) {
            attrs.set("layout", layout);
        }
        containerSupports(p, attrs, style, "flex", true);
        style.remove("layout");
        common(p, attrs, style, List.of());
        finish(attrs, style);
        open(out, "column", attrs);
        String tag = openTag("div", "wp-block-column", attrs, style, more);
        if (attrs.has("width")) {
            String basis = "flex-basis:" + attrs.get("width").asText();
            tag = tag.contains(" style=\"")
                    ? tag.replace(" style=\"", " style=\"" + basis + ";")
                    : tag.substring(0, tag.length() - 1) + " style=\"" + basis + "\">";
        }
        out.append(tag);
        if (depth > 1 && p.budget > 0) {
            inner(p, depth, layout == null ? "default" : layout.path("type").asText("default"), 2, out);
        } else {
            paragraph(p, "default", out);
        }
        out.append("</div>");
        close(out, "column");
    }

    private static void buttons(Post p, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        ObjectNode layout = p.wants(SupportsMix.LAYOUT, 45) ? layout(p, List.of("flex")) : null;
        if (layout != null) {
            attrs.set("layout", layout);
        }
        if (p.wants(SupportsMix.LAYOUT, 25)) {
            style.putObject("spacing").set("blockGap", gap(p));
        }
        if (p.wants(SupportsMix.TYPOGRAPHY, 15)) {
            typography(p, attrs, style, false);
        }
        if (("flex".equals(parentType) || "grid".equals(parentType)) && p.wants(SupportsMix.LAYOUT, 40)) {
            childLayout(p, style, parentType);
        }
        common(p, attrs, style, List.of());
        finish(attrs, style);
        open(out, "buttons", attrs);
        out.append(openTag("div", "wp-block-buttons", attrs, style, List.of()));
        int count = p.random.nextInt(1, 4);
        for (int i = 0; i < count; i++) {
            button(p, out);
        }
        out.append("</div>");
        close(out, "buttons");
    }

    /**
     * A button: its colours, typography, border, padding and shadow are serialised on the link, as the block skips
     * them on its wrapper. No {@code dimensions.width}: the core button's own renderer, in the core blocks
     * module, writes that markup.
     */
    private static void button(Post p, StringBuilder out) {
        p.budget--;
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        if (p.wants(SupportsMix.COLOURS, 60)) {
            colors(p, attrs, style, true);
        }
        if (p.wants(SupportsMix.TYPOGRAPHY, 30)) {
            typography(p, attrs, style, false);
        }
        if (p.wants(SupportsMix.CONTENT, 25)) {
            ObjectNode border = style.putObject("border");
            border.put("radius", p.pick(List.of("0", "9999px", "4px")));
            if (p.chance(30)) {
                border.put("width", "2px");
                border.put("color", colorValue(p));
            }
        }
        if (p.wants(SupportsMix.CONTENT, 20)) {
            style.putObject("spacing").set("padding", box(p));
        }
        if (p.wants(SupportsMix.CONTENT, 8)) {
            style.put("shadow", "var:preset|shadow|" + p.slug(p.presets.shadows()));
        }
        if (p.chance(40)) {
            attrs.put("url", "https://example.org/go");
        }
        common(p, attrs, style, List.of("fill"));
        finish(attrs, style);
        open(out, "button", attrs);
        ObjectNode wrapperAttrs = OracleJson.MAPPER.createObjectNode();
        if (attrs.has("className")) {
            wrapperAttrs.set("className", attrs.get("className"));
        }
        if (attrs.has("fontSize")) {
            wrapperAttrs.set("fontSize", attrs.get("fontSize"));
        }
        out.append(openTag("div", "wp-block-button", wrapperAttrs, OracleJson.MAPPER.createObjectNode(), List.of()));
        ObjectNode linkAttrs = attrs.deepCopy();
        linkAttrs.remove(List.of("className", "fontSize", "anchor", "align"));
        String link = openTag("a", "wp-block-button__link", linkAttrs, style, List.of("wp-element-button"));
        if (attrs.has("url")) {
            link = link.substring(0, 2) + " href=\"" + attrs.get("url").asText() + "\"" + link.substring(2);
        }
        out.append(link)
                .append(p.pick(List.of("Go", "Read more", "Buy &amp; save")))
                .append("</a></div>");
        close(out, "button");
    }

    private static void cover(Post p, int depth, String parentType, StringBuilder out) {
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        attrs.put("url", "https://example.org/wp-content/uploads/cover.jpg");
        int dim = p.pick(List.of(50, 0, 30, 100));
        attrs.put("dimRatio", dim);
        String overlay = null;
        if (p.chance(50)) {
            overlay = p.slug(p.presets.colors());
            attrs.put("overlayColor", overlay);
        }
        boolean light = p.chance(30);
        if (light) {
            attrs.put("isDark", false);
        }
        if (p.chance(25)) {
            attrs.put("minHeight", p.pick(List.of(300, 50)));
            attrs.put("minHeightUnit", p.pick(List.of("px", "vh")));
        }
        if (p.wants(SupportsMix.COLOURS, 30)) {
            style.putObject("color").put("text", colorValue(p));
        }
        if (p.wants(SupportsMix.PRESETS, 25)) {
            ObjectNode color = style.get("color") instanceof ObjectNode o ? o : style.putObject("color");
            color.set("duotone", duotone(p));
        }
        if (p.wants(SupportsMix.CONTENT, 25)) {
            spacing(p, style, true);
        }
        if (p.wants(SupportsMix.CONTENT, 12)) {
            style.putObject("dimensions").put("aspectRatio", p.pick(List.of("16/9", "4/3", "1")));
        }
        if (p.wants(SupportsMix.COLOURS, 20)) {
            style.set("elements", elements(p));
        }
        ObjectNode layout = p.wants(SupportsMix.LAYOUT, 40) ? layout(p, List.of("constrained", "default")) : null;
        if (layout != null) {
            attrs.set("layout", layout);
        }
        common(p, attrs, style, List.of());
        finish(attrs, style);
        open(out, "cover", attrs);
        List<String> more = new ArrayList<>();
        if (light) {
            more.add("is-light");
        }
        ObjectNode wrapperStyle = style.deepCopy();
        // the cover serialises its own colour support (skipped on the wrapper) on its parts
        wrapperStyle.remove("color");
        String tag = openTag("div", "wp-block-cover", attrs, wrapperStyle, more);
        if (attrs.has("minHeight")) {
            String minHeight = "min-height:" + attrs.get("minHeight").asText()
                    + attrs.get("minHeightUnit").asText();
            tag = tag.contains(" style=\"")
                    ? tag.replace(" style=\"", " style=\"" + minHeight + ";")
                    : tag.substring(0, tag.length() - 1) + " style=\"" + minHeight + "\">";
        }
        out.append(tag);
        out.append("<span aria-hidden=\"true\" class=\"wp-block-cover__background")
                .append(overlay == null ? "" : " has-" + overlay + "-background-color")
                .append(" has-background-dim-")
                .append(dim)
                .append(dim > 0 ? " has-background-dim" : "")
                .append("\"></span>");
        out.append("<img class=\"wp-block-cover__image-background\" alt=\"\" src=\"")
                .append(attrs.get("url").asText())
                .append("\" data-object-fit=\"cover\"/>");
        out.append("<div class=\"wp-block-cover__inner-container\">");
        inner(p, depth, layout == null ? "default" : layout.path("type").asText("default"), 2, out);
        out.append("</div></div>");
        close(out, "cover");
    }

    /** A post of core blocks for a supports_render family: one to four top-level blocks, nested up to six levels. */
    static Gen<ObjectNode> supportsContentCase(SupportsMix mix, List<String> themes) {
        return random -> {
            String theme = pick(random, themes);
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put(CASE_THEME, theme);
            in.put("markup", supportsPost(random, theme, mix));
            in.put("after", "support_styles");
            if ((mix == SupportsMix.PRESETS || mix == SupportsMix.CONTENT || mix == SupportsMix.LAYOUT)
                    && random.nextInt(100) < 20) {
                in.set("themeJson", viewportThemeJson(random));
            }
            return in;
        };
    }

    /** The markup of one generated post on the theme. */
    static String supportsPost(RandomGenerator random, String theme, SupportsMix mix) {
        Post p = new Post(random, theme, mix, mix == SupportsMix.LAYOUT ? 24 : 14);
        StringBuilder out = new StringBuilder();
        int top = random.nextInt(1, 5);
        for (int i = 0; i < top && p.budget > 0; i++) {
            if (i > 0) {
                out.append(pick(random, List.of("\n\n", "\n", "")));
            }
            supportsBlock(p, 6, "default", out);
        }
        return out.toString();
    }

    /** theme.json data that sets the viewport breakpoints, as a theme or a plugin filter writes it. */
    private static ObjectNode viewportThemeJson(RandomGenerator random) {
        ObjectNode themeJson = OracleJson.MAPPER.createObjectNode();
        themeJson.put("version", 3);
        ObjectNode viewport = themeJson.putObject("settings").putObject("viewport");
        switch (random.nextInt(8)) {
            case 0 -> {}
            case 1 -> viewport.put("mobile", pick(random, List.of("600px", "40em", "900px")));
            case 2 -> viewport.put("tablet", pick(random, List.of("1024px", "64em", "500px", "1200px")));
            case 3 -> {
                viewport.put("mobile", "900px");
                viewport.put("tablet", "700px");
            }
            case 4 -> {
                viewport.put("mobile", ".5em");
                viewport.put("tablet", "0px");
            }
            case 5 -> viewport.put("wide", "1px");
            default -> {
                viewport.put("mobile", pick(random, List.of("320px", "30rem", " 480px ")));
                viewport.put("tablet", pick(random, List.of("800px", "60rem", "1100px")));
            }
        }
        return themeJson;
    }

    // the wrapper path of dynamic blocks

    /** The probe types whose renderer writes {@code get_block_wrapper_attributes} with the case's extras. */
    static final List<String> WRAPPER_PROBES = List.of(
            "qw/all",
            "qw/extra",
            "qw/color-true",
            "qw/color-textonly",
            "qw/skip-color-all",
            "qw/skip-color-text",
            "qw/skip-color-plain",
            "qw/skip-spacing",
            "qw/skip-spacing-all",
            "qw/skip-typo",
            "qw/skip-typo-all",
            "qw/skip-border",
            "qw/skip-border-all",
            "qw/skip-border-key",
            "qw/border-true",
            "qw/border-plain",
            "qw/skip-dims",
            "qw/layout",
            "qw/layout-skipgap",
            "acme/box",
            "qw/nothing",
            "qw/margin-tb",
            "qw/dyn",
            "qw/dyn-plain",
            "qw/dyn-noclass",
            "qw/dyn-skip",
            "qw/dyn-alignw",
            "qw/dyn-ownalign",
            "qw/bg",
            "qw/bg-img",
            "qw/bg-skipgrad",
            "qw/bg-skipall",
            "qw/nocss",
            "qw/novis",
            "qw/settings",
            "qw/elskip",
            "qw/duo");

    /** Dynamic probe blocks with generated attributes and wrapper extras, nested in each other now and then. */
    static Gen<ObjectNode> supportsWrapperCase() {
        return random -> {
            String theme = pick(random, SUPPORTS_THEMES);
            Post p = new Post(random, theme, SupportsMix.CONTENT, 8);
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put(CASE_THEME, theme);
            StringBuilder out = new StringBuilder();
            int top = random.nextInt(1, 4);
            for (int i = 0; i < top; i++) {
                probe(p, 2, out);
            }
            in.put("markup", out.toString());
            if (random.nextInt(100) < 70) {
                in.set("extra", wrapperExtra(p));
            }
            return in;
        };
    }

    private static void probe(Post p, int depth, StringBuilder out) {
        String name = p.pick(WRAPPER_PROBES);
        ObjectNode attrs = OracleJson.MAPPER.createObjectNode();
        ObjectNode style = OracleJson.MAPPER.createObjectNode();
        if (p.chance(55)) {
            colors(p, attrs, style, true);
        }
        if (p.chance(40)) {
            typography(p, attrs, style, true);
        }
        if (p.chance(35)) {
            spacing(p, style, true);
        }
        if (p.chance(30)) {
            border(p, attrs, style);
        }
        if (p.chance(20)) {
            ObjectNode dimensions = style.putObject("dimensions");
            dimensions.put(
                    p.pick(List.of("minHeight", "minWidth", "height", "width", "aspectRatio")),
                    p.pick(List.of("100px", "50vh", "16/9", "auto", "10rem")));
        }
        if (p.chance(15)) {
            style.put("shadow", p.chance(60) ? "var:preset|shadow|" + p.slug(p.presets.shadows()) : "1px 1px 2px red");
        }
        if (p.chance(15)) {
            background(p, style);
        }
        if (p.chance(15)) {
            style.set("elements", elements(p));
        }
        if (p.chance(15)) {
            attrs.set("layout", layout(p, List.of("constrained", "flex", "grid", "default")));
            if (p.chance(40)) {
                ObjectNode spacing = style.get("spacing") instanceof ObjectNode o ? o : style.putObject("spacing");
                spacing.set("blockGap", gap(p));
            }
        }
        if (p.chance(10)) {
            style.putObject("position").put("type", "sticky").put("top", "0px");
        }
        if (p.chance(15)) {
            style.putObject("color").set("duotone", duotone(p));
        }
        if (p.chance(20)) {
            attrs.put("align", p.pick(List.of("wide", "full", "left", "center", "right")));
        }
        if (p.chance(15)) {
            attrs.put("ariaLabel", p.pick(List.of("Region", "A \"label\"")));
        }
        if (p.chance(10)) {
            attrs.set("settings", blockSettings(p));
        }
        common(p, attrs, style, List.of());
        attrs.remove("layout");
        if (p.chance(15)) {
            attrs.set("layout", layout(p, List.of("constrained", "flex", "grid", "default")));
        }
        finish(attrs, style);
        if (depth > 1 && p.chance(35)) {
            open(out, name, attrs);
            probe(p, depth - 1, out);
            if (p.chance(50)) {
                paragraph(p, "default", out);
            }
            close(out, name);
        } else if (p.chance(20)) {
            open(out, name, attrs);
            out.append("<p>saved</p>");
            close(out, name);
        } else {
            out.append("<!-- wp:")
                    .append(name)
                    .append(delimiterAttributes(attrs))
                    .append(" /-->");
        }
    }

    /** The extra attributes a dynamic block's renderer hands {@code get_block_wrapper_attributes}. */
    private static ObjectNode wrapperExtra(Post p) {
        ObjectNode extra = OracleJson.MAPPER.createObjectNode();
        if (p.chance(60)) {
            extra.put("class", p.pick(List.of("extra", "extra  qw-x", " a b ", "", "has-text-color")));
        }
        if (p.chance(45)) {
            extra.put("style", p.pick(List.of("color: blue;", " margin: 0 ", "", "display:flex;gap:1em")));
        }
        if (p.chance(25)) {
            extra.put("id", p.pick(List.of("given", "")));
        }
        if (p.chance(25)) {
            extra.put("aria-label", p.pick(List.of("Given", "")));
        }
        if (p.chance(25)) {
            String key = p.pick(List.of("data-x", "data-b", "title", "role"));
            switch (p.random.nextInt(3)) {
                case 0 -> extra.put(key, 5);
                case 1 -> extra.put(key, true);
                default -> extra.put(key, "v \"q\" & <x>");
            }
        }
        return extra;
    }

    // the supports functions, called directly

    /** Calls of the supports functions with the arguments their callers pass and the shapes around them. */
    static Gen<ObjectNode> supportsFunctionsCase() {
        return random -> {
            String theme =
                    pick(random, List.of("twentytwentyfive", "block", "classic", "viewport", "fluid2", "fluidwide"));
            Post p = new Post(random, theme, SupportsMix.CONTENT, 4);
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            in.put(CASE_THEME, theme);
            ArrayNode args = OracleJson.MAPPER.createArrayNode();
            String fn;
            switch (random.nextInt(13)) {
                case 0 -> {
                    fn = "wp_get_typography_font_size_value";
                    ObjectNode preset = args.addObject();
                    preset.put(
                            "size",
                            p.pick(List.of(
                                    "14px",
                                    "1.5rem",
                                    "48px",
                                    "2em",
                                    "clamp(1rem, 2vw, 3rem)",
                                    "100%",
                                    "0.8rem",
                                    "28px",
                                    "3vw")));
                    if (p.chance(30)) {
                        preset.put("fluid", p.chance(50));
                    } else if (p.chance(30)) {
                        ObjectNode fluid = preset.putObject("fluid");
                        if (p.chance(70)) {
                            fluid.put("min", p.pick(List.of("1rem", "12px", "2em")));
                        }
                        if (p.chance(70)) {
                            fluid.put("max", p.pick(List.of("3rem", "40px")));
                        }
                    }
                    if (p.chance(30)) {
                        args.addObject().putObject("typography").put("fluid", p.chance(70));
                    }
                }
                case 1 -> {
                    fn = "wp_get_typography_value_and_unit";
                    args.add(p.pick(List.of("1.5rem", "24px", "2em", "1.25", "3vw", "x", "-1px", "0.5REM")));
                    if (p.chance(50)) {
                        ObjectNode options = args.addObject();
                        options.put("coerce_to", p.pick(List.of("rem", "px", "")));
                        if (p.chance(50)) {
                            options.put("root_size_value", p.pick(List.of(16, 10, 20)));
                        }
                    }
                }
                case 2 -> {
                    fn = "wp_get_computed_fluid_typography_value";
                    ObjectNode a = args.addObject();
                    a.put("minimum_viewport_width", p.pick(List.of("320px", "20rem", "768px")));
                    a.put("maximum_viewport_width", p.pick(List.of("1600px", "75rem", "1200px")));
                    a.put("minimum_font_size", p.pick(List.of("1rem", "14px", "1.25em")));
                    a.put("maximum_font_size", p.pick(List.of("2rem", "36px", "3rem")));
                    if (p.chance(30)) {
                        a.put("scale_factor", 1);
                    } else {
                        a.put("scale_factor", p.pick(List.of(1.5, 0.75)));
                    }
                }
                case 3 -> {
                    fn = "wp_get_layout_style";
                    args.add(p.pick(List.of(".wp-container-core-group-is-layout-1", ".x", ".wp-block-columns")));
                    ObjectNode layout = layout(p, List.of("constrained", "flex", "grid", "default"));
                    args.add(layout);
                    args.add(p.chance(70));
                    args.add(p.chance(60) ? gap(p) : OracleJson.MAPPER.nullNode());
                    args.add(p.chance(15));
                    args.add(p.pick(List.of("0.5em", "1.25rem", "24px")));
                    args.add(p.chance(30) ? TextNode.valueOf("1em") : OracleJson.MAPPER.nullNode());
                }
                case 4 -> {
                    fn = "wp_sanitize_block_gap_value";
                    args.add(
                            p.chance(50)
                                    ? gap(p)
                                    : TextNode.valueOf(p.pick(List.of(
                                            "1em", "var:preset|spacing|40", "x;y", "calc(1px + 2px)", "", "0"))));
                }
                case 5 -> {
                    fn = "WP_Theme_JSON::get_viewport_media_queries";
                    ObjectNode settings = args.addObject();
                    ObjectNode viewport =
                            viewportThemeJson(random).path("settings").get("viewport") instanceof ObjectNode o
                                    ? o
                                    : OracleJson.MAPPER.createObjectNode();
                    settings.setAll(viewport);
                    args.addObject().put("include_desktop", p.chance(50));
                }
                case 6 -> {
                    fn = "wp_build_state_selector";
                    args.add(p.pick(List.of(".wp-states-1a2b3c4d", ".wp-elements-3")));
                    args.add(p.pick(List.of(
                            ".wp-block-button .wp-block-button__link",
                            "p",
                            ".wp-block-group",
                            "a, button",
                            ".wp-block-navigation .wp-block-navigation-item",
                            "")));
                    args.add(p.pick(List.of(":hover", ":focus", ":focus-visible", ":active")));
                }
                case 7 -> {
                    fn = "wp_normalize_state_preset_vars";
                    ObjectNode style = OracleJson.MAPPER.createObjectNode();
                    colors(p, OracleJson.MAPPER.createObjectNode(), style, true);
                    spacing(p, style, true);
                    border(p, OracleJson.MAPPER.createObjectNode(), style);
                    args.add(style);
                }
                case 8 -> {
                    fn = "wp_get_block_style_variation_name_from_class";
                    args.add(p.pick(List.of(
                            "is-style-rounded",
                            "wp-block-image is-style-rounded size-large",
                            "is-style-section-1 alignwide",
                            "my-class is-style-default is-style-x",
                            "is-style-fancy--2",
                            "")));
                }
                case 9 -> {
                    fn = "WP_Theme_JSON::process_blocks_custom_css";
                    args.add(customCss(p));
                    args.add(p.pick(List.of(".wp-custom-css-1a2b3c", ".wp-block-group", "p.x, .y")));
                }
                case 10 -> {
                    fn = "wp_get_child_layout_style_rules";
                    args.add(".wp-container-content-1");
                    ObjectNode child = OracleJson.MAPPER.createObjectNode();
                    childLayout(p, child, p.pick(List.of("flex", "grid")));
                    args.add(
                            child.has("layout")
                                    ? child.get("layout")
                                    : OracleJson.MAPPER.createObjectNode().put("selfStretch", "fill"));
                    if (p.chance(50)) {
                        args.addObject().put("minimumColumnWidth", p.pick(List.of("12rem", "10.5rem", "200px")));
                    }
                }
                case 11 -> {
                    fn = "qw_supports_duotone_svg";
                    args.add(p.pick(List.of("wp-duotone-ffffff-000000-1", "wp-duotone-grayscale")));
                    ArrayNode colors = args.addArray();
                    colors.add(p.pick(
                            List.of("#000000", "#111111", "rgb(0, 0, 255)", "#f00", "red", "hsl(120deg 100% 25%)")));
                    colors.add(p.pick(List.of("#ffffff", "#eeeeee", "#00ff0080", "rgba(100%, 0%, 0%, 50%)")));
                    if (p.chance(20)) {
                        colors.add("#888888");
                    }
                }
                default -> {
                    fn = "WP_Theme_JSON::scope_selector";
                    args.add(p.pick(List.of(".wp-custom-css-1", ".a", ".x .y")));
                    args.add(p.pick(List.of("p", "a:hover, b", "& .c", ":root", "h1,h2")));
                }
            }
            in.put("fn", fn);
            in.set("args", args);
            return in;
        };
    }

    // full classic pages

    /** A single post's page on the classic harness theme whose content is a generated post of core blocks. */
    static Gen<ObjectNode> supportsPageCase() {
        return random -> {
            ObjectNode in = OracleJson.MAPPER.createObjectNode();
            ObjectNode post = in.putObject("post");
            post.put("ID", 1);
            post.put("post_title", "Hello");
            StringBuilder content = new StringBuilder(supportsPost(random, "qwclassic", SupportsMix.CONTENT));
            if (random.nextInt(4) == 0) {
                content.append("\n\n").append(classicText(4, List.of()).next(random));
            }
            if (random.nextInt(4) == 0) {
                content.insert(0, supportsPost(random, "qwclassic", SupportsMix.PRESETS) + "\n\n");
            }
            post.put("post_content", content.toString());
            if (random.nextInt(4) == 0) {
                in.put("secure", true);
            }
            return in;
        };
    }
}
