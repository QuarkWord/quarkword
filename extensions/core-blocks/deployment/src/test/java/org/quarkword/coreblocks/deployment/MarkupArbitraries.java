package org.quarkword.coreblocks.deployment;

import static org.quarkword.testing.gen.Gens.elements;
import static org.quarkword.testing.gen.Gens.lists;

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
        Gen<String> block = random -> {
            String attrs = attributes.next(random);
            int kind = random.nextInt(8);
            if (kind == 0) {
                return "<!-- wp:paragraph" + attrs + " /-->";
            }
            if (kind == 1) {
                return "<!-- wp:paragraph" + attrs + " --><!-- /wp:paragraph -->";
            }
            return "<!-- wp:paragraph" + attrs + " -->" + body.next(random) + "<!-- /wp:paragraph -->";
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
