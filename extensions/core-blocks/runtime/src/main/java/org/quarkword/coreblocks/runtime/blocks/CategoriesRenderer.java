package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.coreblocks.runtime.blocks.CategoryLists.Current;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermOrder;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/categories}, as WordPress's render callback writes it from {@code wp_list_categories} and
 * {@code wp_dropdown_categories} (see {@link CategoryLists} for the items):
 *
 * <ul>
 *   <li>The terms of the {@code taxonomy} attribute (default {@code category}), by name, with empty terms hidden unless
 *       {@code showEmpty}, the top level only with {@code showOnlyTopLevel}, nested with {@code showHierarchy}; with
 *       {@code showPostCounts} each shows its count, padded with the posts below it when nested (published posts
 *       only, whoever views). Terms are read as the viewer may read them: a taxonomy the viewer may not read shows no
 *       term (D61). Categories are not capped.
 *   <li>A list: {@code <ul wrapper>} (classes {@code wp-block-categories-list wp-block-categories-taxonomy-<taxonomy>})
 *       holding the items, or, without any, {@code <li class="cat-item-none">} and the taxonomy's {@code no_terms}
 *       label. On a term archive of the taxonomy the queried term is the current one; inside a Query whose context
 *       has {@code enhancedPagination}, every link gets {@code data-wp-on--click="core/query::actions.navigate"}.
 *   <li>{@code displayAsDropdown}: {@code <div wrapper>} (class {@code wp-block-categories-dropdown}) holding the
 *       label (the {@code label} attribute through {@code wp_kses_post}, else the taxonomy's name label; screen-reader
 *       text without {@code showLabel}), a select named by the taxonomy's query variable whose first option is
 *       {@code Select <singular name>} (selected when nothing else is listed), the terms by slug (the one the query
 *       variable names selected), and WordPress's script that follows the selected option.
 *   <li>A taxonomy that is not registered writes what WordPress writes through its warnings: an empty list, or a
 *       dropdown without label nor name whose one option is empty and selected.
 * </ul>
 *
 * Each block takes the request's next number ({@code wp-block-categories-<n>}, list or dropdown alike), as WordPress's
 * counter does.
 */
@ApplicationScoped
public class CategoriesRenderer implements BlockRenderer {

    static final String NAME = "core/categories";

    /** The script after the select, before and after its JSON arguments, as WordPress prints it. */
    static final String SCRIPT_HEAD = "<script>\n( ( [ dropdownId, homeUrl ] ) => {\n"
            + "\t\tconst dropdown = document.getElementById( dropdownId );\n"
            + "\t\tfunction onSelectChange() {\n"
            + "\t\t\tsetTimeout( () => {\n"
            + "\t\t\t\tif ( 'escape' === dropdown.dataset.lastkey ) {\n"
            + "\t\t\t\t\treturn;\n"
            + "\t\t\t\t}\n"
            + "\t\t\t\t// Only navigate if a valid term is selected (not the default \"Select [taxonomy]\" option)\n"
            + "\t\t\t\tif ( dropdown.value && dropdown.value !== '-1' && dropdown instanceof HTMLSelectElement ) {\n"
            + "\t\t\t\t\tconst url = new URL( homeUrl );\n"
            + "\t\t\t\t\turl.searchParams.set( dropdown.name, dropdown.value );\n"
            + "\t\t\t\t\tlocation.href = url.href;\n"
            + "\t\t\t\t}\n"
            + "\t\t\t}, 250 );\n"
            + "\t\t}\n"
            + "\t\tfunction onKeyUp( event ) {\n"
            + "\t\t\tif ( 'Escape' === event.key ) {\n"
            + "\t\t\t\tdropdown.dataset.lastkey = 'escape';\n"
            + "\t\t\t} else {\n"
            + "\t\t\t\tdelete dropdown.dataset.lastkey;\n"
            + "\t\t\t}\n"
            + "\t\t}\n"
            + "\t\tfunction onClick() {\n"
            + "\t\t\tdelete dropdown.dataset.lastkey;\n"
            + "\t\t}\n"
            + "\t\tdropdown.addEventListener( 'keyup', onKeyUp );\n"
            + "\t\tdropdown.addEventListener( 'click', onClick );\n"
            + "\t\tdropdown.addEventListener( 'change', onSelectChange );\n"
            + "\t} )( ";

