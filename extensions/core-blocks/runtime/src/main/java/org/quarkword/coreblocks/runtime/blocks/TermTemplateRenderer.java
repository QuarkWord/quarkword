package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.TermId;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostException;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermOrder;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/term-template}, as WordPress's render callback writes it: {@code <ul wrapper>} and one
 * {@code <li class="wp-block-term term-<id> <taxonomy> taxonomy-<taxonomy>">} per term of the context's
 * {@code termQuery} (the static {@code core/terms-query} provides it), holding the template's inner blocks rendered
 * with that term's {@code termId} and {@code taxonomy} in their context. Nothing is written without a
 * {@code termQuery} that PHP reads as non-empty, or when no term is found.
 *
 * <p>The query, from the context's values as WordPress reads them:
 *
 * <ul>
 *   <li>{@code perPage} is the number of terms, PHP's {@code absint}; 0 (also a text that is not a number, a list or
 *       null) lists every term. Both are capped at {@code quarkword.blocks.max-query-items} (D51).
 *   <li>{@code order} is ascending only for {@code asc} in any letter case; anything else, a list or an object
 *       included, is descending. {@code orderBy} is read as WordPress reads a term query's {@code orderby} (an unknown
 *       name is the name; empty, null or false the id); a list or an object counts as absent, the id (D53).
 *   <li>{@code hideEmpty} and {@code showNested} are read as PHP's truthiness.
 *   <li>With a truthy {@code inherit} on a category, tag or taxonomy archive, the queried term's taxonomy is listed:
 *       for a hierarchical one the term's children ({@code parent}), or with {@code showNested} all its descendants
 *       ({@code child_of}); for a flat one every term. {@code include} is then not used.
 *   <li>Otherwise the context's {@code taxonomy}: a registered name; a list or an object of names, of which the
 *       registered ones are listed together; null or an empty list or object for every taxonomy the viewer may read.
 *       Any other value names no taxonomy, and nothing is written; a name matches only as registered (D62). A
 *       non-empty {@code include} lists those ids (PHP's {@code intval}, then {@code absint}; the first 10,000
 *       distinct ones, D60), in their order, ascending; ids that are all 0 list nothing; a value of the wrong type
 *       (a text, a number or {@code true}) counts as absent (D53). Without ids a hierarchical taxonomy without
 *       {@code showNested} lists its top level only.
 *   <li>The terms are read as the viewer may read them: a taxonomy the viewer may not read lists nothing (D61), as
 *       does {@code nav_menu}, which QuarkWord does not register.
 * </ul>
 *
 * <p>The wrapper's extra class is {@code has-link-color} with a link colour. Each item's blocks read the item's term
 * without reading it again ({@link TermReads#withItem}). As in WordPress, whose term template does not skip its inner
 * blocks, the inner blocks are first rendered once with the template's own context and that output is dropped; what
 * that render leaves (the queued styles, the element class counter and its styles) stays, as WordPress leaves it.
 */
@ApplicationScoped
public class TermTemplateRenderer implements BlockRenderer {

    static final String NAME = "core/term-template";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final int maxItems;

    @Inject
    public TermTemplateRenderer(
            BlockRenders renders, BlockWrapper wrapper, Terms terms, Taxonomies taxonomies, BlocksConfig config) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.maxItems = Objects.requireNonNull(config, "config").maxQueryItems();
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<BlockInstance> block = context.block();
        JsonNode termQuery = context.blockContext().get("termQuery");
        if (block.isEmpty() || !PhpValues.truthy(termQuery)) {
            return "";
        }
        RenderScope scope = renders.scope();
        Optional<TermQuery> query = query(termQuery, scope);
        if (query.isEmpty()) {
            return "";
        }
        List<TermSnapshot> found;
        try {
            found = terms.query(query.get());
        } catch (UnauthorizedException | ForbiddenException | TermException | PostException refused) {
            // a taxonomy the viewer may not read lists nothing
            return "";
        }
        if (found.isEmpty()) {
            return "";
        }
        String classes = PostTitleRenderer.linkColour(context.attributes().get("style")) ? "has-link-color" : "";
        StringBuilder html = new StringBuilder("<ul ")
                .append(wrapper.attributes(Map.of("class", classes)))
                .append('>');
        for (TermSnapshot term : found) {
            ObjectNode overrides = JsonNodeFactory.instance.objectNode();
            overrides.put("termId", term.id().value());
            overrides.put("taxonomy", term.taxonomy());
            String inner = TermReads.withItem(scope, term, () -> renders.renderInner(block.get(), overrides));
            html.append("<li class=\"")
                    .append(Kses.escAttr("wp-block-term term-" + term.id().value() + " " + term.taxonomy()
                            + " taxonomy-" + term.taxonomy()))
                    .append("\">")
                    .append(inner)
                    .append("</li>");
        }
        return html.append("</ul>").toString();
    }

    /** The term query of {@code termQuery}, as the class comment reads it; empty when it can find nothing. */
    private Optional<TermQuery> query(JsonNode termQuery, RenderScope scope) {
        TermQuery.Builder builder = TermQuery.builder()
                .number(number(field(termQuery, "perPage")))
                .hideEmpty(PhpValues.truthy(field(termQuery, "hideEmpty")));
        JsonNode orderBy = field(termQuery, "orderBy");
        builder.orderBy(
                orderBy == null || orderBy.isContainerNode()
                        ? TermOrder.ID
                        : TermOrder.parse(orderBy.isNull() ? null : PhpValues.phpString(orderBy)));
        builder.order(ascending(field(termQuery, "order")) ? "ASC" : "DESC");
        boolean nested = PhpValues.truthy(field(termQuery, "showNested"));
        Optional<Queried.Term> archive =
                PhpValues.truthy(field(termQuery, "inherit")) ? archiveTerm(scope) : Optional.empty();
        if (archive.isPresent()) {
            String taxonomy = archive.get().taxonomy();
            builder.taxonomies(taxonomy);
            if (taxonomies.hierarchical(taxonomy)) {
                if (nested) {
                    builder.childOf(archive.get().term().value());
                } else {
                    builder.parent(archive.get().term().value());
                }
            }
            return Optional.of(builder.build());
        }
        JsonNode taxonomyNode = field(termQuery, "taxonomy");
        Optional<List<String>> named = taxonomies(taxonomyNode);
        if (named.isEmpty()) {
            return Optional.empty();
        }
        builder.taxonomies(named.get().toArray(String[]::new));
        JsonNode include = field(termQuery, "include");
        if (include != null && include.isContainerNode() && !include.isEmpty()) {
            List<Long> ids = QueryBlockVars.absints(include, false, new int[] {QueryBlockVars.MAX_IDS});
            if (ids.isEmpty()) {
                // ids that are all 0 match no term
                return Optional.empty();
            }
            return Optional.of(builder.include(ids.stream().map(TermId::of).toArray(TermId[]::new))
                    .orderBy(TermOrder.INCLUDE)
                    .order("ASC")
                    .build());
        }
        if (!nested
                && taxonomyNode != null
                && taxonomyNode.isTextual()
                && taxonomies.hierarchical(taxonomyNode.textValue())) {
            builder.parent(0);
        }
        return Optional.of(builder.build());
    }

    /**
     * The taxonomies {@code value} names: every one (an empty list) for null, an absent value or an empty list or
     * object; the registered ones among a list's or an object's values; a registered name. Empty when it names none.
     */
    private Optional<List<String>> taxonomies(JsonNode value) {
        if (value == null || value.isNull() || (value.isContainerNode() && value.isEmpty())) {
            return Optional.of(List.of());
        }
        Set<String> named = new LinkedHashSet<>();
        if (value.isContainerNode()) {
            for (JsonNode entry : value) {
                String name = PhpValues.phpString(entry);
                if (taxonomies.registered(name)) {
                    named.add(name);
                }
            }
        } else {
            String name = PhpValues.phpString(value);
            if (taxonomies.registered(name)) {
                named.add(name);
            }
        }
        return named.isEmpty() ? Optional.empty() : Optional.of(new ArrayList<>(named));
    }

    /** The queried term on a category, tag or taxonomy archive. */
    private static Optional<Queried.Term> archiveTerm(RenderScope scope) {
        Optional<MainQuery> main = scope.mainQuery();
        if (main.isEmpty()
                || !(main.get().is("is_tax")
                        || main.get().is("is_category")
                        || main.get().is("is_tag"))) {
            return Optional.empty();
        }
        return main.get().queried().orElse(null) instanceof Queried.Term term ? Optional.of(term) : Optional.empty();
    }

    /**
     * The number of terms: PHP's {@code absint} of {@code perPage}, the cap for 0 (every term) and above it, and for a
     * value whose absolute value does not fit in an integer.
     */
    private int number(JsonNode perPage) {
        long n = perPage == null ? 0 : PhpValues.toLong(perPage);
        long count = n == Long.MIN_VALUE ? 0 : Math.abs(n);
        return count == 0 || count > maxItems ? maxItems : (int) count;
    }

    /** Whether a term query's {@code order} is ascending: {@code asc} in any letter case, nothing else. */
    private static boolean ascending(JsonNode order) {
        return order != null
                && order.isTextual()
                && order.textValue().equalsIgnoreCase("asc")
                && order.textValue().chars().allMatch(c -> c < 128);
    }

    private static JsonNode field(JsonNode object, String name) {
        return object.isObject() ? object.get(name) : null;
    }
}
