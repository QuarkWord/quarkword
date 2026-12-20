package org.quarkword.coreblocks.deployment;

import static org.quarkword.testing.gen.Gens.elements;
import static org.quarkword.testing.gen.Gens.lists;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.random.RandomGenerator;
import org.quarkword.coreblocks.runtime.ClasspathCoreAssetData;
import org.quarkword.testing.gen.Gen;

/**
 * The generated families of the markup comparison: saved post content around one core block each, drawn with a fixed
 * seed per family ({@code core-blocks-<family>}). Each family is a public generator named after it.
 */
public final class MarkupArbitraries {

    private MarkupArbitraries() {}

    /**
     * Paragraph blocks as saved content holds them, and as hand edits and imports leave them: one to three blocks, each
     * with or without attributes, its first {@code p} after other tags, text or comments, with any class attribute
     * (none, empty, quoted or not, already holding the block's class), more {@code p} elements inside or after it,
     * character references, and empty or void blocks.
     */
    public static Gen<String> paragraph() {
        Gen<String> attributes = elements(
                "",
                " {}",
                " {\"className\":\"c\"}",
                " {\"className\":\"wp-block-paragraph x\"}",
                " {\"align\":\"center\"}",
                " {\"dropCap\":true}",
                " {\"anchor\":\"p1\"}",
                " {\"className\":\"a\",\"anchor\":\"b\",\"align\":\"right\"}",
                " {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#ff0000\"}}}}}",
                " {\"backgroundColor\":\"vivid-red\"}",
                " {\"fontSize\":\"large\"}");
        Gen<String> lead = elements(
                "",
                "",
                "",
                "<span>s</span>",
                "<!-- c -->",
                "text ",
                "<br>",
                "<div>",
                "<pre>x</pre>",
                "<img src=\"x\">",
                "<pa>",
                "<p-x>",
                "&lt;p&gt;",
                "<P>",
                "<template><p>t</p></template>");
        Gen<String> start = elements(
                "<p>",
                "<p>",
                "<p class=\"x\">",
                "<p class=\"\">",
                "<p class='y z'>",
                "<p class=w>",
                "<p CLASS=\"u\">",
                "<p class=\"wp-block-paragraph\">",
                "<p class=\"x wp-block-paragraph-x\">",
                "<p id=\"a\" class=\"x\" data-v=\"1\">",
                "<p class=\"a\" class=\"b\">",
                "<p class=\"&amp;&quot;\">",
                "<p\tclass=\"t\"\n>",
                "<p/>",
                "<p data-class=\"x\">");
        Gen<String> text = elements(
                "a",
                "",
                "&amp;",
                "&#8217;",
                "&nbsp;b",
                "<em>e</em>",
                "<a href=\"http://example.org/\">l</a>",
                "<p>n</p>",
                "éè",
                "x<br/>y",
                "0",
                "<!-- wp:x -->",
                "<b");
        Gen<String> tail = elements("", "", "", "<p>b</p>", "<p class=\"q\">c</p>", " t", "<div>d</div>");
        Gen<String> body = random -> lead.next(random)
                + start.next(random)
                + text.next(random)
                + (random.nextInt(5) == 0 ? "" : "</p>")
                + tail.next(random);
        return blocks("paragraph", attributes, body);
    }

    /**
     * Heading blocks: one to three, each with or without attributes, its first heading tag (any level, any case, with
     * any class attribute) after other tags, text or comments, look-alike tags ({@code h7}, {@code h1-x}, {@code
     * header}), headings inside {@code template} or a comment, a second heading after it, and empty or void blocks.
     */
    public static Gen<String> heading() {
        Gen<String> attributes = elements(
                "",
                " {}",
                " {\"level\":3}",
                " {\"level\":1,\"className\":\"c\"}",
                " {\"className\":\"wp-block-heading x\"}",
                " {\"textAlign\":\"center\"}",
                " {\"anchor\":\"h1\"}",
                " {\"fontSize\":\"large\",\"backgroundColor\":\"vivid-red\"}",
                " {\"style\":{\"typography\":{\"fontStyle\":\"italic\"}}}",
                " {\"level\":\"2\"}");
        Gen<String> lead = elements(
                "",
                "",
                "",
                "<span>x</span>",
                "<!-- c -->",
                "text ",
                "<p>p</p>",
                "<h7>s</h7>",
                "<h1-x>",
                "<header>",
                "<hgroup>",
                "<!-- <h2>c</h2> -->",
                "<template><h2>t</h2></template>",
                "<textarea><h3>t</h3></textarea>",
                "&lt;h2&gt;",
                "</h2>");
        Gen<String> level = elements("1", "2", "3", "4", "5", "6");
        Gen<String> start = elements(
                "<h%s>",
                "<h%s>",
                "<h%s class=\"has-x\">",
                "<h%s class=\"\">",
                "<H%s class='y z'>",
                "<h%s class=w>",
                "<h%s class=\"wp-block-heading\">",
                "<h%s id=\"a\" class=\"x\">",
                "<h%s class=\"a\" class=\"b\">",
                "<h%s\tclass=\"t\"\n>",
                "<h%s/>",
                "<h%s data-class=\"x\">");
        Gen<String> text = elements("T", "", "&amp;", "<em>e</em>", "0", "éè", "<a href=\"http://example.org/\">l</a>");
        Gen<String> tail = elements("", "", "", "<h2>u</h2>", "<h1 class=\"q\">v</h1>", " t", "<div>d</div>");
        Gen<String> body = random -> {
            String l = level.next(random);
            return lead.next(random)
                    + start.next(random).replace("%s", l)
                    + text.next(random)
                    + (random.nextInt(5) == 0 ? "" : "</h" + l + ">")
                    + tail.next(random);
        };
        return blocks("heading", attributes, body);
    }

    /**
     * List blocks with their list items: ordered or not, with attributes, a first list tag (any case, any class
     * attribute) after other tags, look-alike tags ({@code menu}, {@code dl}, {@code ol-x}), list blocks nested in
     * items, items with text, and empty or void blocks.
     */
    public static Gen<String> list() {
        Gen<String> attributes = elements(
                "",
                " {}",
                " {\"ordered\":true}",
                " {\"ordered\":true,\"start\":3,\"reversed\":true}",
                " {\"className\":\"c\"}",
                " {\"className\":\"wp-block-list\"}",
                " {\"fontSize\":\"small\"}",
                " {\"ordered\":\"yes\"}");
        Gen<String> lead = elements(
                "",
                "",
                "",
                "<span>x</span>",
                "<!-- c -->",
                "text ",
                "<menu>",
                "<dl><dt>d</dt></dl>",
                "<ol-x>",
                "<template><ul></ul></template>",
                "<!-- <ol> -->");
        Gen<String> open = elements(
                "ul",
                "ul",
                "ol",
                "ol",
                "UL",
                "ul class=\"x\"",
                "ol class=''",
                "ul class=wp-block-list",
                "ol start=\"2\" class=\"a b\"",
                "ul class=\"a\" class=\"b\"");
        Gen<String> item = elements(
                "<!-- wp:list-item --><li>a</li><!-- /wp:list-item -->",
                "<!-- wp:list-item --><li>&amp; <em>b</em></li><!-- /wp:list-item -->",
                "<!-- wp:list-item /-->",
                "<li>free</li>",
                "<!-- wp:list-item {\"className\":\"i\"} --><li class=\"i\">c</li><!-- /wp:list-item -->");
        Gen<String> nested = random -> {
            String tag = random.nextBoolean() ? "ul" : "ol";
            String attrs = tag.equals("ol") ? " {\"ordered\":true}" : "";
            return "<!-- wp:list-item --><li>n<!-- wp:list" + attrs + " --><" + tag + ">" + item.next(random) + "</"
                    + tag + "><!-- /wp:list --></li><!-- /wp:list-item -->";
        };
        Gen<String> body = random -> {
            String tag = open.next(random);
            int space = tag.indexOf(' ');
            String name = (space < 0 ? tag : tag.substring(0, space)).toLowerCase(Locale.ROOT);
            StringBuilder out =
                    new StringBuilder(lead.next(random)).append('<').append(tag).append('>');
            int items = random.nextInt(4);
            for (int i = 0; i < items; i++) {
                out.append(random.nextInt(4) == 0 ? nested.next(random) : item.next(random));
            }
            if (random.nextInt(6) != 0) {
                out.append("</").append(name).append('>');
            }
            return out.toString();
        };
        return blocks("list", attributes, body);
    }

    /**
     * Details blocks, open or closed by every kind of saved {@code showContent} (booleans, numbers, texts, lists,
     * objects, null), around images written in every way a tag can be ({@code IMG}, self-closed, with a
     * {@code fetchpriority} of their own, without a value, look-alikes, inside comments, {@code template} or
     * {@code textarea}) and inner paragraph blocks.
     */
    public static Gen<String> details() {
        Gen<String> show = elements(
                "",
                "",
                " {}",
                " {\"showContent\":true}",
                " {\"showContent\":false}",
                " {\"showContent\":\"yes\"}",
                " {\"showContent\":\"\"}",
                " {\"showContent\":\"0\"}",
                " {\"showContent\":\"false\"}",
                " {\"showContent\":\"0.0\"}",
                " {\"showContent\":0}",
                " {\"showContent\":1}",
                " {\"showContent\":0.0}",
                " {\"showContent\":null}",
                " {\"showContent\":[]}",
                " {\"showContent\":[0]}",
                " {\"showContent\":{}}",
                " {\"showContent\":false,\"summary\":\"s\",\"className\":\"c\"}");
        Gen<String> image = elements(
                "<img src=\"x\">",
                "<img src=x fetchpriority=high>",
                "<IMG SRC=\"x\" FETCHPRIORITY=\"auto\">",
                "<img src=\"x\"/>",
                "<img fetchpriority>",
                "<img fetchpriority=\"low\" src=\"x\">",
                "<img>",
                "<image src=x>",
                "<imgx src=x>",
                "<picture><source srcset=\"x\"><img src=\"x\"></picture>",
                "<!-- <img src=x> -->",
                "<template><img src=x></template>",
                "<textarea><img src=x></textarea>",
                "<p>t</p>",
                "<!-- wp:paragraph --><p>i<img src=\"y\"></p><!-- /wp:paragraph -->",
                "&lt;img&gt;");
        Gen<String> open = elements(
                "<details class=\"wp-block-details\">",
                "<details class=\"wp-block-details\" open>",
                "<details>",
                "<div>");
        Gen<String> body = random -> {
            String opener = open.next(random);
            StringBuilder out = new StringBuilder(opener).append("<summary>S</summary>");
            int images = random.nextInt(4);
            for (int i = 0; i < images; i++) {
                out.append(image.next(random));
            }
            if (random.nextInt(6) != 0) {
                out.append(opener.startsWith("<div") ? "</div>" : "</details>");
            }
            return out.toString();
        };
        return blocks("details", show, body);
    }

    /**
     * Shortcode blocks as saved: lines of text with shortcodes, blank lines, carriage returns, block tags,
     * {@code pre} sections, comments and character references, white space only, {@code 0}, and void blocks.
     */
    public static Gen<String> shortcode() {
        Gen<String> line = elements(
                "[yr]",
                "[gallery ids=\"1,2\"]",
                "line two",
                "",
                "",
                "  ",
                "\r",
                "<div>d</div>",
                "<pre>a\n\nb</pre>",
                "<!-- c -->",
                "&amp; &lt;",
                "0",
                "<br>",
                "<p>p</p>",
                "x\ty",
                "<blockquote>q</blockquote>");
        Gen<String> body = random -> {
            StringBuilder out = new StringBuilder(random.nextBoolean() ? "\n" : "");
            int lines = random.nextInt(5);
            for (int i = 0; i < lines; i++) {
                out.append(line.next(random)).append('\n');
            }
            return out.toString();
        };
        return blocks("shortcode", elements("", "", " {}", " {\"text\":\"x\"}"), body);
    }

