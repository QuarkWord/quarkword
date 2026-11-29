package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * The tag-processor conventions the render filters rely on (BS9, BS-G235–BS-G241, recorded on theme {@code block}
 * by reader C's tp.php), through {@link Supports#firstTag}: one processor per call, the first tag only.
 */
class TagProcessorConventionsTest {

    /** BS-G235: a messy class attribute is rewritten without the outer spaces, duplicates dropped, new classes last. */
    @Test
    void addClassOnMessyClassAttribute() {
        String out = Supports.firstTag("<div  class=\"  a   b a \" id=x>t</div>", p -> {
            p.addClass("c");
            p.addClass("a");
        });
        assertThat(out).isEqualTo("<div  class=\"a   b c\" id=x>t</div>");
    }

    /** BS-G236: an element without a class attribute gets a new one right after the tag name. */
    @Test
    void addClassWithoutClassAttribute() {
        assertThat(Supports.firstTag("<p id=x>t</p>", p -> p.addClass("n"))).isEqualTo("<p class=\"n\" id=x>t</p>");
    }

    /** BS-G237: an existing attribute is replaced in place, case-insensitively, double-quoted and escaped. */
    @Test
    void setAttributeReplacesUnquotedUppercaseAttribute() {
        assertThat(Supports.firstTag("<div STYLE=x id=y>t</div>", p -> p.setAttribute("style", "a:b;\"q\"")))
                .isEqualTo("<div style=\"a:b;&quot;q&quot;\" id=y>t</div>");
    }

    /** BS-G238: leading text and a comment are skipped; the first element is the one patched. */
    @Test
    void firstTagSkipsCommentsAndText() {
        assertThat(Supports.firstTag("\n<!-- c --> <section class=s>t</section>", p -> p.addClass("n")))
                .isEqualTo("\n<!-- c --> <section class=\"s n\">t</section>");
    }

    /** BS-G239: several new attributes come out sorted by name, before the original ones. */
    @Test
    void newAttributesAreSortedByName() {
        String out = Supports.firstTag("<p id=i>t</p>", p -> {
            p.setAttribute("zz", "1");
            p.setAttribute("aa", "2");
            p.addClass("k");
            p.setAttribute("style", "x:y");
        });
        assertThat(out).isEqualTo("<p aa=\"2\" class=\"k\" style=\"x:y\" zz=\"1\" id=i>t</p>");
    }

    /** BS-G240: a true value gives a bare attribute. */
    @Test
    void booleanAttribute() {
        assertThat(Supports.firstTag("<p>t</p>", p -> p.setAttribute("data-b", true)))
                .isEqualTo("<p data-b>t</p>");
    }

    /** BS-G241: the five characters an attribute value escapes. */
    @Test
    void attributeValueEscaping() {
        assertThat(Supports.firstTag("<p>t</p>", p -> p.setAttribute("title", "a&b<c>d\"e'f")))
                .isEqualTo("<p title=\"a&amp;b&lt;c&gt;d&quot;e&apos;f\">t</p>");
    }

    /** BT4 (BT-G64, BT-G85): content without a tag comes back as it is and the patch never runs. */
    @Test
    void contentWithoutTagIsUnchanged() {
        AtomicInteger calls = new AtomicInteger();
        for (String html : new String[] {"", "just text", "<!-- c -->", "a < b", "</div>"}) {
            assertThat(Supports.firstTag(html, p -> calls.incrementAndGet())).isSameAs(html);
        }
        assertThat(calls.get()).isZero();
    }
}
