package org.quarkword.front.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.front.FrontLinks;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Permalinks;
import org.quarkword.front.QueriedObject;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.taxonomy.Taxonomies;

/**
 * The request's REST route, canonical URL and shortlink, read from the request's queried object and the current
 * site's options, types and taxonomies. Called while a front-end request is answered.
 */
@ApplicationScoped
public class DefaultFrontLinks implements FrontLinks {

    @Inject
    FrontUrls urls;

    @Inject
    Permalinks permalinks;

    @Inject
    SiteContext site;

    @Inject
    PostTypes types;

    @Inject
    Taxonomies taxonomies;

    @Inject
    PostRepository repository;

    @Override
    public Optional<String> restRoute(FrontRequest request) {
        Objects.requireNonNull(request, "request");
        Optional<QueriedObject> queried = request.queriedObject();
        if (queried.isEmpty() || request.flags().is404()) {
            return Optional.empty();
        }
        if (request.flags().singular() && queried.get() instanceof QueriedObject.Post post) {
            return types.find(post.post().type())
                    .filter(PostTypeDefinition::showInRest)
                    .map(type -> "/wp/v2/" + type.restBase().orElse(type.key()) + "/" + post.id());
        }
        if ((request.flags().category()
                        || request.flags().tag()
                        || request.flags().tax())
                && queried.get() instanceof QueriedObject.Term term) {
            return taxonomies
                    .find(term.term().taxonomy())
                    .filter(TaxonomyDefinition::showInRest)
                    .map(taxonomy -> "/wp/v2/" + taxonomy.restBase().orElse(taxonomy.key()) + "/" + term.id());
        }
        if (request.flags().author() && queried.get() instanceof QueriedObject.Author author) {
            return Optional.of("/wp/v2/users/" + author.id());
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> canonical(FrontRequest request) {
        Objects.requireNonNull(request, "request");
        if (!request.flags().singular() || !(request.queriedObject().orElse(null) instanceof QueriedObject.Post post)) {
            return Optional.empty();
        }
        if (post.id() <= 0 || !status(post.post()).equals("publish")) {
            return Optional.empty();
        }
        String url = permalinks.post(post.post());
        if (request.page() >= 2) {
            String number = Integer.toString(request.page());
            url = permalinks.plain()
                    ? PhpUrls.addQueryArg("page", number, url)
                    : PhpUrls.trailingslashit(url) + number + (permalinks.trailingSlashes() ? "/" : "");
        }
        return Optional.of(url);
    }

    @Override
    public Optional<String> shortlink(FrontRequest request) {
        Objects.requireNonNull(request, "request");
        if (!request.flags().singular() || !(request.queriedObject().orElse(null) instanceof QueriedObject.Post post)) {
            return Optional.empty();
        }
        long id = post.id();
        if (id <= 0) {
            return Optional.empty();
        }
        SiteOptions options = site.options();
        if (post.post().type().equals("page")
                && options.string("show_on_front", "posts").equals("page")
                && options.number("page_on_front", 0) == id) {
            return Optional.of(urls.home("/"));
        }
        boolean publicType =
                types.find(post.post().type()).map(PostTypeDefinition::publicly).orElse(false);
        return publicType ? Optional.of(urls.home("?p=" + id)) : Optional.empty();
    }

    /**
     * WordPress's {@code get_post_status}: an attachment inheriting its status has its parent's ({@code publish}
     * without a parent; a trashed parent's status before trashing); an attachment's own status is kept when private,
     * trashed or auto-draft and reads as {@code publish} otherwise. A trashed parent without a saved status (missing,
     * empty or {@code 0}) reads as {@code publish}. Any other post has its own status.
     */
    private String status(PostSnapshot post) {
        if (!post.type().equals("attachment")) {
            return post.status();
        }
        String own = post.status();
        if (!own.equals("inherit")) {
            return own.equals("private") || own.equals("trash") || own.equals("auto-draft") ? own : "publish";
        }
        Optional<PostSnapshot> parent = post.parent()
                .filter(id -> !id.equals(post.id()))
                .flatMap(id -> repository.findPost(site.siteId(), PostId.of(id.value())))
                .map(PostEntity::toSnapshot);
        if (parent.isEmpty()) {
            return "publish";
        }
        String status = parent.get().status();
        if (status.equals("trash")) {
            return parent.get().meta().getOrDefault("_wp_trash_meta_status", List.of()).stream()
                    .findFirst()
                    .map(JsonNode::asText)
                    .filter(saved -> !saved.isEmpty() && !saved.equals("0"))
                    .orElse("publish");
        }
        return status;
    }
}