    /**
     * Button blocks: saved widths of every kind WordPress writes as given (percentages in every number form, the
     * button's and unknown dimension presets, lengths, functions, numbers and booleans, falsy values, values that close
     * the attribute but stay one declaration), around wrappers with or without the block's class and a saved style, and
     * content that makes a button empty (no link, an empty link, comments only) or not (text, an image, a button
     * element, a funky comment). Widths that add a declaration are hand cases of their own.
     */
    public static Gen<String> button() {
        Gen<String> width = elements(
                "\"50%\"",
                "\"25%\"",
                "\"75%\"",
                "\"100%\"",
                "\"33.3%\"",
                "\"50.0%\"",
                "\" 50%\"",
                "\"1e2%\"",
                "\"abc%\"",
                "\"-5%\"",
                "\"%\"",
                "\"var:preset|dimension|25\"",
                "\"var:preset|dimension|50\"",
                "\"var:preset|dimension|100\"",
                "\"var:preset|dimension|half-ish\"",
                "\"var:preset|dimension|wideBox\"",
                "\"var:preset|dimension|nope\"",
                "\"var:preset|dimension|x%\"",
                "\"var:preset|dimension|A B\"",
                "\"var:preset|dimension|\"",
                "\"var:preset|spacing|50\"",
                "\"200px\"",
                "\"1.5em\"",
                "\"calc(1px + 2px)\"",
                "\"var(--x)\"",
                "\"fit-content\"",
                "\"1px !important\"",
                "\"\\\"><x\"",
                "\"0.0\"",
                "50",
                "50.5",
                "0",
                "true",
                "false",
                "null",
                "\"0\"",
                "\"\"",
                "[]",
                "{}");
        Gen<String> other = elements(
                "",
                "",
                ",\"className\":\"c\"",
                ",\"tagName\":\"button\"",
                ",\"width\":50",
                ",\"textAlign\":\"center\"");
        Gen<String> attributes = random -> {
            int kind = random.nextInt(6);
            if (kind == 0) {
                return "";
            }
            if (kind == 1) {
                return " {\"tagName\":\"button\"}";
            }
            if (kind == 2) {
                return " {\"style\":{\"dimensions\":\"x\"}}";
            }
            return " {\"style\":{\"dimensions\":{\"width\":" + width.next(random) + "}}" + other.next(random) + "}";
        };
        Gen<String> wrapper = elements(
                "<div class=\"wp-block-button\">",
                "<div class=\"wp-block-button\">",
                "<div class=\"wp-block-button\" style=\"margin:0\">",
                "<div class=\"wp-block-button\" style=\"\">",
                "<div class=\"wp-block-button\" style=\"0\">",
                "<div class=\"wp-block-button\" style>",
                "<div style=\"color:red;\" class=\"x wp-block-button\">",
                "<div class=\"wp-block-button has-custom-width wp-block-button__width-50\">",
                "<div class=\"x\">",
                "<div class=\"WP-BLOCK-BUTTON\">",
                "<p class=\"wp-block-button\">x</p><div class=\"wp-block-button\">");
        Gen<String> inner = elements(
                "<a class=\"wp-block-button__link wp-element-button\">Go</a>",
                "<a class=\"wp-block-button__link wp-element-button\">Go</a>",
                "<a class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/\">Go</a>",
                "<a class=\"wp-block-button__link\"></a>",
                "<a class=\"wp-block-button__link\"><!-- x --></a>",
                "<a class=\"wp-block-button__link\"> </a>",
                "<a class=\"wp-block-button__link\"><img src=\"x\"></a>",
                "<button type=\"button\" class=\"wp-block-button__link\">Go</button>",
                "<button></button>",
                "<span>Go</span>",
                "Go",
                "",
                "<a><a>x</a></a>",
                "<a></3></a>",
                "<a><!x></a>",
                "<A>Go</A>",
                "<a>text",
                "<!-- c --><a>Go</a>");
        Gen<String> body = random -> {
            return wrapper.next(random) + inner.next(random) + (random.nextInt(6) == 0 ? "" : "</div>");
        };
        return blocks("button", attributes, body);
    }

    /**
     * File and video blocks, half each. File blocks: every saved form of {@code displayPreview} (booleans, numbers, the
     * texts the boolean schema takes and one it rejects, null, a list), a wrapper or none, and objects with any
     * label (none, without a value, empty, {@code "0"}, {@code PDF embed} in either case, text with references, a
     * hostile one), in upper case, first or second, with links and comments around them. Video blocks: ids that name
     * no attachment (text, float, zero, negative, a boolean, a number no test stores), around a lower- or upper-case
     * {@code video} tag, the text {@code <video} in a paragraph, a comment or an unfinished tag, and saved styles and
     * dimensions.
     */
    public static Gen<String> file() {
        Gen<String> preview = elements(
                "true",
                "true",
                "true",
                "false",
                "1",
                "0",
                "\"1\"",
                "\"0\"",
                "\"true\"",
                "\"false\"",
                "\"yes\"",
                "\"\"",
                "null",
                "[1]",
                "{}");
        Gen<String> fileAttributes = random -> {
            int kind = random.nextInt(8);
            if (kind == 0) {
                return "";
            }
            String id = random.nextBoolean() ? "" : "\"id\":9,\"href\":\"http://example.org/doc.pdf\",";
            return " {" + id + "\"displayPreview\":" + preview.next(random) + "}";
        };
        Gen<String> label = elements(
                "",
                "",
                " aria-label=\"doc\"",
                " aria-label",
                " aria-label=\"\"",
                " aria-label=\"0\"",
                " aria-label=\" \"",
                " aria-label=\"PDF embed\"",
                " aria-label=\"pdf embed\"",
                " ARIA-LABEL=\"Doc\"",
                " aria-label=\"a &amp; b &#8217;\"",
                " aria-label=\"&quot;&gt;&lt;script&gt;\"",
                " aria-label='x\"y'",
                " aria-label=\"x\" aria-label=\"y\"");
        Gen<String> objectOpen = elements(
                "<object data=\"http://example.org/doc.pdf\" type=\"application/pdf\"",
                "<object",
                "<object class=\"wp-block-file__embed\" style=\"width:100%;height:600px\"",
                "<OBJECT",
                "<object hidden=\"no\" data-wp-bind--hidden=\"x\"");
        Gen<String> object = random -> objectOpen.next(random) + label.next(random) + "></object>";
        Gen<String> other = elements(
                "",
                "",
                "<a href=\"http://example.org/doc.pdf\">doc</a>",
                "<a href=\"http://example.org/doc.pdf\" class=\"wp-block-file__button wp-element-button\" download>"
                        + "Download</a>",
                "<!-- <object> -->",
                "text",
                "<p>&lt;object</p>");
        Gen<String> wrapper = elements(
                "<div class=\"wp-block-file\">",
                "<div class=\"wp-block-file\">",
                "<div data-wp-interactive=\"other\" class=\"wp-block-file\">",
                "<DIV CLASS=\"wp-block-file x\">",
                "<!-- c --><div class=\"wp-block-file\">",
                "");
        Gen<String> fileBody = random -> {
            String open = wrapper.next(random);
            StringBuilder inner = new StringBuilder(other.next(random));
            int objects = random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(2);
            for (int i = 0; i < objects; i++) {
                inner.append(object.next(random)).append(other.next(random));
            }
            return open + inner + (open.isEmpty() ? "" : "</div>");
        };
        Gen<String> id =
                elements("1999999999", "1999999999", "\"11\"", "11.0", "1.1e1", "0", "-11", "true", "null", "[11]");
        Gen<String> videoAttributes = random -> random.nextInt(6) == 0 ? "" : " {\"id\":" + id.next(random) + "}";
        Gen<String> videoTag = elements(
                "<video controls src=\"http://example.org/v.mp4\"></video>",
                "<video controls src=\"http://example.org/v.mp4\"></video>",
                "<video controls style=\"width:50%\" src=\"x\"></video>",
                "<video style controls></video>",
                "<video width=\"10\" height=\"20\" controls></video>",
                "<VIDEO controls src=\"x\"></VIDEO>",
                "<video-x></video-x><VIDEO src=\"x\"></VIDEO>",
                "<p>&lt;video</p>",
                "<!-- <video --><span></span>",
                "<video",
                "<video src=a></video><video src=b></video>",
                "");
        Gen<String> videoBody = random -> "<figure class=\"wp-block-video\">" + videoTag.next(random)
                + (random.nextInt(4) == 0 ? "<figcaption class=\"wp-element-caption\">c</figcaption>" : "")
                + "</figure>";
        Gen<String> files = blocks("file", fileAttributes, fileBody);
        Gen<String> videos = blocks("video", videoAttributes, videoBody);
        return random -> random.nextBoolean() ? files.next(random) : videos.next(random);
    }

    /**
     * Icon blocks: every icon of WordPress's icon library by name, and names it does not hold (no prefix, another case,
     * white space, a path, a number, a list); text, background and border colours as presets (named, empty,
     * {@code "0"}, hostile slugs) and custom values (lengths, presets, values the schema or the style engine rejects);
     * border radius, style, width and sides, padding and width in every saved form; rotations as integers, floats,
     * numeric texts and values the number schema rejects; flips in every form the boolean schema takes or rejects;
     * labels; and the wrapper's class name, alignment, anchor and margin. Each block is void, empty or around saved
     * markup the render replaces.
     */
    public static Gen<String> icon() {
        List<String> names = new ArrayList<>();
        for (String name : new ClasspathCoreAssetData(MarkupArbitraries.class.getClassLoader()).names()) {
            names.add("\"" + name + "\"");
        }
        Gen<String> known = elements(names);
        Gen<String> unknown = elements(
                "\"core/nope\"",
                "\"arrow-left\"",
                "\"core/ARROW-LEFT\"",
                "\"core/arrow-left \"",
                "\" core/arrow-left\"",
                "\"core/\"",
                "\"\"",
                "\"0\"",
                "\"core/../arrow-left\"",
                "\"social/wordpress\"",
                "5",
                "true",
                "null",
                "[\"core/arrow-left\"]",
                "{}");
        Gen<String> name = random -> random.nextInt(6) == 0 ? unknown.next(random) : known.next(random);
        Gen<String> slug = elements(
                "\"vivid-red\"",
                "\"black\"",
                "\"white\"",
                "\"Black Bg\"",
                "\"a b\\\"x\"",
                "\"\"",
                "\"0\"",
                "\"x_y\"",
                "\"vividRed2\"",
                "5",
                "null",
                "[\"x\"]");
        Gen<String> colour = elements(
                "\"#00f\"",
                "\"red\"",
                "\"rgb(1, 2, 3)\"",
                "\"var:preset|color|vivid-red\"",
                "\"var:preset|color|a b\"",
                "\"var(--x)\"",
                "\"\"",
                "\"0\"",
                "\"#0f0;}x{\"",
                "\"url(x)\"",
                "5",
                "true",
                "null",
                "[\"red\"]");
        Gen<String> length = elements(
                "\"4px\"",
                "\"1em\"",
                "\"0\"",
                "\"\"",
                "\"var:preset|spacing|20\"",
                "\"var:preset|spacing|x y\"",
                "\"calc(1px + 2px)\"",
                "\"1px;}x{\"",
                "\"1px\\\"><x\"",
                "\"-1px\"",
                "5",
                "0",
                "true",
                "null",
                "[\"1px\"]");
        Gen<String> borderStyle = elements("\"solid\"", "\"dashed\"", "\"none\"", "\"\"", "\"x;y\"", "1");
        Gen<String> side = random -> "{"
                + members(
                        random,
                        List.of(
                                "\"color\":" + colour.next(random),
                                "\"width\":" + length.next(random),
                                "\"style\":" + borderStyle.next(random)))
                + "}";
        Gen<String> radius = random -> switch (random.nextInt(3)) {
            case 0 -> length.next(random);
            case 1 ->
                "{"
                        + members(
                                random,
                                List.of(
                                        "\"topLeft\":" + length.next(random),
                                        "\"topRight\":" + length.next(random),
                                        "\"bottomLeft\":" + length.next(random),
                                        "\"bottomRight\":" + length.next(random)))
                        + "}";
            default -> elements("\"x\"", "[]", "null").next(random);
        };
        Gen<String> border = random -> random.nextInt(8) == 0
                ? elements("\"x\"", "[\"a\"]", "null", "{}").next(random)
                : "{"
                        + members(
                                random,
                                List.of(
                                        "\"color\":" + colour.next(random),
                                        "\"radius\":" + radius.next(random),
                                        "\"style\":" + borderStyle.next(random),
                                        "\"width\":" + length.next(random),
                                        "\"top\":" + side.next(random),
                                        "\"right\":" + side.next(random),
                                        "\"bottom\":" + side.next(random),
                                        "\"left\":" + side.next(random)))
                        + "}";
        Gen<String> sides = random -> random.nextBoolean()
                ? length.next(random)
                : "{"
                        + members(
                                random,
                                List.of(
                                        "\"top\":" + length.next(random),
                                        "\"right\":" + length.next(random),
                                        "\"bottom\":" + length.next(random),
                                        "\"left\":" + length.next(random)))
                        + "}";
        Gen<String> style = random -> random.nextInt(10) == 0
                ? elements("\"x\"", "[]", "null", "{\"color\":\"red\"}").next(random)
                : "{"
                        + members(
                                random,
                                List.of(
                                        "\"color\":{"
                                                + members(
                                                        random,
                                                        List.of(
                                                                "\"text\":" + colour.next(random),
                                                                "\"background\":" + colour.next(random),
                                                                "\"gradient\":\"linear-gradient(red,blue)\""))
                                                + "}",
                                        "\"border\":" + border.next(random),
                                        "\"spacing\":{"
                                                + members(
                                                        random,
                                                        List.of(
                                                                "\"padding\":" + sides.next(random),
                                                                "\"margin\":" + sides.next(random),
                                                                "\"blockGap\":" + length.next(random)))
                                                + "}",
                                        "\"dimensions\":{"
                                                + members(
                                                        random,
                                                        List.of(
                                                                "\"width\":" + length.next(random),
                                                                "\"height\":" + length.next(random),
                                                                "\"minHeight\":" + length.next(random)))
                                                + "}",
                                        "\"typography\":{\"fontSize\":\"9px\"}",
                                        "\"shadow\":\"0 0 1px red\""))
                        + "}";
        Gen<String> rotation = elements(
                "90",
                "180",
                "270",
                "-90",
                "0",
                "45.7",
                "0.9",
                "-0.5",
                "1e30",
                "9223372036854775808",
                "\"90\"",
                "\" 90\"",
                "\"90 \"",
                "\"-90.9\"",
                "\"1e3\"",
                "\"1e30\"",
                "\"-0\"",
                "\"abc\"",
                "\"0x1A\"",
                "\"90deg\"",
                "true",
                "null",
                "[90]");
        Gen<String> flip = elements(
                "true", "true", "false", "1", "0", "\"true\"", "\"false\"", "\"1\"", "\"0\"", "\"yes\"", "null", "[]");
        Gen<String> label = elements(
                "\"Back\"",
                "\"Back \\\"<x>\"",
                "\"a&amp;b\"",
                "\" \"",
                "\"\"",
                "\"0\"",
                "\"é \\u2028\"",
                "5",
                "null",
                "[\"x\"]");
        Gen<String> other = elements(
                "\"className\":\"extra\"",
                "\"className\":\"a  b wp-block-icon\"",
                "\"className\":\"x\\\"y\"",
                "\"align\":\"center\"",
                "\"align\":\"wide\"",
                "\"align\":\"nope\"",
                "\"anchor\":\"a1\"",
                "\"anchor\":\"\\\"><x\"",
                "\"metadata\":{\"name\":\"n\"}",
                "\"unknown\":1");
        Gen<String> attributes = random -> {
            if (random.nextInt(12) == 0) {
                return "";
            }
            List<String> all = new ArrayList<>();
            all.add("\"icon\":" + name.next(random));
            all.add("\"textColor\":" + slug.next(random));
            all.add("\"backgroundColor\":" + slug.next(random));
            all.add("\"borderColor\":" + slug.next(random));
            all.add("\"style\":" + style.next(random));
            all.add("\"rotation\":" + rotation.next(random));
            all.add("\"flipHorizontal\":" + flip.next(random));
            all.add("\"flipVertical\":" + flip.next(random));
            all.add("\"ariaLabel\":" + label.next(random));
            all.add(other.next(random));
            all.add(other.next(random));
            // the name always comes first and is kept most of the time; the rest are kept one time in three
            String first = random.nextInt(10) == 0 ? "" : all.get(0);
            String rest = members(random, all.subList(1, all.size()));
            return " {" + first + (!first.isEmpty() && !rest.isEmpty() ? "," : "") + rest + "}";
        };
        Gen<String> body = elements("", "<div class=\"wp-block-icon\"><svg></svg></div>", "x", "<p>saved</p>");
        return blocks("icon", attributes, body);
    }

