package org.quarkword.coreblocks.deployment;

import static org.quarkword.testing.gen.Gens.elements;
import static org.quarkword.testing.gen.Gens.lists;

import java.util.Locale;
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
                "\"'a;b'\"",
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