    static final String SCRIPT_TAIL = " );\n//# sourceURL=build_dropdown_script_block_core_categories\n</script>\n\n";

    /** The request's count of categories blocks: a slot of its render scope. */
    private static final class Counter {
        private int count;
    }

    private static final Kses KSES = Kses.wordPress();

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final LinkBuilder links;

    @Inject
    public CategoriesRenderer(
            BlockRenders renders, BlockWrapper wrapper, Terms terms, Taxonomies taxonomies, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        int number = ++scope.slot(Counter.class, Counter::new).count;
        JsonNode taxonomyValue = attributes.get("taxonomy");
        String taxonomyName =
                taxonomyValue != null && taxonomyValue.isTextual() ? taxonomyValue.textValue() : "category";
        Optional<TaxonomyDefinition> taxonomy = taxonomies.find(taxonomyName);
        boolean counts = PhpValues.truthy(attributes.get("showPostCounts"));
        boolean hierarchical = PhpValues.truthy(attributes.get("showHierarchy"));
        List<TermSnapshot> found =
                taxonomy.isPresent() ? read(taxonomyName, hierarchical, counts, attributes) : List.of();
        // the class keeps the name as WordPress's wrapper writes it, without NUL
        String typeClass = "wp-block-categories-taxonomy-" + Kses.noNull(taxonomyName);

        if (PhpValues.truthy(attributes.get("displayAsDropdown"))) {
            String id = "wp-block-categories-" + number;
            String queryVar = taxonomy.flatMap(TaxonomyDefinition::queryVar).orElse("");
            String selected = queryVar.isEmpty()
                    ? ""
                    : scope.mainQuery().flatMap(main -> main.queryVar(queryVar)).orElse("");
            String label = PhpValues.truthy(attributes.get("label"))
                    ? KSES.post(PhpValues.phpString(attributes.get("label")))
                    : taxonomy.map(definition -> label(definition, "name")).orElse("");
            String labelClass = "wp-block-categories__label"
                    + (PhpValues.truthy(attributes.get("showLabel")) ? "" : " screen-reader-text");
            // the first option goes through the names' filter; the label and no_terms through none, as in WordPress
            String none = CategoryLists.filter("Select "
                    + taxonomy.map(definition -> label(definition, "singular_name"))
                            .orElse(""));
            StringBuilder select = new StringBuilder("<select  name='")
                    .append(Kses.escAttr(queryVar))
                    .append("' id='")
                    .append(id)
                    .append("' class='postform'>\n");
            if (taxonomy.isEmpty()) {
                // WordPress walks its error as one nameless term
                select.append("\t<option value='-1'>")
                        .append(none)
                        .append("</option>\n\t<option class=\"level-0\" value=\"\" selected=\"selected\">")
                        .append(counts ? "&nbsp;&nbsp;(0)" : "")
                        .append("</option>\n");
            } else if (found.isEmpty()) {
                select.append("\t<option value='-1' selected='selected'>")
                        .append(none)
                        .append("</option>\n");
            } else {
                select.append("\t<option value='-1'")
                        .append(selected.equals("-1") ? " selected='selected'" : "")
                        .append('>')
                        .append(none)
                        .append("</option>\n")
                        .append(CategoryLists.options(found, hierarchical, counts, selected));
            }
            select.append("</select>");
            return "<div " + wrapper.attributes(Map.of("class", "wp-block-categories-dropdown " + typeClass))
                    + "><label class=\"" + labelClass + "\" for=\"" + id + "\">" + label + "</label>" + select
                    + script(id) + "</div>";
        }

        String items;
        if (found.isEmpty()) {
            String noTerms =
                    taxonomy.map(definition -> label(definition, "no_terms")).orElse("");
            items = noTerms.isEmpty() ? "" : "<li class=\"cat-item-none\">" + noTerms + "</li>";
        } else {
            items = CategoryLists.list(
                    found,
                    hierarchical,
                    counts,
                    current(scope, taxonomyName),
                    term -> TermNameRenderer.link(links, term));
            if (PhpValues.truthy(context.blockContext().get("enhancedPagination"))) {
                items = navigating(items);
            }
        }
        return "<ul " + wrapper.attributes(Map.of("class", "wp-block-categories-list " + typeClass)) + ">" + items
                + "</ul>";
    }