    /**
     * Image blocks without the lightbox, in a classic theme and without attachment reads: ids in every form the number
     * schema takes or rejects, bindings set or not, gallery {@code data-id} values of every scalar kind, captions empty
     * or set as PHP reads them, link destinations, alignment and class names, and saved lightbox settings that keep it
     * off. The figure holds an {@code img} with any {@code src} (missing, without a value, empty, {@code "0"}) and class
     * (holding {@code wp-image-} ids, upper case, references, none), after links or text, and a {@code figcaption}
     * empty, of comments, comment-like tokens or text. A block that would get a {@code data-id} or a binding never has
     * a caption that is cut (WordPress cuts it in the wrong place there; see the module's differences).
     */
    public static Gen<String> image() {
        Gen<String> id = elements(
                "7",
                "7",
                "8",
                "\"8\"",
                "8.5",
                "0",
                "-3",
                "1e3",
                "\" 8\"",
                "9223372036854775807",
                "true",
                "\"abc\"",
                "null",
                "[8]");
        Gen<String> binding = elements(
                "{\"id\":{\"source\":\"core/post-meta\",\"args\":{\"key\":\"x\"}}}",
                "{\"id\":{}}",
                "{\"id\":null}",
                "{\"id\":false}",
                "{\"url\":{}}",
                "\"x\"",
                "[]");
        Gen<String> dataId = elements(
                "5", "\"7\"", "\"123456789\"", "\"x\\\"y\"", "true", "false", "null", "\"\"", "1.5", "\"a&amp;b\"");
        Gen<String> caption =
                elements("\"\"", "\"x\"", "\"0\"", "0", "null", "true", "\" \"", "[]", "{}", "\"<b>Cap</b>\"");
        Gen<String> link = elements("\"none\"", "\"none\"", "\"media\"", "\"attachment\"", "\"custom\"", "5", "null");
        Gen<String> lightbox =
                elements("{\"enabled\":false}", "{}", "{\"allowEditing\":true}", "{\"enabled\":\"true\"}");
        Gen<String> align = elements("\"left\"", "\"right\"", "\"center\"", "\"wide\"", "\"full\"", "\"x\"");
        Gen<String> className = elements("\"is-style-rounded\"", "\"x y\"", "\"\"");
        Gen<String> sizeSlug = elements("\"large\"", "\"full\"", "\"x\\\" y\"");
        Gen<String> src = elements(
                " src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"",
                " src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"",
                " src=\"x\"",
                " src",
                " src=\"\"",
                " src=\"0\"",
                " src=\"&#48;\"",
                " SRC=\" \"",
                "");
        Gen<String> imgClass = elements(
                " class=\"wp-image-7\"",
                " class=\"wp-image-7\"",
                " class=\"wp-image-8\"",
                " class=\"foo wp-image-7 bar wp-image-12 wp-image-\"",
                " class=\"wp-image-80\"",
                " class=\"WP-IMAGE-7 a&#x41;\"",
                " class=\"wp-image-7x\"",
                " class",
                " class=\"\"",
                " class=\"wp-image-7\" class=\"wp-image-9\"",
                "");
        Gen<String> imgRest = elements(
                " alt=\"\"", " alt=\"An &quot;alt&quot;\"", " style=\"object-fit:cover\"", " data-id=\"3\"", "", "");
        Gen<String> img = random -> (random.nextInt(8) == 0 ? "<IMG" : "<img")
                + src.next(random)
                + imgRest.next(random)
                + imgClass.next(random)
                + (random.nextBoolean() ? "/>" : ">");
        Gen<String> before = elements("", "", "", "<a href=\"x\">", "<!-- <img src=x> -->", "text", "<span>s</span>");
        Gen<String> cutCaption = elements(
                "<figcaption class=\"wp-element-caption\"></figcaption>",
                "<figcaption class=\"wp-element-caption\"><!-- c --></figcaption>",
                "<figcaption><![CDATA[x]]><!----></figcaption>",
                "<figcaption><?xml?></figcaption>",
                "<FIGCAPTION></FIGCAPTION >",
                "<figcaption/></figcaption>");
        Gen<String> keptCaption = elements(
                "",
                "",
                "<figcaption class=\"wp-element-caption\">Cap</figcaption>",
                "<figcaption> </figcaption>",
                "<figcaption><br></figcaption>",
                "<figcaption><?x ?></figcaption>",
                "<figcaption><!-- c --> x</figcaption>",
                "<figcaption>");
        Gen<String> after = elements("", "", "", "tail", "<img src=\"b.jpg\">", "<p></p>");
        Gen<String> boundId = elements("8", "12345", "\"8\"", "1e3", "0");
        return random -> {
            List<String> candidates = new ArrayList<>();
            candidates.add("\"id\":" + id.next(random));
            candidates.add("\"sizeSlug\":" + sizeSlug.next(random));
            candidates.add("\"linkDestination\":" + link.next(random));
            candidates.add("\"metadata\":{\"bindings\":" + binding.next(random) + "}");
            candidates.add("\"data-id\":" + dataId.next(random));
            candidates.add("\"caption\":" + caption.next(random));
            candidates.add("\"lightbox\":" + lightbox.next(random));
            candidates.add("\"align\":" + align.next(random));
            candidates.add("\"className\":" + className.next(random));
            String members = members(random, candidates);
            if (random.nextInt(4) == 0) {
                // a set binding with an id the schema takes, after the others so that it wins
                String bound = "\"id\":" + boundId.next(random) + ",\"metadata\":{\"bindings\":{\"id\":{}}}";
                members = members.isEmpty() ? bound : members + "," + bound;
            }
            String attributes = random.nextInt(8) == 0 ? "" : " {" + members + "}";
            boolean edits = members.contains("\"data-id\"") || members.contains("\"bindings\"");
            Gen<String> figcaption = edits || random.nextBoolean() ? keptCaption : cutCaption;
            int alignAt = members.indexOf("\"align\":\"");
            String opener;
            if (alignAt >= 0 && random.nextBoolean()) {
                int from = alignAt + "\"align\":\"".length();
                opener = "<figure class=\"wp-block-image align" + members.substring(from, members.indexOf('"', from))
                        + " size-large\">";
            } else {
                opener = random.nextInt(6) == 0 ? "<figure>" : "<figure class=\"wp-block-image size-large\">";
            }
            String inner = before.next(random) + img.next(random) + (random.nextInt(4) == 0 ? "</a>" : "");
            String body = opener + inner + figcaption.next(random) + after.next(random) + "</figure>";
            int kind = random.nextInt(10);
            String block;
            if (kind == 0) {
                block = "<!-- wp:image" + attributes + " /-->";
            } else if (kind == 1) {
                block = "<!-- wp:image" + attributes + " --><!-- /wp:image -->";
            } else {
                block = "<!-- wp:image" + attributes + " -->" + body + "<!-- /wp:image -->";
            }
            return random.nextInt(4) == 0 ? block + "\n\n" + block : block;
        };
    }

    /**
     * Image blocks with the lightbox, mostly turned on by the saved attribute, on images an author saves or edits by
     * hand: the saved {@code id} (naming no attachment, or none), {@code scale} and {@code linkDestination} in their
     * forms, a figure with any class and style (none, without a value, empty, escaped), an {@code img} inside a link or
     * after other tags, its {@code src}, {@code alt}, {@code class} and {@code style} present, missing, without a value
     * or escaped, a caption, an outer element, a missing figure, and one or two images. Every image holds one
     * {@code img} in lower case whose attribute values hold no {@code >}, {@code $} or backslash, so WordPress's
     * regular expression finds it whole (the other shapes are hand cases).
     */
    public static Gen<String> lightbox() {
        Gen<String> enabled =
                elements("{\"enabled\":true}", "{\"enabled\":true}", "{\"enabled\":true}", "{\"enabled\":false}", "{}");
        Gen<String> id = elements("1999999999", "\"1999999999\"", "0", "null", "\"abc\"", "false", "1.5", "-3");
        Gen<String> scale = elements("\"cover\"", "\"contain\"", "\"\"", "null", "0", "[\"x\"]", "{\"a\":1}", "true");
        Gen<String> link = elements("\"none\"", "\"none\"", "\"media\"", "5", "null");
        Gen<String> opener = elements(
                "<figure class=\"wp-block-image size-large\">",
                "<figure class=\"wp-block-image size-large\">",
                "<figure class=\"wp-block-image\" style=\"margin:0\">",
                "<figure>",
                "<figure class style>",
                "<figure class=\"\" style=\"\">",
                "<figure class=\"a&amp;b wp-block-image\">",
                "<FIGURE class=\"x\">",
                "<figure\nclass='wp-block-image is-style-rounded'>");
        Gen<String> before = elements("", "", "", "<a href=\"x\">", "<span>s</span>", "text ", "<!-- c -->");
        Gen<String> src = elements(
                " src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"",
                " src=\"http://example.org/wp-content/uploads/2026/01/a7.jpg\"",
                " src=x",
                " src=\"a&amp;b\"",
                " src");
        Gen<String> alt = elements(
                "", " alt=\"\"", " alt=\"An alt\"", " alt=\"0\"", " alt", " alt=\"&quot;q&quot; &amp;\"", " alt=\" \"");
        Gen<String> imgClass = elements("", " class=\"wp-image-7\"", " class", " class=\"\"");
        Gen<String> imgStyle = elements("", "", " style=\"object-fit:cover\"", " style");
        Gen<String> end = elements("/>", ">", " />");
        Gen<String> caption = elements(
                "",
                "",
                "<figcaption class=\"wp-element-caption\">Cap</figcaption>",
                "<figcaption>x <b>y</b></figcaption>");
        Gen<String> block = random -> {
            List<String> candidates = new ArrayList<>();
            candidates.add("\"id\":" + id.next(random));
            candidates.add("\"scale\":" + scale.next(random));
            candidates.add("\"linkDestination\":" + link.next(random));
            candidates.add("\"sizeSlug\":\"large\"");
            String members = members(random, candidates);
            String lightbox = "\"lightbox\":" + enabled.next(random);
            members = members.isEmpty() ? lightbox : members + "," + lightbox;
            String lead = before.next(random);
            String img = "<img" + src.next(random) + alt.next(random) + imgClass.next(random) + imgStyle.next(random)
                    + end.next(random);
            String inner = lead + img + (lead.startsWith("<a ") ? "</a>" : "");
            int shape = random.nextInt(12);
            String body;
            if (shape == 0) {
                // no figure
                body = inner;
            } else if (shape == 1) {
                // the img before a figure without one
                body = inner + "<figure class=\"wp-block-image\"><span></span></figure>";
            } else {
                String figure = opener.next(random);
                String closer = figure.startsWith("<FIGURE") ? "</FIGURE>" : "</figure>";
                body = figure + inner + caption.next(random) + closer;
                if (shape == 2) {
                    body = "<div class=\"o\">" + body + "</div>";
                }
            }
            return "<!-- wp:image {" + members + "} -->" + body + "<!-- /wp:image -->";
        };
        return random -> random.nextInt(4) == 0 ? block.next(random) + "\n\n" + block.next(random) : block.next(random);
    }

