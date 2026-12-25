package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * The rules navigation links and submenus share: whether an item renders, whether it is current, its link attributes.
 */
final class NavigationItems {

    /** The submenu chevron WordPress writes after an item that has a submenu, as its run prints it. */
    static final String SUBMENU_ICON = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\""
            + " viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path"
            + " d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg>";

    private NavigationItems() {}

    /**
     * Whether an item renders at all, as WordPress decides it before anything else. An item that links to a post type
     * ({@code kind} exactly {@code post-type}, or {@code type} exactly {@code post} or {@code page}) and has a numeric
     * {@code id} renders only when that id names a post whose status is {@code publish}: a draft, pending, scheduled,
     * private or trashed post, and a missing one, hide it, whoever views (an administrator who may read a private page
     * still gets nothing). The id is read as {@code get_post} reads it ({@link SavedPosts#getPost}): an empty one (0)
     * names the global post. Any other item renders, whatever its id names.
     */
    static boolean shouldRender(ObjectNode attributes, RenderScope scope) {
        boolean postType = "post-type".equals(text(attributes.get("kind")))
                || "post".equals(text(attributes.get("type")))
                || "page".equals(text(attributes.get("type")));
        JsonNode id = attributes.get("id");
        if (!postType || id == null || id.isNull() || !SavedPosts.isNumeric(id)) {
            return true;
        }
        return SavedPosts.getPost(id, scope)
                .map(post -> post.status().equals("publish"))
                .orElse(false);
    }

    /**
     * Whether an item is the current one, as WordPress decides it:
     *
     * <ul>
     *   <li>its {@code id}, read as PHP's {@code (int)}, is the queried object's id (a post's, a term's or an
     *       author's; a post type archive's is 0 and matches nothing), and the queried object has a property named by
     *       {@code kind}, with every {@code -} turned into {@code _}, that is not empty ({@link QueriedProperties}); an
     *       empty {@code kind} reads as {@code post_type}. So a {@code post-type} link to the viewed page is current,
     *       a {@code taxonomy} link with the same number is not, and a {@code taxonomy} link on its term's archive is;
     *   <li>or the request is a post type archive and the item's {@code url} is exactly that type's archive link.
     * </ul>
     *
     * False without a main query, as in a REST render.
     */
    static boolean active(ObjectNode attributes, RenderScope scope, LinkBuilder links, QueriedProperties properties) {
        Optional<MainQuery> found = scope.mainQuery();
        if (found.isEmpty()) {
            return false;
        }
        MainQuery query = found.get();
        JsonNode id = attributes.get("id");
        if (id != null && !id.isNull() && query.queried().isPresent()) {
            Queried queried = query.queried().get();
            long queriedId = queriedId(queried);
            if (queriedId != 0 && PhpValues.toLong(id) == queriedId) {
                JsonNode kind = attributes.get("kind");
                String property =
                        PhpValues.truthy(kind) ? PhpValues.phpString(kind).replace('-', '_') : "post_type";
                if (properties.nonEmpty(queried, property)) {
                    return true;
                }
            }
        }
        JsonNode url = attributes.get("url");
        if (query.is("is_post_type_archive")
                && url != null
                && url.isTextual()
                && query.queried().orElse(null) instanceof Queried.PostType type) {
            return links.postTypeArchive(type.postType())
                    .map(archive -> archive.equals(url.textValue()))
                    .orElse(false);
        }
        return false;
    }

    /**
     * The attributes after a link's {@code href}, as WordPress writes them: {@code aria-current="page"} when
     * {@code active}; {@code target="_blank"} with WordPress's spaces when {@code opensInNewTab} is exactly true (no
     * {@code rel} is added for it); {@code rel} attribute-escaped when it is set (even to {@code ""}), else
     * {@code rel="nofollow"} for a legacy {@code nofollow} that is not empty as PHP reads it; {@code title}
     * attribute-escaped when it is set.
     */
    static String linkAttributes(ObjectNode attributes, boolean active) {
        StringBuilder out = new StringBuilder();
        if (active) {
            out.append(" aria-current=\"page\"");
        }
        JsonNode newTab = attributes.get("opensInNewTab");
        if (newTab != null && newTab.isBoolean() && newTab.booleanValue()) {
            out.append(" target=\"_blank\"  ");
        }
        JsonNode rel = attributes.get("rel");
        if (rel != null && !rel.isNull()) {
            out.append(" rel=\"").append(Kses.escAttr(PhpValues.phpString(rel))).append('"');
        } else if (PhpValues.truthy(attributes.get("nofollow"))) {
            out.append(" rel=\"nofollow\"");
        }
        JsonNode title = attributes.get("title");
        if (title != null && !title.isNull()) {
            out.append(" title=\"")
                    .append(Kses.escAttr(PhpValues.phpString(title)))
                    .append('"');
        }
        return out.toString();
    }

    /** {@code get_queried_object_id()}: the queried post's, term's or user's id, 0 for a post type. */
    private static long queriedId(Queried queried) {
        return switch (queried) {
            case Queried.Post post -> post.post().id().value();
            case Queried.Term term -> term.term().value();
            case Queried.Author author -> author.user().value();
            case Queried.PostType type -> 0;
        };
    }

    /** A text value as it is; null for anything else. */
    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : null;
    }
}