    /**
     * The terms the block lists: by name, ascending; empty terms hidden unless {@code showEmpty}; nested and, with
     * counts, padded when {@code showHierarchy}; the top level only with {@code showOnlyTopLevel}. None when the
     * viewer may not read the taxonomy.
     */
    private List<TermSnapshot> read(String taxonomy, boolean hierarchical, boolean counts, ObjectNode attributes) {
        TermQuery.Builder query = TermQuery.builder()
                .taxonomies(taxonomy)
                .orderBy(TermOrder.NAME)
                .order("ASC")
                .hideEmpty(!PhpValues.truthy(attributes.get("showEmpty")))
                .hierarchical(hierarchical)
                .padCounts(counts && hierarchical);
        if (PhpValues.truthy(attributes.get("showOnlyTopLevel"))) {
            query.parent(0);
        }
        try {
            List<TermSnapshot> found = terms.query(query.build());
            if (!taxonomy.equals("post_format")) {
                return found;
            }
            // a format's name is its label, as WordPress reads format terms
            return found.stream()
                    .map(term -> new TermSnapshot(
                            term.id(),
                            term.site(),
                            term.taxonomy(),
                            PostTermsRenderer.name(taxonomy, term),
                            term.slug(),
                            term.description(),
                            term.parent(),
                            term.count(),
                            term.version()))
                    .toList();
        } catch (UnauthorizedException | ForbiddenException | TermException | PostException refused) {
            // a taxonomy the viewer may not read lists nothing
            return List.of();
        }
    }

    /**
     * The current term: the queried term on a category, tag or taxonomy archive of {@code taxonomy}, with its parent
     * and ancestors, as the viewer may read it.
     */
    private Optional<Current> current(RenderScope scope, String taxonomy) {
        Optional<MainQuery> main = scope.mainQuery();
        if (main.isEmpty()
                || !(main.get().is("is_category")
                        || main.get().is("is_tax")
                        || main.get().is("is_tag"))
                || !(main.get().queried().orElse(null) instanceof Queried.Term queried)
                || !queried.taxonomy().equals(taxonomy)) {
            return Optional.empty();
        }
        try {
            Optional<TermSnapshot> term = terms.find(queried.term(), taxonomy);
            if (term.isEmpty()) {
                return Optional.empty();
            }
            Set<TermId> ancestors = new HashSet<>(terms.ancestors(queried.term(), taxonomy));
            return Optional.of(new Current(queried.term(), term.get().parent(), ancestors));
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return Optional.empty();
        }
    }

    /** Every link of {@code items} with the Query's client navigation. */
    private static String navigating(String items) {
        HtmlTagProcessor processor = new HtmlTagProcessor(items);
        while (processor.nextTag(TagQuery.tag("a"))) {
            processor.setAttribute("data-wp-on--click", "core/query::actions.navigate");
        }
        return processor.getUpdatedHtml();
    }

    /** A taxonomy's label, "" when it has none. */
    private static String label(TaxonomyDefinition taxonomy, String name) {
        String label = taxonomy.labels().get(name);
        return label == null ? "" : label;
    }

    /** The script that follows the select {@code id}, its arguments the id and the home URL. */
    private String script(String id) {
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        JsonNode arguments = nodes.arrayNode().add(id).add(links.home());
        // both are texts, which PHP always encodes
        String json = PhpJsonEncode.tryEncode(arguments, true, true).orElse("null");
        return SCRIPT_HEAD + json + SCRIPT_TAIL;
    }
}