    /**
     * Gallery blocks as saved content holds them, in a classic theme and without attachment reads: gaps of every form
     * (text, presets, objects, lists, numbers, null, refused characters) for the block and its viewport breakpoints,
     * the attributes the gallery passes to its images, a saved figure, a {@code div} or no wrapper, and zero to three
     * images whose ids take every scalar form (a saved {@code data-id} or none), some with the lightbox turned on
     * (naming ids no test stores), a nested gallery, a caption and text. The dynamic forms render nothing without a
     * post. No figure is shuffled: {@code randomOrder} is on only where the gallery holds at most one image figure.
     */
    public static Gen<String> gallery() {
        Gen<String> gap = elements(
                "\"3px\"",
                "\"0\"",
                "\" 0 \"",
                "\"\"",
                "null",
                "5",
                "true",
                "\"var:preset|spacing|40\"",
                "\"var:preset|spacing|fooBar\"",
                "\"xvar:preset|spacing|4|a b\"",
                "\"var:preset|color|x\"",
                "\"calc(1px + 2px)\"",
                "\"1px;}body{x\"",
                "\"a/*b\"",
                "\"a\\\\b\"",
                "\"a&b\"",
                "\"a=b\"",
                "\"1px;color:red\"",
                "\"x<y\"",
                "\"2em 1em\"",
                "{\"top\":\"1px\",\"left\":\"2em\"}",
                "{\"top\":\"1px\"}",
                "{\"left\":\"0\"}",
                "{\"left\":5}",
                "[\"1px\",\"2px\"]",
                "[]",
                "{}");
        Gen<String> id = elements(
                "7", "8", "\"8\"", "8.5", "0", "-3", "true", "false", "null", "\"\"", "\"a&b<\\\"x\"", "\"a&amp;b\"");
        Gen<String> dataId = elements("\"9\"", "\"x\\\"y\"", "null", "5", "\"\"");
        Gen<String> lightboxId = elements("1999999991", "1999999992", "\"1999999993\"", "null");
        Gen<String> alt =
                elements("alt=\"\"", "alt=\"An alt\"", "alt=\"0\"", "alt", "", "alt=\" \"", "alt=\"a&amp;b\"");
        Gen<String> caption = elements("", "", "<figcaption class=\"wp-element-caption\">Cap</figcaption>");
        Gen<String> image = random -> {
            boolean lightbox = random.nextInt(3) == 0;
            List<String> candidates = new ArrayList<>();
            candidates.add("\"id\":" + (lightbox ? lightboxId : id).next(random));
            candidates.add("\"data-id\":" + dataId.next(random));
            candidates.add("\"sizeSlug\":\"large\"");
            candidates.add("\"linkDestination\":\"none\"");
            String members = members(random, candidates);
            if (lightbox) {
                members = members.isEmpty()
                        ? "\"lightbox\":{\"enabled\":true}"
                        : members + ",\"lightbox\":{\"enabled\":true}";
            } else if (random.nextInt(3) == 0) {
                // the id WordPress's filter reads, last so that it wins
                String more = "\"id\":" + id.next(random);
                members = members.isEmpty() ? more : members + "," + more;
            }
            String attributes = members.isEmpty() ? "" : " {" + members + "}";
            return "<!-- wp:image" + attributes + " --><figure class=\"wp-block-image size-large\"><img src=\""
                    + "http://example.org/wp-content/uploads/2026/01/a7.jpg\" " + alt.next(random)
                    + " class=\"wp-image-7\"/>" + caption.next(random) + "</figure><!-- /wp:image -->";
        };
        Gen<String> opener = elements(
                "<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped\">",
                "<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped\">",
                "<figure class=\"wp-block-gallery alignwide x&amp;y\">",
                "<figure>",
                "<div class=\"wp-block-gallery\" data-x=\"y\">",
                "");
        Gen<String> between = elements("", "", "", "\n", "text", "<p>p</p>", "<!-- c -->");
        Gen<String> other = elements(
                "<!-- wp:paragraph {\"id\":5} --><p>x</p><!-- /wp:paragraph -->",
                "<!-- wp:group --><div class=\"wp-block-group\">"
                        + "<!-- wp:image {\"id\":5} --><figure class=\"wp-block-image\"><img src=\"x\"/></figure>"
                        + "<!-- /wp:image --></div><!-- /wp:group -->",
                "<figure data-wp-key=\"k\"><img src=\"y\"/></figure>");
        Gen<String> breakpoints = random -> {
            StringBuilder out = new StringBuilder();
            for (String breakpoint : List.of("@mobile", "@tablet", "@desktop")) {
                if (random.nextInt(3) == 0) {
                    out.append(",\"")
                            .append(breakpoint)
                            .append("\":{\"spacing\":{\"blockGap\":")
                            .append(gap.next(random))
                            .append("}}");
                }
            }
            return out.toString();
        };
        Gen<String> gallery = random -> {
            List<String> candidates = new ArrayList<>();
            String style = (random.nextBoolean() ? "\"spacing\":{\"blockGap\":" + gap.next(random) + "}" : "\"x\":1")
                    + breakpoints.next(random);
            candidates.add("\"style\":{" + style + "}");
            candidates.add("\"style\":{" + style + "}");
            candidates.add("\"linkTo\":"
                    + elements("\"none\"", "\"media\"", "\"lightbox\"").next(random));
            candidates.add("\"columns\":" + elements("3", "2.5", "0", "9").next(random));
            candidates.add(
                    "\"imageCrop\":" + elements("false", "true", "\"no\"").next(random));
            candidates.add("\"navigationButtonType\":"
                    + elements("\"text\"", "\"both\"", "\"x\"").next(random));
            candidates.add("\"allowResize\":true");
            candidates.add("\"className\":\"extra\"");
            candidates.add("\"dynamicContent\":"
                    + elements("{\"source\":\"core/attached-media\"}", "{\"source\":\"x\"}", "{}", "\"x\"")
                            .next(random));
            int images = random.nextInt(4);
            StringBuilder inner = new StringBuilder();
            for (int i = 0; i < images; i++) {
                inner.append(between.next(random)).append(image.next(random));
            }
            int figures = images;
            if (random.nextInt(5) == 0) {
                String more = other.next(random);
                inner.append(more);
                figures += more.contains("wp-block-image") ? 1 : 0;
            }
            if (random.nextInt(8) == 0) {
                inner.append("<!-- wp:gallery --><figure class=\"wp-block-gallery\">")
                        .append(image.next(random))
                        .append(image.next(random))
                        .append("</figure><!-- /wp:gallery -->");
                figures += 2;
            }
            // a shuffle is random in WordPress too: only where it cannot move anything
            if (figures <= 1 && random.nextInt(3) == 0) {
                candidates.add("\"randomOrder\":true");
            }
            String members = members(random, candidates);
            String attributes = members.isEmpty() ? "" : " {" + members + "}";
            String open = opener.next(random);
            String close = open.isEmpty() ? "" : open.startsWith("<div") ? "</div>" : "</figure>";
            String gcaption = random.nextInt(4) == 0
                    ? "<figcaption class=\"blocks-gallery-caption wp-element-caption\">GC</figcaption>"
                    : "";
            int kind = random.nextInt(10);
            if (kind == 0) {
                return "<!-- wp:gallery" + attributes + " /-->";
            }
            if (kind == 1) {
                return "<!-- wp:gallery" + attributes + " --><!-- /wp:gallery -->";
            }
            return "<!-- wp:gallery" + attributes + " -->" + open + inner + gcaption + close + "<!-- /wp:gallery -->";
        };
        return random ->
                random.nextInt(4) == 0 ? gallery.next(random) + "\n\n" + gallery.next(random) : gallery.next(random);
    }

    /**
     * Accordion and accordion-item blocks as saved: each flag ({@code autoclose}, {@code openByDefault}) in every JSON
     * form, the item, toggle and panel in the editor's markup or in any order, missing, repeated, on other tags, upper
     * case or already holding the directives' attributes, images anywhere (in comments and raw text too), inner
     * heading, panel and paragraph blocks, a nested accordion, items alone, and content that is empty, {@code 0} or
     * white space.
     */
    public static Gen<String> accordion() {
        Gen<String> flag = elements(
                "",
                "true",
                "false",
                "\"yes\"",
                "1",
                "0",
                "\"true\"",
                "\"false\"",
                "\"0\"",
                "\"TRUE\"",
                "2",
                "1.5",
                "null",
                "[]",
                "{}",
                "[true]");
        Gen<String> piece = elements(
                "<div class=\"wp-block-accordion-item\">",
                "<section class=\"wp-block-accordion-item is-open\" data-wp-context=\"old\" id=\"s\">",
                "<h3 class=\"wp-block-accordion-heading\"><button type=\"button\""
                        + " class=\"wp-block-accordion-heading__toggle\">T</button></h3>",
                "<span class=\"wp-block-accordion-heading__toggle\" id=\"t\" aria-controls=\"z\">",
                "<BUTTON CLASS=\"x wp-block-accordion-heading__toggle\">",
                "<div role=\"region\" class=\"wp-block-accordion-panel\">p</div>",
                "<div role=\"region\" class=\"wp-block-accordion-panel\">",
                "<p class=\"wp-block-accordion-panel\" hidden aria-labelledby=\"a\">q</p>",
                "<img class=\"wp-block-accordion-panel\" src=\"i\">",
                "</div>",
                "</div class=\"wp-block-accordion-heading__toggle\">",
                "<img src=x>",
                "<IMG SRC=\"y\" fetchpriority=high>",
                "<img fetchpriority>",
                "<!-- <img src=c> -->",
                "<textarea><img src=t></textarea>",
                "text",
                "<!-- wp:paragraph --><p>a<img src=\"p\"></p><!-- /wp:paragraph -->",
                "<!-- wp:accordion-heading {\"title\":\"H\"} --><h3 class=\"wp-block-accordion-heading\"><button"
                        + " type=\"button\" class=\"wp-block-accordion-heading__toggle\">H</button></h3>"
                        + "<!-- /wp:accordion-heading -->",
                "<!-- wp:accordion-panel --><div role=\"region\" class=\"wp-block-accordion-panel\"><img src=q>"
                        + "</div><!-- /wp:accordion-panel -->",
                "<!-- wp:accordion --><div class=\"wp-block-accordion\"><!-- wp:accordion-item --><div"
                        + " class=\"wp-block-accordion-item\"><b class=\"wp-block-accordion-heading__toggle\">i</b><i"
                        + " class=\"wp-block-accordion-panel\"><img src=n></i></div><!-- /wp:accordion-item --></div>"
                        + "<!-- /wp:accordion -->");
        Gen<String> itemBody = random -> {
            int kind = random.nextInt(10);
            if (kind == 0) {
                return elements("", "0", " ", "\n").next(random);
            }
            if (kind < 5) {
                // as the editor saves it, with pieces around the panel's content
                StringBuilder panel = new StringBuilder();
                int pieces = random.nextInt(3);
                for (int i = 0; i < pieces; i++) {
                    panel.append(piece.next(random));
                }
                return "<div class=\"wp-block-accordion-item\"><!-- wp:accordion-heading --><h3"
                        + " class=\"wp-block-accordion-heading\"><button type=\"button\""
                        + " class=\"wp-block-accordion-heading__toggle\"><span"
                        + " class=\"wp-block-accordion-heading__toggle-title\">Q</span></button></h3>"
                        + "<!-- /wp:accordion-heading --><!-- wp:accordion-panel --><div role=\"region\""
                        + " class=\"wp-block-accordion-panel\">" + panel + "</div><!-- /wp:accordion-panel --></div>";
            }
            StringBuilder out = new StringBuilder();
            int pieces = random.nextInt(7);
            for (int i = 0; i < pieces; i++) {
                out.append(piece.next(random));
            }
            return out.toString();
        };
        Gen<String> item = random -> {
            String value = flag.next(random);
            String attrs = value.isEmpty() ? "" : " {\"openByDefault\":" + value + "}";
            if (random.nextInt(8) == 0) {
                return "<!-- wp:accordion-item" + attrs + " /-->";
            }
            return "<!-- wp:accordion-item" + attrs + " -->" + itemBody.next(random) + "<!-- /wp:accordion-item -->";
        };
        Gen<String> opener = elements(
                "<div role=\"group\" class=\"wp-block-accordion\">",
                "<div role=\"group\" class=\"wp-block-accordion\">",
                "<div role=\"group\">",
                "<section class=\"x wp-block-accordion\" data-wp-interactive=\"y\">",
                "<span>s</span><div class=\"wp-block-accordion\">",
                "<DIV CLASS=\"wp-block-accordion-item\">");
        Gen<String> accordion = random -> {
            String value = flag.next(random);
            String attrs = value.isEmpty() ? "" : " {\"autoclose\":" + value + "}";
            int kind = random.nextInt(10);
            if (kind == 0) {
                return "<!-- wp:accordion" + attrs + " /-->";
            }
            if (kind == 1) {
                return "<!-- wp:accordion" + attrs + " -->"
                        + elements("0", " ", "x").next(random) + "<!-- /wp:accordion -->";
            }
            StringBuilder out = new StringBuilder("<!-- wp:accordion" + attrs + " -->");
            String open = opener.next(random);
            out.append(open);
            int items = random.nextInt(4);
            for (int i = 0; i < items; i++) {
                out.append(item.next(random));
            }
            if (random.nextInt(6) != 0) {
                out.append(open.startsWith("<section") ? "</section>" : "</div>");
            }
            return out.append("<!-- /wp:accordion -->").toString();
        };
        Gen<String> block = random -> random.nextInt(4) == 0 ? item.next(random) : accordion.next(random);
        Gen<String> between = elements("", "", "\n\n", "<p>free</p>");
        return lists(block, 1, 3).flatMap(blocks -> random -> {
            StringBuilder out = new StringBuilder();
            for (String one : blocks) {
                if (!out.isEmpty()) {
                    out.append(between.next(random));
                }
                out.append(one);
            }
            return out.toString();
        });
    }

