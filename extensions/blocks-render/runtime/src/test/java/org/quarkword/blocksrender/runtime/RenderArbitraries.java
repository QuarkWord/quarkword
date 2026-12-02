package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Generators of the render parity tier's generated families: block trees over the harness block types, classic text
 * (texturize, autop and smilies material), the driver's test shortcodes and the core ones, image and iframe tags over
 * the attachment fixtures of {@code render-fixtures.json}, URLs alone on a line for autoembed, and the case inputs of
 * each driver function built from them. The pieces are the shapes WordPress and QuarkWord are known to agree on: the
 * generators leave out the inputs of the README's deliberate differences (oversized inputs, PHP type errors, the
 * core blocks M3f ships, {@code playlist}, attribute JSON that lib-wp-blocks writes differently).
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
                // no core/heading: its style handle is M3f's (README D9)
                switch (random.nextInt(5)) {
                    case 0 -> paragraph(random, palette, out);
                    case 1 -> out.append("<!-- wp:more --><!--more--><!-- /wp:more -->");
                    case 2 ->
                        out.append("<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"x.jpg\" alt=\"\"/>"
                                + "</figure><!-- /wp:image -->");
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
     * and the core style handle the harness pipeline lacks (README D1, D9).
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

    // --- the full chains (the M3c formatting chains with blocks) -----------------------------------------------------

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
}
