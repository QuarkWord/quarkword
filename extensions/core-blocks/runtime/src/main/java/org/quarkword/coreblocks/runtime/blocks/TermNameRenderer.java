package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/term-name}, as WordPress's render callback writes it: {@code <tag wrapper>name</tag>} for the term
 * {@link TermReads} finds (the term-template item's, else the queried term of an archive), nothing without one.
 *
 * <ul>
 *   <li>The name is printed as stored (WordPress's save filters already escaped it); a post format's is its label
 *       ({@code Aside}), as WordPress reads format terms.
 *   <li>With an {@code isLink} PHP reads as true, the name is inside {@code <a href="\u2026">}, the escaped address of
 *       the term's archive (a post format's {@code ?post_format=aside} or {@code /type/aside/}).
 *   <li>The tag is {@code p} for a {@code level} of the integer 0 (the default), {@code h1} to {@code h6} for a level
 *       PHP's {@code (int)} reads as 1 to 6, and the default {@code p} for anything else (D59), where WordPress writes
 *       the tag it gets ({@code h0} for {@code "0"}, {@code h7}, {@code h-1}).
 *   <li>The wrapper's extra classes: {@code has-text-align-<textAlign>} when the legacy {@code textAlign} is set (not
 *       null), then {@code has-link-color} with a link colour.
 * </ul>
 */
@ApplicationScoped
public class TermNameRenderer implements BlockRenderer {

    static final String NAME = "core/term-name";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public TermNameRenderer(BlockRenders renders, BlockWrapper wrapper, Terms terms, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<TermSnapshot> found = TermReads.term(context, renders.scope(), terms);
        if (found.isEmpty()) {
            return "";
        }
        TermSnapshot term = found.get();
        ObjectNode attributes = context.attributes();
        String name = PostTermsRenderer.name(term.taxonomy(), term);
        if (PhpValues.truthy(attributes.get("isLink"))) {
            name = "<a href=\"" + kses.escUrl(link(links, term)) + "\">" + name + "</a>";
        }
        String tag = tag(attributes.get("level"));
        return "<" + tag + " " + wrapper.attributes(Map.of("class", classes(attributes))) + ">" + name + "</" + tag
                + ">";
    }

    /** The link of {@code term}'s archive: a post format's by its format, every other term's by its slug. */
    static String link(LinkBuilder links, TermSnapshot term) {
        if (term.taxonomy().equals("post_format")) {
            return links.postFormat(term.slug().replace("post-format-", ""));
        }
        return links.term(term.taxonomy(), term.id(), term.slug());
    }

    /**
     * {@code has-text-align-<textAlign>} for a set {@code textAlign}, then {@code has-link-color} for a link colour.
     */
    static String classes(ObjectNode attributes) {
        StringBuilder classes = new StringBuilder();
        JsonNode textAlign = attributes.get("textAlign");
        if (PostAuthorRenderer.isSet(textAlign)) {
            classes.append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            classes.append(classes.isEmpty() ? "" : " ").append("has-link-color");
        }
        return classes.toString();
    }

    /** The tag of a prepared {@code level}, as the class comment says. */
    static String tag(JsonNode level) {
        if (level == null || (PhpValues.isInt(level) && level.longValue() == 0)) {
            return "p";
        }
        long n = PhpValues.toLong(level);
        return n >= 1 && n <= 6 ? "h" + n : "p";
    }
}