    /**
     * Tabs as the editor saves them and as hand edits leave them: one or two tabs blocks, sometimes nested in a panel,
     * with tab lists of any number of buttons, panels with and without anchors, ids or the panel class, void and empty
     * blocks, stray panels and lists outside tabs, and saved {@code activeTabIndex} and {@code ariaLabel} values of
     * every JSON type. A tabs anchor that is not empty as PHP reads it is used by one block of a case only, and no
     * anchor holds a character WordPress's attribute escaping changes: QuarkWord differs there on purpose.
     */
    public static Gen<String> tabs() {
        Gen<String> between = elements("", "", "\n\n", "<p>free</p>");
        return random -> {
            Set<String> used = new HashSet<>();
            StringBuilder out = new StringBuilder();
            int blocks = 1 + random.nextInt(2);
            for (int i = 0; i < blocks; i++) {
                if (i > 0) {
                    out.append(between.next(random));
                }
                int kind = random.nextInt(10);
                if (kind == 0) {
                    out.append(tabPanel(random, used, 1));
                } else if (kind == 1) {
                    out.append(tabList(random));
                } else {
                    out.append(tabsBlock(random, used, 0));
                }
            }
            return out.toString();
        };
    }

    /** Tabs anchors: the empty ones may repeat; the others name one block of a case. */
    private static final List<String> TABS_ANCHORS = List.of(
            "",
            "",
            "",
            "\"\"",
            "\"0\"",
            "0",
            "false",
            "null",
            "\"t\"",
            "\"sec one\"",
            "5",
            "true",
            "\"tabs\"",
            "\"/a\"",
            "\"\\u00e9 x\"");

    private static final List<String> EMPTY_ANCHORS = List.of("", "\"\"", "\"0\"", "0", "false", "null");

    private static String tabsBlock(RandomGenerator random, Set<String> used, int depth) {
        String anchor = TABS_ANCHORS.get(random.nextInt(TABS_ANCHORS.size()));
        if (!EMPTY_ANCHORS.contains(anchor) && !used.add(anchor)) {
            anchor = "";
        }
        List<String> members = new ArrayList<>();
        if (!anchor.isEmpty()) {
            members.add("\"anchor\":" + anchor);
        }
        String active = elements("", "", "0", "1", "\"1\"", "1.5", "-1", "\"x\"", "true", "null", "[1]", "\" 2\"")
                .next(random);
        if (!active.isEmpty()) {
            members.add("\"activeTabIndex\":" + active);
        }
        String attributes = members.isEmpty() ? "" : " {" + String.join(",", members) + "}";
        int kind = random.nextInt(12);
        if (kind == 0) {
            return "<!-- wp:tabs" + attributes + " /-->";
        }
        if (kind == 1) {
            return "<!-- wp:tabs" + attributes + " -->"
                    + elements("0", " ", "x").next(random) + "<!-- /wp:tabs -->";
        }
        String id = anchor.startsWith("\"") && anchor.length() > 2 ? " id=" + anchor.replace("\\u00e9", "é") : "";
        StringBuilder out = new StringBuilder("<!-- wp:tabs" + attributes + " -->");
        out.append(elements(
                        "<div" + id + " class=\"wp-block-tabs\">",
                        "<div" + id + " class=\"wp-block-tabs\">",
                        "<div" + id + " class=\"wp-block-tabs\">",
                        "<div class=\"x\">",
                        "<p>a</p><div class=\"wp-block-tabs\" data-wp-context=\"old\">",
                        "<DIV CLASS=\"wp-block-tabs\">")
                .next(random));
        int parts = random.nextInt(8);
        boolean list = parts != 1;
        boolean panels = parts != 2;
        if (parts == 3 && panels) {
            out.append(tabPanels(random, used, depth));
            panels = false;
        }
        if (list) {
            out.append(tabList(random));
        }
        if (panels) {
            out.append(tabPanels(random, used, depth));
        }
        if (parts == 4) {
            out.append(tabPanels(random, used, depth));
        }
        if (random.nextInt(8) != 0) {
            out.append("</div>");
        }
        return out.append("<!-- /wp:tabs -->").toString();
    }

    private static String tabList(RandomGenerator random) {
        String label = elements(
                        "",
                        "",
                        "\"Nav\"",
                        "\"<b>x</b> & \\\"y\\\"\"",
                        "\"0\"",
                        "\"  \"",
                        "5",
                        "\"a\\nb\"",
                        "null",
                        "\"<script>s</script>t\"")
                .next(random);
        String attributes = label.isEmpty() ? "" : " {\"ariaLabel\":" + label + "}";
        if (random.nextInt(10) == 0) {
            return "<!-- wp:tab-list" + attributes + " /-->";
        }
        StringBuilder out = new StringBuilder("<!-- wp:tab-list" + attributes + " -->");
        out.append(elements(
                        "<div role=\"tablist\" class=\"wp-block-tab-list\">",
                        "<div role=\"tablist\" class=\"wp-block-tab-list\">",
                        "<div role=\"tablist\" class=\"wp-block-tab-list\" aria-label=\"old\">",
                        "<button>pre</button><div class=\"x wp-block-tab-list\">",
                        "<div role=\"tablist\">")
                .next(random));
        int buttons = random.nextInt(5);
        for (int i = 0; i < buttons; i++) {
            out.append(elements(
                            "<button type=\"button\" role=\"tab\">T</button>",
                            "<button type=\"button\" role=\"tab\">T</button>",
                            "<button id=\"old\" aria-controls=\"o\">B</button>",
                            "<BUTTON>U</BUTTON>",
                            "<input type=\"button\">",
                            "<span><button>s</button></span>",
                            "<!-- <button>c</button> -->")
                    .next(random));
        }
        out.append("</div>");
        if (random.nextInt(6) == 0) {
            out.append("<button>after</button>");
        }
        return out.append("<!-- /wp:tab-list -->").toString();
    }

