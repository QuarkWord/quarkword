package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/post-terms}, as WordPress's render callback writes it with {@code get_the_term_list}: the terms of the
 * {@code term} taxonomy on the post the context's {@code postId} names, read as the viewer may read it.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId} or a {@code term}, for a taxonomy that is not registered
 *       or not publicly queryable ({@code is_taxonomy_viewable}), for a post the viewer may not read, or when the post
 *       has no term of the taxonomy (whatever the prefix).
 *   <li>The terms come in {@link Terms#postTerms}'s order (by name ignoring case), each as {@code <a href="…"
 *       rel="tag">name</a>}: the escaped address of the term's archive, and the name as stored (WordPress's save
 *       filters already escaped it); a post format's name is its label, as WordPress reads format terms.
 *   <li>Between two terms: {@code <span class="wp-block-post-terms__separator">…</span>} with the escaped
 *       {@code separator}, a single space when it is empty as PHP reads it ({@code ""} or {@code "0"}).
 *   <li>Before the terms, {@code <div wrapper>} and, for a {@code prefix} that is not empty as PHP reads it, {@code
 *       <span class="wp-block-post-terms__prefix">prefix</span>}, the whole through {@code wp_kses_post}; after them,
 *       the {@code suffix} span likewise, then {@code </div>}, through {@code wp_kses_post} too.
 *   <li>The wrapper's extra classes: {@code taxonomy-<term>}, {@code has-text-align-<textAlign>} when the legacy
 *       attribute (which the type does not declare) is set, then {@code has-link-color} when
 *       {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostTermsRenderer implements BlockRenderer {

    static final String NAME = "core/post-terms";

    private final BlockWrapper wrapper;
    private final BlockRenders renders;
    private final Taxonomies taxonomies;
    private final Terms terms;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostTermsRenderer(
            BlockWrapper wrapper, BlockRenders renders, Taxonomies taxonomies, Terms terms, LinkBuilder links) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.renders = Objects.requireNonNull(renders, "renders");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        JsonNode term = attributes.get("term");
        if (!PostReads.hasContextPostId(context) || term == null || !term.isTextual()) {
            return "";
        }
        String taxonomy = term.textValue();
        Optional<TaxonomyDefinition> definition = taxonomies.find(taxonomy);
        if (definition.isEmpty() || !definition.get().publiclyQueryable()) {
            return "";
        }
        RenderScope scope = renders.scope();
        Optional<PostSnapshot> post = PostReads.contextPost(context, scope);
        if (post.isEmpty()) {
            return "";
        }
        List<TermSnapshot> found;
        try {
            // as its loop primed them, else read
            Optional<List<TermSnapshot>> primed =
                    LoopCaches.of(scope).postTerms(scope, post.get().id(), taxonomy);
            found = primed.isPresent()
                    ? primed.get()
                    : terms.postTerms(post.get().id(), taxonomy);
        } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
            // the viewer may not read the post, or it is gone since this request read it: nothing of it is shown
            return "";
        }
        if (found.isEmpty()) {
            return "";
        }
        JsonNode separatorValue = attributes.get("separator");
        String separator = separatorValue == null
                ? ", "
                : PhpValues.truthy(separatorValue) ? PhpValues.phpString(separatorValue) : " ";
        String between = "<span class=\"wp-block-post-terms__separator\">" + Kses.escAttr(separator) + "</span>";
        StringBuilder html = new StringBuilder();
        html.append(before(attributes, taxonomy));
        for (int i = 0; i < found.size(); i++) {
            if (i > 0) {
                html.append(between);
            }
            TermSnapshot item = found.get(i);
            html.append("<a href=\"")
                    .append(kses.escUrl(links.term(taxonomy, item.id(), item.slug())))
                    .append("\" rel=\"tag\">")
                    .append(name(taxonomy, item))
                    .append("</a>");
        }
        JsonNode suffix = attributes.get("suffix");
        String after = PhpValues.truthy(suffix)
                ? "<span class=\"wp-block-post-terms__suffix\">" + PhpValues.phpString(suffix) + "</span>"
                : "";
        html.append(kses.post(after + "</div>"));
        return html.toString();
    }

    /**
     * The term's name as WordPress reads it: a post format's is its label, from the slug without every
     * {@code post-format-} ({@code Aside}; {@code Standard} for nothing left; empty for a slug naming no format), every
     * other term's the stored name.
     */
    static String name(String taxonomy, TermSnapshot term) {
        if (!taxonomy.equals("post_format")) {
            return term.name();
        }
        String format = term.slug().replace("post-format-", "");
        return format.isEmpty() ? "Standard" : PostFormats.LABELS.getOrDefault(format, "");
    }

    /** The opening wrapper and the prefix span, through kses as WordPress passes them. */
    private String before(ObjectNode attributes, String taxonomy) {
        StringBuilder classes = new StringBuilder("taxonomy-").append(taxonomy);
        JsonNode textAlign = attributes.get("textAlign");
        if (PostAuthorRenderer.isSet(textAlign)) {
            classes.append(" has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            classes.append(" has-link-color");
        }
        StringBuilder before = new StringBuilder("<div ")
                .append(wrapper.attributes(Map.of("class", classes.toString())))
                .append('>');
        JsonNode prefix = attributes.get("prefix");
        if (PhpValues.truthy(prefix)) {
            before.append("<span class=\"wp-block-post-terms__prefix\">")
                    .append(PhpValues.phpString(prefix))
                    .append("</span>");
        }
        return kses.post(before.toString());
    }
}
