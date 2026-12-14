package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/query-title}, as WordPress's render callback writes it: {@code <tag wrapper>title</tag>}.
 *
 * <ul>
 *   <li>Nothing is written without a {@code type} (or an empty one), for {@code archive} off an archive, for
 *       {@code search} off a search, and for {@code post-type} without a post type or with one that is not
 *       registered. The post type is the context's {@code query.postType} when it is set, else the global post's
 *       type; a list or an object names none.
 *   <li>The title starts empty. On an archive it becomes the archive title ({@link ArchiveTitles}); on a search
 *       (also one inside an archive, and whatever the {@code type}) {@code Search results for: “q”} with the search
 *       query attribute-escaped, or {@code Search results} when {@code showSearchTerm} is empty as PHP reads it; for
 *       {@code post-type} the type's {@code singular_name} label, as {@code Post Type: “name”} unless
 *       {@code showPrefix} is empty. So a {@code type} WordPress does not know writes the archive or search title, or
 *       an empty heading.
 *   <li>{@code showPrefix} empty as PHP reads it drops the archive title's prefix and its {@code <span>}.
 *   <li>The tag is {@code p} for a {@code level} PHP's {@code (int)} reads as 0, {@code h1} to {@code h6} for 1 to 6,
 *       and the default {@code h1} for anything else, where WordPress writes the tag it gets ({@code h7},
 *       {@code h-1}, {@code h10} for {@code "1e1"}).
 *   <li>The wrapper's extra class is {@code has-text-align-<textAlign>} for a legacy {@code textAlign} that is not
 *       empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class QueryTitleRenderer implements BlockRenderer {

    static final String NAME = "core/query-title";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final UserProfiles users;
    private final PostTypes types;
    private final PostDataBinding dates;
    private final RenderChains chains;

    @Inject
    public QueryTitleRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            Terms terms,
            Taxonomies taxonomies,
            UserProfiles users,
            PostTypes types,
            PostDataBinding dates,
            RenderChains chains) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.users = Objects.requireNonNull(users, "users");
        this.types = Objects.requireNonNull(types, "types");
        this.dates = Objects.requireNonNull(dates, "dates");
        this.chains = Objects.requireNonNull(chains, "chains");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        JsonNode typeNode = attributes.get("type");
        if (!PhpValues.truthy(typeNode)) {
            return "";
        }
        String type = PhpValues.phpString(typeNode);
        RenderScope scope = renders.scope();
        Optional<MainQuery> main = scope.mainQuery();
        boolean archive = main.isPresent() && main.get().is("is_archive");
        boolean search = main.isPresent() && main.get().is("is_search");
        JsonNode postType = postType(context, scope);
        if ((type.equals("archive") && !archive)
                || (type.equals("search") && !search)
                || (type.equals("post-type") && !PhpValues.truthy(postType))) {
            return "";
        }
        boolean prefix = PhpValues.truthy(attributes.get("showPrefix"));
        String title = "";
        if (archive) {
            title = ArchiveTitles.title(
                    scope, prefix, new ArchiveTitles.Reads(terms, taxonomies, users, types, dates.zone(), chains));
        }
        if (search) {
            title = PhpValues.truthy(attributes.get("showSearchTerm"))
                    ? "Search results for: &#8220;"
                            + Kses.escAttr(main.get().queryVar("s").orElse("")) + "&#8221;"
                    : "Search results";
        }
        if (type.equals("post-type")) {
            Optional<String> singular = postType.isContainerNode()
                    ? Optional.empty()
                    : types.find(PhpValues.phpString(postType))
                            .map(definition -> definition.labels().getOrDefault("singular_name", ""));
            if (singular.isEmpty()) {
                return "";
            }
            title = prefix ? "Post Type: &#8220;" + singular.get() + "&#8221;" : singular.get();
        }
        JsonNode textAlign = attributes.get("textAlign");
        String align = PhpValues.truthy(textAlign) ? "has-text-align-" + PhpValues.phpString(textAlign) : "";
        String tag = tag(attributes.get("level"));
        return "<" + tag + " " + wrapper.attributes(Map.of("class", align)) + ">" + title + "</" + tag + ">";
    }

    /**
     * The post type the block names: the context's {@code query.postType} when it is set (not null), else the global
     * post's type; JSON null when there is neither.
     */
    private static JsonNode postType(BlockRenderContext context, RenderScope scope) {
        JsonNode query = context.blockContext().get("query");
        if (query != null && query.isObject()) {
            JsonNode given = query.get("postType");
            if (given != null && !given.isNull()) {
                return given;
            }
        }
        return PostReads.globalPost(scope)
                .map(PostSnapshot::type)
                .<JsonNode>map(TextNode::valueOf)
                .orElse(NullNode.getInstance());
    }

    /**
     * The title's tag for a prepared {@code level}: {@code p} when PHP's {@code (int)} reads 0, {@code h1} to
     * {@code h6} for 1 to 6, else the default {@code h1}. A level the type's schema refused has become the default 1.
     */
    static String tag(JsonNode level) {
        if (level == null || level.isNull()) {
            return "h1";
        }
        long n = PhpValues.toLong(level);
        if (n == 0) {
            return "p";
        }
        return n >= 1 && n <= 6 ? "h" + n : "h1";
    }
}