    private static String tabPanels(RandomGenerator random, Set<String> used, int depth) {
        StringBuilder out = new StringBuilder("<!-- wp:tab-panels --><div class=\"wp-block-tab-panels\">");
        int panels = random.nextInt(5);
        for (int i = 0; i < panels; i++) {
            if (random.nextInt(8) == 0) {
                out.append("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
            }
            out.append(tabPanel(random, used, depth));
        }
        return out.append("</div><!-- /wp:tab-panels -->").toString();
    }

    private static String tabPanel(RandomGenerator random, Set<String> used, int depth) {
        String anchor = elements("", "", "", "\"p\"", "\"0\"", "\"\"", "7", "true", "false", "2.5", "null", "[]")
                .next(random);
        String attributes = anchor.isEmpty() ? "" : " {\"anchor\":" + anchor + "}";
        int kind = random.nextInt(12);
        if (kind == 0) {
            return "<!-- wp:tab-panel" + attributes + " /-->";
        }
        String id = anchor.equals("\"p\"") ? " id=\"p\"" : "";
        String body = depth < 1 && random.nextInt(8) == 0 ? tabsBlock(random, used, depth + 1) : "<p>P</p>";
        String panel = switch (kind) {
            case 1 -> "text";
            case 2 -> "<section>" + body + "</section>";
            case 3 -> "<section id=\"h\" aria-labelledby=\"old\" class=\"wp-block-tab-panel\">" + body + "</section>";
            case 4 ->
                "<section " + elements("id=\"\"", "id=\"0\"", "id", "ID=\"Up\"").next(random)
                        + " class=\"wp-block-tab-panel\">" + body + "</section>";
            case 5 -> "<b>x</b><section class=\"x wp-block-tab-panel\">" + body + "</section>";
            case 6 -> "<SECTION CLASS=\"wp-block-tab-panel\">" + body + "</SECTION>";
            default ->
                "<section" + id + " role=\"tabpanel\" tabindex=\"0\" class=\"wp-block-tab-panel\">" + body
                        + "</section>";
        };
        return "<!-- wp:tab-panel" + attributes + " -->" + panel + "<!-- /wp:tab-panel -->";
    }

    /**
     * Post date blocks with a literal {@code datetime} and no post: one to three void blocks, each with a date-time in
     * a form PHP's {@code strtotime} and lib-php-date's {@code StrToTime} both read (ISO 8601 and MySQL date-times with
     * or without seconds, a fraction or a zone, the basic form, a date alone, {@code @} times, white space around, edge
     * fields that roll over) or a text both refuse, and a {@code format} drawn from PHP's date letters, backslash
     * escapes and literal characters, empty, or absent (the {@code date_format} option), with the legacy alignment,
     * link colour, {@code isLink}, {@code displayType} and a {@code core/post-data} binding (no value without a post).
     * Texts PHP reads and {@code StrToTime} does not, and {@code human-diff} (the clock is not pinned), are left out.
     */
    public static Gen<String> postDate() {
        Gen<String> two = random -> String.format(Locale.ROOT, "%02d", random.nextInt(100));
        Gen<String> year =
                elements("2026", "2020", "1999", "2000", "1970", "1969", "1000", "2999", "9999", "2038", "0001");
        Gen<String> month = elements("01", "02", "03", "06", "10", "12", "00");
        Gen<String> day = elements("01", "04", "15", "28", "29", "30", "31", "00");
        Gen<String> hour = elements("00", "05", "12", "13", "23", "24");
        Gen<String> minute = elements("00", "06", "30", "59");
        Gen<String> second = elements("00", "07", "59", "60");
        Gen<String> zone = elements(
                "", "", "", "Z", "z", "+02:00", "-05:00", "+0530", "+05", "-1", "+14:00", " +01:00", "+00:00",
                "-12:00");
        Gen<String> readable = random -> {
            String date = year.next(random) + "-" + month.next(random) + "-" + day.next(random);
            String time = hour.next(random) + ":" + minute.next(random);
            String seconds = random.nextBoolean() ? ":" + second.next(random) : "";
            String fraction = random.nextInt(6) == 0 && !seconds.isEmpty() ? "." + two.next(random) : "";
            return switch (random.nextInt(9)) {
                case 0 -> date;
                case 1 -> date + " " + time + seconds + fraction;
                case 2 ->
                    date.replace("-", "") + "T" + time.replace(":", "") + seconds.replace(":", "") + zone.next(random);
                case 3 ->
                    "@"
                            + elements("0", "1", "-5", "1.5", "86400", "1772600767", "-1772600767", "253402300799")
                                    .next(random);
                case 4 -> "  " + date + "T" + time + seconds + zone.next(random) + " ";
                case 5 -> date + "t" + time + seconds + zone.next(random);
                default -> date + "T" + time + seconds + fraction + zone.next(random);
            };
        };
        Gen<String> refused = elements(
                "\"><script>x</script>",
                "abc",
                "",
                "0",
                "1",
                "12",
                "2026-13-01",
                "2026-03-32",
                "2026-03-04T05:60:00",
                "@",
                "@x",
                "-",
                "j",
                "<b>2026</b>");
        Gen<String> datetime = random -> random.nextInt(5) == 0 ? refused.next(random) : readable.next(random);
        Gen<String> letter = elements(
                "d", "D", "j", "l", "N", "S", "w", "z", "W", "F", "m", "M", "n", "t", "L", "o", "Y", "y", "a", "A", "B",
                "g", "G", "h", "H", "i", "s", "u", "v", "e", "I", "O", "P", "p", "T", "Z", "c", "r", "U", "X", "x", " ",
                ", ", "-", "/", ":", "<", "&", "\"", "\\\\", "\\Y", "\\a\\t", "\\\\d", "\\r", "é");
        Gen<String> format = random -> switch (random.nextInt(8)) {
            case 0 -> null;
            case 1 ->
                elements("", "0", "F j, Y", "Y-m-d H:i", "D, d M Y H:i:s \\<\\b\\> T e")
                        .next(random);
            default -> {
                StringBuilder out = new StringBuilder();
                int letters = 1 + random.nextInt(6);
                for (int i = 0; i < letters; i++) {
                    out.append(letter.next(random));
                }
                yield out.toString();
            }
        };
        Gen<String> block = random -> {
            List<String> members = new ArrayList<>();
            if (random.nextInt(8) != 0) {
                members.add("\"datetime\":" + jsonText(datetime.next(random)));
            }
            String f = format.next(random);
            if (f != null) {
                members.add("\"format\":" + jsonText(f));
            }
            for (String optional : List.of(
                    "\"isLink\":true",
                    "\"textAlign\":\"center\"",
                    "\"displayType\":\"modified\"",
                    "\"className\":\"c\"",
                    "\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}",
                    "\"metadata\":{\"bindings\":{\"datetime\":{\"source\":\"core/post-data\","
                            + "\"args\":{\"field\":\"date\"}}}}")) {
                if (random.nextInt(4) == 0) {
                    members.add(optional);
                }
            }
            return "<!-- wp:post-date {" + String.join(",", members) + "} /-->";
        };
        return lists(block, 1, 3).map(blocks -> String.join("\n\n", blocks));
    }

    /**
     * {@code text} as a JSON string as WordPress's block serializer writes it: quotes and backslashes escaped, and
     * {@code -}, {@code <}, {@code >} and {@code &} as Unicode escapes, so the comment delimiter cannot be closed.
     */
    private static String jsonText(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '-' -> out.append("\\u002d");
                case '<' -> out.append("\\u003c");
                case '>' -> out.append("\\u003e");
                case '&' -> out.append("\\u0026");
                default -> out.append(c);
            }
        }
        return out.append('"').toString();
    }

    /**
     * About a third of {@code candidates}, comma-separated, in order. Two candidates may name the same key; the later
     * one wins, as in PHP's {@code json_decode}.
     */
    private static String members(RandomGenerator random, List<String> candidates) {
        StringBuilder out = new StringBuilder();
        for (String candidate : candidates) {
            if (random.nextInt(3) == 0) {
                if (!out.isEmpty()) {
                    out.append(',');
                }
                out.append(candidate);
            }
        }
        return out.toString();
    }

    /**
     * Custom navigation links, alone or holding one or two links: labels and descriptions with markup, character
     * references, empty and {@code "0"} values and other JSON types; URLs of every scheme the link sees (web, relative,
     * scheme-relative, {@code mailto:}, {@code tel:}, {@code javascript:}, {@code data:}, {@code vbscript:}) with
     * spaces, quotes, {@code &}, and single, double and triple encoded paths, query values and fragments; {@code rel},
     * {@code title}, {@code opensInNewTab} and the legacy {@code nofollow} in each saved form; and kinds, types and ids
     * that name no post type, so no post is read.
     */
    public static Gen<String> navigationLink() {
        Gen<String> base = elements(
                "https://example.com",
                "http://example.org",
                "",
                "/",
                "//cdn.example.com",
                "mailto:a@example.com",
                "tel:+1 555",
                "#",
                "javascript:alert(1)",
                "JaVaScRiPt:x",
                "data:text/html,<b>x</b>",
                "vbscript:x",
                "%6Aavascript:x",
                "javascript%3Ax",
                "ftp://f.example",
                " https://example.com",
                "HTTPS://EXAMPLE.COM",
                "http:///x");
        Gen<String> path = elements(
                "",
                "",
                "/a",
                "/a b",
                "/a%2Fb",
                "/p%2520x",
                "/\u00e9",
                "/a&b",
                "/'q'",
                "/\\\"q\\\"",
                "/<x>",
                "/%0A",
                "/%252F");
        Gen<String> query = elements(
                "",
                "",
                "?q=a",
                "?q=a%20b",
                "?q=a%2520b",
                "?q=%2522%253E%253Cscript%253E",
                "?a=1&b=2",
                "?a=1&amp;b=2",
                "?q=0&r=%2520",
                "?a[]=%2520",
                "?q=",
                "?q=a+b%2520",
                "?q=%252B",
                "?q=%2500",
                "?q=%250A",
                "?%2520=x",
                "?q=%u0041%2520",
                "?q=%25",
                "?q=%2520&q=a",
                "?q=a&q=%2520",
                "?q=%252520",
                "?q=%2526amp%253B",
                "?q=%E2%80%99%2520");
        Gen<String> fragment = elements("", "", "", "#f", "#f%2520", "#a%2Fb");
        Gen<String> url = random ->
                "\"" + base.next(random) + path.next(random) + query.next(random) + fragment.next(random) + "\"";
        Gen<String> label = elements(
                "\"L\"",
                "\"Home\"",
                "\"\"",
                "\"0\"",
                "\" \"",
                "\"<strong>B</strong>\"",
                "\"<script>x</script>y\"",
                "\"<img src=x onerror=y>\"",
                "\"A &amp; B\"",
                "\"a & b\"",
                "\"\u201cq\u201d 's\"",
                "\"<a href=\\\"/in\\\">in</a>\"",
                "\"&lt;tag&gt;\"",
                "\"x<br>y\"",
                "\"\u00e9\"",
                "\"<em>e\"",
                "\"a\\u0000b\"",
                "\"about current-menu-item\"",
                "5",
                "true",
                "null");
        Gen<String> text = elements(
                "\"\"",
                "\"0\"",
                "\"d\"",
                "\"T \\\"q\\\" <b>\"",
                "\"a&b\"",
                "\"<em>D</em><script>z</script>\"",
                "\"\u00e9 &amp;\"",
                "7");
        Gen<String> flag = elements("true", "false", "1", "0", "\"true\"", "\"1\"", "\"0\"", "null");
        Gen<String> rel = elements("\"\"", "\"0\"", "\"nofollow\"", "\"noopener \\\"x\\\"\"", "\"a<b\"", "5");
        Gen<String> kind = elements("\"custom\"", "\"taxonomy\"", "\"\"", "\"post_type\"", "\"Post-Type\"", "5");
        Gen<String> type = elements("\"category\"", "\"tag\"", "\"custom\"", "\"Page\"", "7");
        Gen<String> id = elements("1", "0", "-1", "7.5", "\"3\"", "1e400", "true");
        Gen<String> className = elements("\"c1 c2\"", "\"x\\\"y\"", "\"\"");
        Gen<String> attributes = random -> {
            StringBuilder out = new StringBuilder("{");
            if (random.nextInt(12) != 0) {
                out.append("\"label\":").append(label.next(random)).append(',');
            }
            if (random.nextInt(10) != 0) {
                out.append("\"url\":")
                        .append(random.nextInt(25) == 0 ? "5" : url.next(random))
                        .append(',');
            }
            if (random.nextInt(4) == 0) {
                out.append("\"rel\":").append(rel.next(random)).append(',');
            }
            if (random.nextInt(4) == 0) {
                out.append("\"title\":").append(text.next(random)).append(',');
            }
            if (random.nextInt(4) == 0) {
                out.append("\"description\":").append(text.next(random)).append(',');
            }
            if (random.nextInt(3) == 0) {
                out.append("\"opensInNewTab\":").append(flag.next(random)).append(',');
            }
            if (random.nextInt(4) == 0) {
                out.append("\"nofollow\":").append(flag.next(random)).append(',');
            }
            if (random.nextInt(4) == 0) {
                out.append("\"kind\":").append(kind.next(random)).append(',');
                out.append("\"type\":").append(type.next(random)).append(',');
                out.append("\"id\":").append(id.next(random)).append(',');
            }
            if (random.nextInt(8) == 0) {
                out.append("\"className\":").append(className.next(random)).append(',');
            }
            if (out.length() > 1) {
                out.setLength(out.length() - 1);
            }
            return out.append('}').toString();
        };
        Gen<String> leaf = random -> "<!-- wp:navigation-link " + attributes.next(random) + " /-->";
        Gen<String> one = random -> {
            if (random.nextInt(5) != 0) {
                return leaf.next(random);
            }
            StringBuilder inner = new StringBuilder();
            int children = 1 + random.nextInt(2);
            for (int i = 0; i < children; i++) {
                inner.append(leaf.next(random));
            }
            return "<!-- wp:navigation-link " + attributes.next(random) + " -->" + inner
                    + "<!-- /wp:navigation-link -->";
        };
        Gen<String> between = elements("", "", "\n", "<p>free</p>");
        return lists(one, 1, 3).flatMap(links -> random -> String.join(between.next(random), links));
    }

    /**
     * Search blocks, one to three: every text attribute empty, {@code "0"}, a space, with markup, quotes, references
     * or a NUL, or of a type the schema drops; flags as booleans, numbers and texts; each button position, an empty,
     * unknown or differently cased one; hidden query entries of each scalar type and a hostile key; the tag names;
     * widths and units that PHP casts; and the colour, typography and border values (named, custom, preset, numeric,
     * per side and per corner, corner names that need escaping, and values that would add a declaration) on each element the button position puts
     * them on.
     */
    public static Gen<String> search() {
        Gen<String> text = elements(
                "\"\"",
                "\"0\"",
                "\" \"",
                "\"Find\"",
                "\"<b>x</b><script>y</script>z\"",
                "\"a &amp; b & c\"",
                "\"\\\"q\\\" 'a' <x>\"",
                "\"a\\u0000b\"",
                "\"\\u00e9 \\u2028\"",
                "5",
                "true",
                "null");
        Gen<String> flag = elements("true", "false", "0", "1", "\"0\"", "\"1\"", "\"true\"", "\"\"", "null", "2");
        Gen<String> position = elements(
                "\"button-outside\"",
                "\"button-inside\"",
                "\"button-inside\"",
                "\"no-button\"",
                "\"button-only\"",
                "\"button-only\"",
                "\"\"",
                "\"0\"",
                "\"bogus\"",
                "\"Button-Only\"",
                "5",
                "null");
        Gen<String> query = elements(
                "{}",
                "{\"post_type\":\"page\"}",
                "{\"post_type\":\"page\",\"x\\\"y\":\"<v>\"}",
                "[\"a\",\"b\"]",
                "{\"n\":5,\"t\":true,\"f\":false,\"z\":null,\"d\":1.5}",
                "\"x\"",
                "{\"a&amp;b\":\"c&d \\u00e9\",\"k\":\"a\\u0000b\"}",
                "[]");
        Gen<String> tagName = elements("\"\"", "\"search\"", "\"search\"", "\"div\"", "\"SEARCH\"", "\"0\"", "5");
        Gen<String> width = elements(
                "50", "50.7", "0", "-5", "\"50\"", "\"abc\"", "1e1", "0.5", "120", "9223372036854775807", "\" 7\"");
        Gen<String> unit =
                elements("\"%\"", "\"px\"", "\"em\"", "\"\"", "\"0\"", "\"\\\"><x\"", "\"px;color:red\"", "7", "\"%\"");
        Gen<String> radius = elements(
                "\"8px\"",
                "\"0\"",
                "\"0px\"",
                "8",
                "1.5",
                "\"00\"",
                "\" 4px\"",
                "\".5em\"",
                "\"abc\"",
                "\"-3px\"",
                "\"1e1\"",
                "\"var:preset|border-radius|small-One\"",
                "\"var:preset|border-radius|\"",
                "\"1px;color:red\"",
                "\"\\\"><x\"",
                "true",
                "[\"x\"]",
                "[]",
                "{}",
                "{\"topLeft\":\"1px\",\"bottomRight\":\"0px\"}",
                "{\"topLeft\":\"var:preset|border-radius|md\",\"topRight\":null}",
                "{\"TopLeft\":\"2px\",\"foo\":\"1px\",\"bottomLeft\":\"0\"}",
                "{\"topLeft\":5,\"topRight\":false,\"bottomLeft\":\"\",\"bottomRight\":\"-2px\"}",
                "{\"topRight\":\"0var:preset|border-radius|x\",\"bottomLeft\":\"abc\"}",
                "{\"topLeft\":\"var(--wp--preset--border-radius--md)\",\"topRight\":\"0\"}",
                "{\"a&color:red\":\"1px\",\"x'y\":\"2px\",\"b<c\":\"3px\"}");
        Gen<String> borderValue = elements(
                "\"2px\"",
                "2",
                "\"#f00\"",
                "\"dashed\"",
                "\"var:preset|color|accent-1\"",
                "\"xvar:preset|color|a|b\"",
                "\"1px;position:fixed\"",
                "\"\\\"><x\"",
                "\"a&b\"",
                "true",
                "\"0\"",
                "0",
                "\"\"");
        Gen<String> side = random -> {
            StringBuilder out = new StringBuilder("{");
            for (String property : List.of("width", "color", "style")) {
                if (random.nextInt(2) == 0) {
                    out.append(out.length() > 1 ? "," : "")
                            .append('"')
                            .append(property)
                            .append("\":")
                            .append(borderValue.next(random));
                }
            }
            return out.append('}').toString();
        };
        Gen<String> border = random -> {
            List<String> parts = new ArrayList<>();
            for (String property : List.of("width", "color", "style")) {
                if (random.nextInt(3) == 0) {
                    parts.add("\"" + property + "\":" + borderValue.next(random));
                }
            }
            for (String name : List.of("top", "right", "bottom", "left")) {
                if (random.nextInt(4) == 0) {
                    parts.add("\"" + name + "\":" + (random.nextInt(8) == 0 ? "\"1px\"" : side.next(random)));
                }
            }
            if (random.nextInt(2) == 0) {
                parts.add("\"radius\":" + radius.next(random));
            }
            return "{" + String.join(",", parts) + "}";
        };
        Gen<String> named =
                elements("\"accent-1\"", "\"base\"", "\"\"", "\"a b\\\"c\"", "\"Small One\"", "\"x&amp;y\"");
        Gen<String> colour = elements(
                "\"#fff\"",
                "\"#000\"",
                "\"var:preset|color|base\"",
                "\"linear-gradient(red,blue)\"",
                "\"red;position:fixed\"",
                "\"\\\"><x\"",
                "5",
                "0",
                "\"0\"",
                "\"\"");
        Gen<String> typographyValue = elements(
                "\"20px\"",
                "20",
                "\"1.5rem\"",
                "\"var:preset|font-size|large\"",
                "true",
                "\"0\"",
                "\"serif\"",
                "\"\\\"><x\"",
                "\"700\"",
                "1.5",
                "\"italic\"",
                "\"uppercase\"",
                "\"underline\"",
                "\"x;y:z\"",
                "\"\\\"a&b\"",
                "0");
        Gen<String> typography = random -> {
            List<String> parts = new ArrayList<>();
            for (String key : List.of(
                    "fontSize",
                    "fontFamily",
                    "letterSpacing",
                    "fontWeight",
                    "fontStyle",
                    "lineHeight",
                    "textTransform",
                    "textDecoration")) {
                if (random.nextInt(4) == 0) {
                    parts.add("\"" + key + "\":" + typographyValue.next(random));
                }
            }
            return "{" + String.join(",", parts) + "}";
        };
        Gen<String> style = random -> {
            int kind = random.nextInt(12);
            if (kind == 0) {
                return "\"x\"";
            }
            if (kind == 1) {
                return "{\"border\":\"x\",\"typography\":\"y\",\"color\":\"z\"}";
            }
            List<String> parts = new ArrayList<>();
            if (random.nextInt(2) == 0) {
                parts.add("\"border\":" + border.next(random));
            }
            if (random.nextInt(2) == 0) {
                List<String> colours = new ArrayList<>();
                for (String key : List.of("text", "background", "gradient")) {
                    if (random.nextInt(2) == 0) {
                        colours.add("\"" + key + "\":" + colour.next(random));
                    }
                }
                parts.add("\"color\":{" + String.join(",", colours) + "}");
            }
            if (random.nextInt(2) == 0) {
                parts.add("\"typography\":" + typography.next(random));
            }
            if (random.nextInt(6) == 0) {
                parts.add("\"spacing\":{\"margin\":{\"top\":\"10px\"}}");
            }
            return "{" + String.join(",", parts) + "}";
        };
        Gen<String> attributes = random -> {
            List<String> parts = new ArrayList<>();
            if (random.nextInt(3) == 0) {
                parts.add("\"label\":" + text.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"showLabel\":" + flag.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"placeholder\":" + text.next(random));
            }
            if (random.nextInt(3) == 0) {
                parts.add("\"buttonText\":" + text.next(random));
            }
            if (random.nextInt(3) != 0) {
                parts.add("\"buttonPosition\":" + position.next(random));
            }
            if (random.nextInt(3) == 0) {
                parts.add("\"buttonUseIcon\":" + flag.next(random));
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"query\":" + query.next(random));
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"tagName\":" + tagName.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"width\":" + width.next(random));
                if (random.nextInt(5) != 0) {
                    parts.add("\"widthUnit\":" + unit.next(random));
                }
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"textColor\":" + named.next(random));
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"backgroundColor\":" + named.next(random));
            }
            if (random.nextInt(7) == 0) {
                parts.add("\"gradient\":" + named.next(random));
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"borderColor\":" + named.next(random));
            }
            if (random.nextInt(5) == 0) {
                parts.add("\"fontSize\":" + named.next(random));
            }
            if (random.nextInt(7) == 0) {
                parts.add("\"fontFamily\":" + named.next(random));
            }
            if (random.nextInt(2) == 0) {
                parts.add("\"style\":" + style.next(random));
            }
            if (random.nextInt(8) == 0) {
                parts.add("\"className\":\"c1 c2\",\"anchor\":\"an\"");
            }
            if (random.nextInt(8) == 0) {
                parts.add("\"align\":"
                        + elements("\"center\"", "\"left\"", "\"wide\"").next(random));
            }
            return parts.isEmpty() ? "" : " {" + String.join(",", parts) + "}";
        };
        Gen<String> block = random -> "<!-- wp:search" + attributes.next(random) + " /-->";
        Gen<String> between = elements("", "", "\n", "<p>free</p>");
        return lists(block, 1, 3).flatMap(blocks -> random -> String.join(between.next(random), blocks));
    }

    /**
     * Social links as saved content holds them: one to three {@code core/social-links} blocks of one to three links, or
     * a link on its own, with services the table knows and does not know (keys in other cases, quotes, NULs, values the
     * schema drops), urls with and without a scheme (relative, protocol-relative, fragments, script and data schemes,
     * host and port pairs parse_url reads without a scheme), e-mail addresses that is_email accepts or refuses, labels
     * PHP trims or calls empty, rels, and the container's new tab, visible labels and icon colours as PHP reads them.
     * No address has a local part ending in a line feed: WordPress keeps that line feed or drops it at random, so the
     * hand tests cover it.
     */
    public static Gen<String> socialLink() {
        Gen<String> service = elements(
                "\"wordpress\"",
                "\"mail\"",
                "\"github\"",
                "\"x\"",
                "\"chain\"",
                "\"share\"",
                "\"fivehundredpx\"",
                "\"nope\"",
                "\"WordPress\"",
                "\"Icon\"",
                "\"\"",
                "\"x\\\" onmouseover=\\\"y\"",
                "\"a b  c\"",
                "\"<b>s</b>\"",
                "\"a\\u0000b\"",
                "5",
                "true",
                "null");
        Gen<String> url = elements(
                "\"https://wordpress.org\"",
                "\"example.com/me\"",
                "\"example.com/a b?c=d&e=<f>\"",
                "\"//a.example/c\"",
                "\"#top\"",
                "\"#\"",
                "\"/path\"",
                "\"?x=1\"",
                "\"javascript:alert(1)\"",
                "\"JaVaScRiPt:x\"",
                "\"  javascript:x\"",
                "\"data:text/html,<b>x</b>\"",
                "\"mailto:a@b.co\"",
                "\"Mailto:a@b.co\"",
                "\"tel:+123\"",
                "\"skype:me\"",
                "\"feed:x\"",
                "\"localhost:80\"",
                "\"localhost:8x\"",
                "\"a:1\"",
                "\"a:b\"",
                "\"0:x\"",
                "\":x\"",
                "\"http:///a\"",
                "\"HTTPS://A.EXAMPLE\"",
                "\"a@example.com\"",
                "\"first.last+tag@example.co\"",
                "\"o'neil@example.com\"",
                "\"a&b@example.com\"",
                "\"a%40b@example.com\"",
                "\"\\n@example.com\"",
                "\"a\\n\\n@example.com\"",
                "\" a@example.com\"",
                "\"a@b\"",
                "\"a@b.c\"",
                "\"a@@b.co\"",
                "\"\\u00e4@example.com\"",
                "\"a.b/\\\"><x>\"",
                "\"x.com/a\\u0000b\"",
                "\"ex\\u00e4mple.com/\\u00e9\"",
                "\"0\"",
                "\"\"",
                "\" \"",
                "5",
                "null");
        Gen<String> label = elements(
                "\"\"",
                "\"0\"",
                "\" 0 \"",
                "\"   \"",
                "\"  Hi  \"",
                "\"<b>Me</b>\"",
                "\"a &amp; b & c\"",
                "\"\\\"q\\\" 'a'\"",
                "\"a\\u0000b\"",
                "\"\\t\\u00a0x\\u00a0\"",
                "5",
                "null");
        Gen<String> rel = elements(
                "\"\"", "\"me\"", "\"  me  \"", "\"0\"", "\"  \"", "\"me\\\" x=\\\"y\"", "\"<x>&'\"", "5", "null");
        Gen<String> flag = elements(
                "true", "false", "0", "1", "\"0\"", "\"1\"", "\"true\"", "\"false\"", "\"\"", "\"x\"", "null", "2");
        Gen<String> colourName = elements("\"base\"", "\"accent-1\"", "\"\"", "\"a b\"", "\"c\\\"d\"", "5", "null");
        Gen<String> colourValue = elements(
                "\"#fff\"",
                "\"#000\"",
                "\"\"",
                "\" red \"",
                "\"red;\"",
                "\"red;x:y\"",
                "\"red;position:fixed\"",
                "\"\\\"><x\"",
                "\"var(--wp--preset--color--base)\"",
                "5");
        Gen<String> link = random -> {
            List<String> parts = new ArrayList<>();
            if (random.nextInt(8) != 0) {
                parts.add("\"url\":" + url.next(random));
            }
            if (random.nextInt(8) != 0) {
                parts.add("\"service\":" + service.next(random));
            }
            if (random.nextInt(3) == 0) {
                parts.add("\"label\":" + label.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"rel\":" + rel.next(random));
            }
            if (random.nextInt(8) == 0) {
                parts.add("\"className\":\"c1 c2\",\"anchor\":\"an\"");
            }
            return "<!-- wp:social-link" + (parts.isEmpty() ? "" : " {" + String.join(",", parts) + "}") + " /-->";
        };
        Gen<String> container = random -> {
            List<String> parts = new ArrayList<>();
            if (random.nextInt(2) == 0) {
                parts.add("\"openInNewTab\":" + flag.next(random));
            }
            if (random.nextInt(2) == 0) {
                parts.add("\"showLabels\":" + flag.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"iconColor\":" + colourName.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"iconColorValue\":" + colourValue.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"iconBackgroundColor\":" + colourName.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"iconBackgroundColorValue\":" + colourValue.next(random));
            }
            StringBuilder out = new StringBuilder("<!-- wp:social-links");
            if (!parts.isEmpty()) {
                out.append(" {").append(String.join(",", parts)).append('}');
            }
            out.append(" --><ul class=\"wp-block-social-links\">");
            int links = 1 + random.nextInt(3);
            for (int i = 0; i < links; i++) {
                out.append(link.next(random));
            }
            return out.append("</ul><!-- /wp:social-links -->").toString();
        };
        Gen<String> block = random -> random.nextInt(4) == 0 ? link.next(random) : container.next(random);
        Gen<String> between = elements("", "", "\n", "<p>free</p>");
        return lists(block, 1, 3).flatMap(blocks -> random -> String.join(between.next(random), blocks));
    }

    /**
     * Playlists as saved content holds them: one to three {@code core/playlist} blocks (sometimes with a search block,
     * which shares their id counter, or a track on its own) of none to four tracks, with ids PHP calls empty or not
     * (numeric texts, floats, values the schema drops), sources of each scheme, texts holding markup, entities,
     * white space, NULs and {@code "0"}, images and their alternative texts, lengths, the playlist's image flag, waveform
     * style and artwork flag as PHP reads them, waveform colours and gradients holding quotes, back-references to
     * groups the pattern does not have and backslashes, and saved markup with and without a figure (the figure text in
     * an attribute, upper case, a caption, an element of the button class). No waveform value refers back to the whole
     * match: QuarkWord escapes that tag where WordPress writes it raw (README D83), which the hand case covers.
     */
    public static Gen<String> playlist() {
        Gen<String> id = elements(
                "1",
                "7",
                "7",
                "42",
                "0",
                "\"0\"",
                "\"3.7\"",
                "\"7abc\"",
                "\" 7\"",
                "1.5",
                "-3",
                "true",
                "null",
                "\"0.0\"");
        Gen<String> source = elements(
                "\"https://example.org/a.mp3\"",
                "\"https://example.org/a b.mp3?x=1&y=2\"",
                "\"/rel/a.mp3\"",
                "\"a.mp3\"",
                "\"//example.org/a\"",
                "\"javascript:alert(1)\"",
                "\"data:audio/mp3,xx\"",
                "\"ftp://example.org/a\"",
                "\"https://example.org/x\\u0000y\"",
                "\"https://example.org/a\\\"b<c>\"",
                "\"\"",
                "\"0\"",
                "5");
        Gen<String> text = elements(
                "\"Song\"",
                "\"Song <b>A</b>\"",
                "\"<b></b>\"",
                "\" <i>x</i> \"",
                "\"a &amp; b & c \\\"q\\\" 's'\"",
                "\"<script>z</script>w\"",
                "\"\"",
                "\"0\"",
                "\"  \"",
                "\"a\\nb\\tc\"",
                "\"a\\u0000b\"",
                "\"\\u00e9t\\u00e9\"",
                "5",
                "null");
        Gen<String> image = elements(
                "\"https://example.org/a.jpg\"",
                "\"javascript:x\"",
                "\"https://example.org/i\\\"x.jpg\"",
                "\"rel/i.jpg\"",
                "\"\"",
                "\"0\"",
                "true");
        Gen<String> flag = elements(
                "true", "false", "0", "1", "\"0\"", "\"1\"", "\"true\"", "\"false\"", "\"\"", "\"x\"", "null", "2");
        Gen<String> style = elements(
                "\"bars\"", "\"mirror\"", "\"line\"", "\"blocks\"", "\"dots\"", "\"seekbar\"", "\"nope\"", "\"\"", "5");
        Gen<String> waveform = elements(
                "\"red\"",
                "\"var(--wp--preset--color--base)\"",
                "\"a\\\"b<c>&d\"",
                "\"' onmouseover='y\"",
                "\"0\"",
                "\"\"",
                "\" \"",
                "\"x\\u0000y\"",
                "\"$2|\\\\3|${4}|$99\"",
                "\"$$|$|$a|${a}|${1\"",
                "\"\\\\\\\\|\\\\$0|\\\\${1}\"",
                "\"x\\\\\"",
                "\"%1$s\"",
                "5");
        Gen<String> track = random -> {
            List<String> parts = new ArrayList<>();
            if (random.nextInt(6) != 0) {
                parts.add("\"id\":" + id.next(random));
            }
            if (random.nextInt(5) != 0) {
                parts.add("\"src\":" + source.next(random));
            }
            for (String name : List.of("title", "artist", "album", "length", "imageAlt")) {
                if (random.nextInt(2) == 0) {
                    parts.add("\"" + name + "\":" + text.next(random));
                }
            }
            if (random.nextInt(2) == 0) {
                parts.add("\"image\":" + image.next(random));
            }
            if (random.nextInt(10) == 0) {
                parts.add("\"className\":\"c1\"");
            }
            return "<!-- wp:playlist-track" + (parts.isEmpty() ? "" : " {" + String.join(",", parts) + "}") + " /-->";
        };
        Gen<String> opening = elements(
                "<figure class=\"wp-block-playlist\">",
                "<figure class=\"wp-block-playlist\">",
                "<figure class=\"wp-block-playlist alignwide\" id=\"an\">",
                "<div class=\"wp-block-playlist\">",
                "<FIGURE class=\"wp-block-playlist\">",
                "<p title=\"<figure>\">x</p><figure class=\"wp-block-playlist\">",
                "<figure\nclass=\"wp-block-playlist\" data-a=\">\">");
        Gen<String> playlistBlock = random -> {
            List<String> parts = new ArrayList<>();
            if (random.nextInt(4) == 0) {
                parts.add("\"showImages\":" + flag.next(random));
            }
            if (random.nextInt(6) == 0) {
                parts.add("\"showArtists\":" + flag.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"waveformStyle\":" + style.next(random));
            }
            if (random.nextInt(4) == 0) {
                parts.add("\"showPlayButtonArtwork\":" + flag.next(random));
            }
            for (String name : List.of(
                    "waveformColor", "waveformGradient", "waveformBackgroundColor", "waveformBackgroundGradient")) {
                if (random.nextInt(5) == 0) {
                    parts.add("\"" + name + "\":" + waveform.next(random));
                }
            }
            String open = opening.next(random);
            StringBuilder out = new StringBuilder("<!-- wp:playlist");
            if (!parts.isEmpty()) {
                out.append(" {").append(String.join(",", parts)).append('}');
            }
            out.append(" -->").append(open);
            if (random.nextInt(8) == 0) {
                out.append(
                        "<!-- wp:html --><button class=\"wp-block-playlist-track__button\">h</button><!-- /wp:html -->");
            }
            out.append(random.nextInt(4) == 0 ? "<ol>" : "<ol class=\"wp-block-playlist__tracklist\">");
            int tracks = random.nextInt(5);
            for (int i = 0; i < tracks; i++) {
                out.append(track.next(random));
            }
            out.append("</ol>");
            if (random.nextInt(4) == 0) {
                out.append("<figcaption class=\"wp-element-caption\">Cap</figcaption>");
            }
            out.append(open.startsWith("<div") ? "</div>" : open.startsWith("<FIGURE") ? "</FIGURE>" : "</figure>");
            return out.append("<!-- /wp:playlist -->").toString();
        };
        Gen<String> block = random -> {
            int kind = random.nextInt(10);
            if (kind == 0) {
                return "<!-- wp:search /-->";
            }
            if (kind == 1) {
                return track.next(random);
            }
            return playlistBlock.next(random);
        };
        Gen<String> between = elements("", "", "\n", "<p>free</p>");
        return lists(block, 1, 3).flatMap(blocks -> random -> String.join(between.next(random), blocks));
    }

    /**
     * Blocks with bound attributes, through the markup comparison's source {@code qw-test/echo}: one or two paragraph,
     * heading ({@code h1} to {@code h6}), list (an item, sometimes holding a nested list block), button ({@code a} or
     * {@code button}) or image ({@code img} with or without a {@code figcaption}) blocks, each with one to three
     * bindings. The saved element holds text, character references ({@code &amp;}, {@code &copy;}, {@code &#169;},
     * {@code &bogus;}, a lone {@code &}), comments, void tags, well-nested formatting pairs, and {@code div}, {@code p},
     * {@code table}, {@code ul}, {@code svg}, {@code math}, {@code template}, {@code select}, {@code textarea} and
     * {@code script} elements (the last two holding a fake closer of the element), and is sometimes left unclosed.
     * Bound values are markup, a value that closes the element, URLs with spaces, quotes and {@code &},
     * {@code javascript:} and {@code data:} URLs, {@code ""}, integers, decimals and booleans; some bindings name no
     * value or a source nobody registers, or an attribute the block does not bind. Misnested formatting, stray
     * formatting end tags, {@code plaintext}, {@code nobr} and saved markup without the element are never drawn:
     * WordPress raises warnings for them, so they are hand tests. An image with a bound {@code id} has no
     * {@code figcaption} and no bound {@code caption}: when such an image's caption is empty, WordPress cuts the
     * {@code figcaption} at offsets taken before it rewrote the {@code wp-image-<id>} class, which the module's README
     * records as a difference (D9); its hand case is {@code bindings-image-longer-id-caption-emptied}.
     */
    public static Gen<String> bindings() {
        Gen<String> value = elements(
                "\"New\"",
                "\"New <b>bold</b> &amp; <em>e</em>\"",
                "\"a</p><p>b\"",
                "\"x<script>alert(1)</script>y\"",
                "\"<a href=\\\"javascript:x\\\" onclick=\\\"y\\\">l</a> <img src=x onerror=z>\"",
                "\"<span style=\\\"color:red\\\">s</span><iframe src=\\\"https://e.com\\\"></iframe>\"",
                "\"https://e.com/a b?x=1&y=\\\"2\\\"\"",
                "\"https://e.com/n.png\"",
                "\"/rel/path\"",
                "\"javascript:alert(1)\"",
                "\"data:text/html,x\"",
                "\"A & B < C > &copy; &bogus;\"",
                "\"' onmouseover='x' y='\"",
                "\"\\\"><script>x</script>\"",
                "\"\"",
                "\"0\"",
                "\"99\"",
                "5",
                "0",
                "-3",
                "1.5",
                "true",
                "false");
        Gen<String> binding = random -> switch (random.nextInt(12)) {
            case 0 -> "{\"source\":\"qw-test/echo\"}";
            case 1 -> "{\"source\":\"qw-test/echo\",\"args\":{}}";
            case 2 -> "{\"source\":\"qw-test/none\",\"args\":{\"v\":\"x\"}}";
            default -> "{\"source\":\"qw-test/echo\",\"args\":{\"v\":" + value.next(random) + "}}";
        };
        Gen<String> piece = elements(
                "a",
                "Old text",
                " ",
                "&amp;",
                "&copy;",
                "&#169;",
                "&bogus;",
                "a & b",
                "éè",
                "<!-- c -->",
                "<br>",
                "<br/>",
                "<img src=\"x\">",
                "<b>x</b>",
                "<em>e</em>",
                "<strong>s</strong>",
                "<i><b>ib</b></i>",
                "<a href=\"#\">l</a>",
                "<span class=\"s\">sp</span>",
                "<code>c</code>",
                "<div>d</div>",
                "<p>p</p>",
                "<table><tr><td>c</td></tr></table>",
                "<ul><li>u</li></ul>",
                "<svg><title>t</title></svg>",
                "<math><mi>x</mi></math>",
                "<template>t</template>",
                "<select><option>o</option></select>",
                "<textarea>%c</textarea>",
                "<script>\"%c\"</script>");
        Gen<String> lead = elements("", "", "", "", "<!-- c -->", "<span>s</span>", "text ");
        Gen<String> tail = elements("", "", "", "", "<p>after</p>", " t");
        // the saved element: its start tag, content and end tag (left out now and then), with the fake closers of
        // textarea and script naming the element
        BiFunction<RandomGenerator, String[], String> element = (random, tag) -> {
            StringBuilder content = new StringBuilder();
            int pieces = random.nextInt(5);
            for (int i = 0; i < pieces; i++) {
                content.append(piece.next(random).replace("%c", "</" + tag[1] + ">"));
            }
            return tag[0] + content + (random.nextInt(8) == 0 ? "" : "</" + tag[1] + ">");
        };
        Gen<String> block = random -> {
            int kind = random.nextInt(5);
            List<String> bound = new ArrayList<>();
            String attributes = "";
            String html;
            String name;
            switch (kind) {
                case 0 -> {
                    name = "paragraph";
                    bound.add("content");
                    html = lead.next(random)
                            + element.apply(
                                    random, new String[] {random.nextInt(6) == 0 ? "<p class=\"x\">" : "<p>", "p"})
                            + tail.next(random);
                }
                case 1 -> {
                    name = "heading";
                    int level = 1 + random.nextInt(6);
                    attributes = ",\"level\":" + level;
                    bound.add("content");
                    html = lead.next(random)
                            + element.apply(
                                    random, new String[] {"<h" + level + " class=\"wp-block-heading\">", "h" + level})
                            + tail.next(random);
                }
                case 2 -> {
                    name = "list";
                    bound.add("content");
                    String nested = "";
                    if (random.nextInt(3) == 0) {
                        String child = random.nextBoolean()
                                ? "<!-- wp:list-item --><li>Child</li><!-- /wp:list-item -->"
                                : "<!-- wp:list-item {\"metadata\":{\"bindings\":{\"content\":" + binding.next(random)
                                        + "}}} --><li>Child</li><!-- /wp:list-item -->";
                        nested = "<!-- wp:list --><ul class=\"wp-block-list\">" + child + "</ul><!-- /wp:list -->";
                    }
                    String item = element.apply(random, new String[] {"<li>", "li"});
                    int close = item.endsWith("</li>") ? item.length() - "</li>".length() : item.length();
                    html = item.substring(0, close) + nested + item.substring(close);
                }
                case 3 -> {
                    name = "button";
                    bound.addAll(List.of("text", "url", "linkTarget", "rel"));
                    boolean asButton = random.nextInt(4) == 0;
                    attributes = asButton ? ",\"tagName\":\"button\"" : "";
                    String[] tag = asButton
                            ? new String[] {
                                "<button type=\"button\" class=\"wp-block-button__link wp-element-button\">", "button"
                            }
                            : new String[] {
                                "<a class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\""
                                        + " target=\"_self\" rel=\"old\">",
                                "a"
                            };
                    html = "<div class=\"wp-block-button\">" + element.apply(random, tag) + "</div>";
                }
                default -> {
                    name = "image";
                    bound.addAll(List.of("caption", "url", "alt", "title", "id"));
                    attributes = ",\"id\":7,\"sizeSlug\":\"full\"";
                    String caption = random.nextInt(4) == 0
                            ? ""
                            : element.apply(
                                    random, new String[] {"<figcaption class=\"wp-element-caption\">", "figcaption"});
                    html = "<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
                            + " alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>" + caption + "</figure>";
                }
            }
            if (random.nextInt(6) == 0) {
                // an attribute the block does not bind
                bound.add(random.nextBoolean() ? "className" : "align");
            }
            List<String> chosen = new ArrayList<>();
            int count = 1 + random.nextInt(3);
            for (int i = 0; i < count; i++) {
                String attribute = bound.get(random.nextInt(bound.size()));
                if (!chosen.contains(attribute)) {
                    chosen.add(attribute);
                }
            }
            if (kind == 4 && chosen.contains("id")) {
                // a bound id with a figcaption the renderer may cut is never drawn (D9, see above)
                chosen.remove("caption");
                html = html.substring(0, html.indexOf("/>") + 2) + "</figure>";
            }
            StringBuilder bindings = new StringBuilder();
            for (String attribute : chosen) {
                if (!bindings.isEmpty()) {
                    bindings.append(',');
                }
                bindings.append('"').append(attribute).append("\":").append(binding.next(random));
            }
            String json = "{\"metadata\":{\"bindings\":{" + bindings + "}}" + attributes + "}";
            String one = "<!-- wp:" + (kind == 2 ? "list-item" : name) + " " + json + " -->" + html + "<!-- /wp:"
                    + (kind == 2 ? "list-item" : name) + " -->";
            return kind == 2 ? "<!-- wp:list --><ul class=\"wp-block-list\">" + one + "</ul><!-- /wp:list -->" : one;
        };
        Gen<String> between = elements("", "", "\n\n");
        return lists(block, 1, 2).flatMap(blocks -> random -> String.join(between.next(random), blocks));
    }

    /**
     * One to three blocks of {@code name}, each void, empty or with a {@code body}, with free text or line breaks
     * between them.
     */
    private static Gen<String> blocks(String name, Gen<String> attributes, Gen<String> body) {
        Gen<String> block = random -> {
            String attrs = attributes.next(random);
            int kind = random.nextInt(8);
            if (kind == 0) {
                return "<!-- wp:" + name + attrs + " /-->";
            }
            if (kind == 1) {
                return "<!-- wp:" + name + attrs + " --><!-- /wp:" + name + " -->";
            }
            return "<!-- wp:" + name + attrs + " -->" + body.next(random) + "<!-- /wp:" + name + " -->";
        };
        Gen<String> between = elements("", "", "\n\n", "<p>free</p>");
        return lists(block, 1, 3).flatMap(blocks -> random -> {
            StringBuilder out = new StringBuilder();
            for (String one : blocks) {
                if (!out.isEmpty()) {
                    out.append(between.next(random));
                }
                out.append(one);
            }
            return out.toString();
        });
    }
}
