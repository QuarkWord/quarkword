package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * WordPress's {@code core/term-data} block bindings source: one field of a term.
 *
 * <ul>
 *   <li>The field is the argument {@code field} when it is not empty as PHP reads it: a text, or {@code true}, which
 *       PHP's loose comparison takes as {@code id}. Arguments that are not a map, and any other field, give no value
 *       (the saved value stays); there is no legacy {@code key}.
 *   <li>The term is the block's {@code id} attribute (as its type's schema let it through) in the taxonomy its
 *       {@code type} attribute names ({@code tag} for {@code post_tag}) for {@code core/navigation-link} and
 *       {@code core/navigation-submenu}, else the block context's {@code termId} in its {@code taxonomy}. The id is
 *       read as PHP's {@code (int)} ({@code " 7"}, {@code "7abc"} and {@code "7.9"} are 7; {@code true} and a
 *       non-empty list are 1); an id that is empty as PHP reads it or not above 0, and a taxonomy that is not a
 *       non-empty text, give no value.
 *   <li>The term is read as WordPress reads it ({@link Terms#findForBinding}): anyone reads a term of a publicly
 *       queryable taxonomy, and only a viewer who holds {@code read} on the site (a logged-in member) a term of any
 *       other taxonomy. An unknown taxonomy, and an id naming no term of the taxonomy, give no value. A term-template
 *       item's term of a publicly queryable taxonomy is not read again.
 * </ul>
 *
 * The fields: {@code id} the id as the block gave it (the context {@code termId} or the navigation {@code id}, as
 * PHP's {@code (string)} writes it: {@code " 7"}, {@code "07"} and {@code "7abc"} print as given, a list as
 * {@code Array}), entity-escaped; {@code slug} entity-escaped; {@code name} the stored name (a post format's its label)
 * entity-escaped, so its stored entities are escaped again where the value lands in an attribute, as in WordPress;
 * {@code link} the term's archive link through {@code esc_url}; {@code description} through {@code wp_kses_post};
 * {@code parent} the parent's id ({@code 0} for none); {@code count} the stored count. Any other field has no value.
 */
@ApplicationScoped
public class TermDataBinding implements BlockBindingSource {

    /** The source's name in {@code metadata.bindings}. */
    static final String SOURCE = "core/term-data";

    private final BlockRenders renders;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public TermDataBinding(BlockRenders renders, Terms terms, Taxonomies taxonomies, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public String label() {
        return "Term Data";
    }

    @Override
    public List<String> usesContext() {
        return List.of("termId", "taxonomy");
    }

    @Override
    public BindingValue value(BindingCall call) {
        Optional<String> field = field(call.args());
        if (field.isEmpty()) {
            return BindingValue.NONE;
        }
        Optional<Named> term = term(call.block());
        if (term.isEmpty()) {
            return BindingValue.NONE;
        }
        return BindingValue.text(
                value(field.get(), term.get().term(), term.get().id()).orElse(null));
    }

    /** The field the arguments name, as the class description says. */
    private static Optional<String> field(ObjectNode args) {
        JsonNode field = args.get("field");
        if (!PhpValues.truthy(field)) {
            return Optional.empty();
        }
        if (field.isBoolean()) {
            // PHP's switch compares loosely, and true equals the first case's non-empty text
            return Optional.of("id");
        }
        return field.isTextual() ? Optional.of(field.textValue()) : Optional.empty();
    }

    /** A term as read, and the id the block gave for it (a context value or an attribute, as given). */
    private record Named(TermSnapshot term, JsonNode id) {}

    /** The term the block names, read for the request's viewer; empty for none. */
    private Optional<Named> term(BlockInstance block) {
        String name = block.name().orElse("");
        JsonNode id;
        JsonNode taxonomy;
        if (name.equals("core/navigation-link") || name.equals("core/navigation-submenu")) {
            id = block.attributes().get("id");
            taxonomy = block.attributes().get("type");
            if (taxonomy != null && taxonomy.isTextual() && taxonomy.textValue().equals("tag")) {
                return read(id, "post_tag").map(term -> new Named(term, id));
            }
        } else {
            id = block.context().get("termId");
            taxonomy = block.context().get("taxonomy");
        }
        if (taxonomy == null || !taxonomy.isTextual() || !PhpValues.truthy(taxonomy)) {
            return Optional.empty();
        }
        return read(id, taxonomy.textValue()).map(term -> new Named(term, id));
    }

    private Optional<TermSnapshot> read(JsonNode idNode, String taxonomy) {
        // an id empty as PHP reads it is 0 to PHP's (int) too
        long id = PhpValues.toLong(idNode);
        if (id <= 0) {
            return Optional.empty();
        }
        Optional<TaxonomyDefinition> definition = taxonomies.find(taxonomy);
        if (definition.isEmpty()) {
            return Optional.empty();
        }
        if (definition.get().publiclyQueryable()) {
            Optional<TermSnapshot> held = TermReads.held(renders.scope(), id, taxonomy);
            if (held.isPresent()) {
                return held;
            }
        }
        return terms.findForBinding(TermId.of(id), taxonomy);
    }

    /**
     * The value of {@code field} for {@code term}, named by {@code id}; empty for a field WordPress gives no value.
     */
    private Optional<String> value(String field, TermSnapshot term, JsonNode id) {
        return switch (field) {
            // the id as the block gave it, as PHP's (string) writes it ("Array" for a list)
            case "id" -> Optional.of(Kses.escAttr(PhpValues.phpString(id)));
            case "name" -> Optional.of(Kses.escAttr(PostTermsRenderer.name(term.taxonomy(), term)));
            case "link" -> Optional.of(kses.escUrl(TermNameRenderer.link(links, term)));
            case "slug" -> Optional.of(Kses.escAttr(term.slug()));
            case "description" -> Optional.of(kses.post(term.description()));
            case "parent" ->
                Optional.of(Long.toString(term.parent().map(TermId::value).orElse(0L)));
            case "count" -> Optional.of(Integer.toString(term.count()));
            default -> Optional.empty();
        };
    }
}
