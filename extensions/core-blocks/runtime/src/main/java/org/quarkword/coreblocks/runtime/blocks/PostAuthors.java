package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;

/**
 * The author the post author, author name and author biography blocks show, as WordPress chooses it.
 *
 * <ul>
 *   <li>When the block context sets {@code postId} (whatever its value), the author of the post it names, read as the
 *       viewer may read it: none for an id that is not an integer above 0 or a text of ASCII digits, for a post the
 *       viewer may not read, and for a post without an author.
 *   <li>Otherwise the main query's {@code author} variable, when it is an integer above 0 written in ASCII digits (an
 *       author archive). An id that names no user is still an author: WordPress shows it with an empty name, the
 *       default avatar and a link to that id's posts.
 *   <li>With the post type check, none when the context sets {@code postType} to a type that is not registered or
 *       does not support {@code author}, or to a list or an object.
 * </ul>
 *
 * Public like the core renderers that inject it; it is not an API.
 */
@ApplicationScoped
public class PostAuthors {

    /** An author: its id and, when a user has that id, its profile. */
    public record Author(UserId id, Optional<UserProfile> profile) {

        public Author {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(profile, "profile");
        }

        /** The stored display name, as it is; empty for an id no user has. */
        public String displayName() {
            return profile.map(UserProfile::displayName).orElse("");
        }

        /** The stored biography, as it is; empty when there is none. */
        public String biography() {
            return profile.flatMap(UserProfile::bio).orElse("");
        }
    }

    private final BlockRenders renders;
    private final UserProfiles profiles;
    private final PostTypes types;

    @Inject
    public PostAuthors(BlockRenders renders, UserProfiles profiles, PostTypes types) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.profiles = Objects.requireNonNull(profiles, "profiles");
        this.types = Objects.requireNonNull(types, "types");
    }

    /**
     * The author the block {@code context} shows; empty when it shows none. {@code checkSupport} adds the post type
     * check (the post author and author name blocks; the biography has none).
     */
    public Optional<Author> author(BlockRenderContext context, boolean checkSupport) {
        Objects.requireNonNull(context, "context");
        if (checkSupport && !supported(context.blockContext().get("postType"))) {
            return Optional.empty();
        }
        RenderScope scope = renders.scope();
        Optional<UserId> id;
        if (PostReads.hasContextPostId(context)) {
            id = PostReads.contextPost(context, scope).flatMap(PostSnapshot::author);
        } else {
            long given = PhpValues.positiveId(TextNode.valueOf(
                    scope.mainQuery().flatMap(query -> query.queryVar("author")).orElse("")));
            id = given > 0 ? Optional.of(UserId.of(given)) : Optional.empty();
        }
        return id.map(user -> new Author(user, profile(scope, user)));
    }

    /** The profile of {@code user}: as its loop primed it, else read. */
    private Optional<UserProfile> profile(RenderScope scope, UserId user) {
        return LoopCaches.of(scope).author(user).orElseGet(() -> profiles.find(user));
    }

    /** Whether a context {@code postType} lets the block show an author: unset, or a type supporting authors. */
    private boolean supported(JsonNode type) {
        if (type == null || type.isNull()) {
            return true;
        }
        if (type.isContainerNode()) {
            // PHP stops the page: a list or an object cannot name a post type
            return false;
        }
        return types.supports(PhpValues.phpString(type), "author");
    }
}
