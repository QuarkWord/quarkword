package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;

/**
 * The post WordPress's post binding sources ({@code core/post-data}, {@code core/post-meta}) read, and whether they may
 * read it.
 *
 * <ul>
 *   <li>The id is the block's {@code id} attribute (as its type's schema let it through) for
 *       {@code core/navigation-link} and {@code core/navigation-submenu} under {@code core/post-data}, else the block
 *       context's {@code postId}.
 *   <li>An id empty as PHP reads it ({@code 0}, {@code ""}, {@code "0"}, false, null, an empty list) gives no value
 *       ({@link None}).
 *   <li>A numeric id (a number, or a text PHP reads as one, such as {@code " 7"} or {@code "7.5"}) names the post
 *       PHP's {@code (int)} of it gives. When that post exists on the current site, it is read as the viewer may read
 *       it ({@code scope.post}) and then checked as WordPress checks it: it is publicly viewable (a viewable type and
 *       status), or the viewer may {@code read_post} it, and its password, if any, was given in this request.
 *       Otherwise there is no value ({@link Refused}).
 *   <li>Any other id, and a numeric one that names no post of the site (0 or less, an id no post has, another site's
 *       post), falls back to the global post for those checks, as WordPress's {@code get_post} does: the global post
 *       must be publicly viewable and its password given ({@code read_post} is asked of the missing id, which no one
 *       has). Then the sources read the missing post ({@link Missing}); without a global post, or when it fails the
 *       checks, there is no value ({@link Refused}).
 *   <li>{@code core/post-meta} reads a negative numeric id further ({@link #resolveForMeta}): once the global post
 *       passed those checks, WordPress reads the meta of the post with the positive id. That post is read when the
 *       checks above pass for it; otherwise, and when it is no post of the site, the source reads a missing post
 *       (core-blocks D85: WordPress reads the meta of any post there, for example a draft, a private post, a post of
 *       a type that is not publicly viewable such as a synced pattern, or a protected post without its password).
 * </ul>
 */
final class BindingPosts {

    /** What an id resolves to. */
    sealed interface Resolved permits Readable, Missing, Refused, None {}

    /** A post the source reads. */
    record Readable(PostSnapshot post) implements Resolved {
        Readable {
            Objects.requireNonNull(post, "post");
        }
    }

    /** An id that names no post, whose fallback checks on the global post passed: the source reads a missing post. */
    record Missing() implements Resolved {}

    /** A post, or a fallback global post, the source may not read: no value. */
    record Refused() implements Resolved {}

    /** No id: no value. */
    record None() implements Resolved {}

    private static final String POST_DATA = "core/post-data";

    private BindingPosts() {}

    /** The id {@code call} names for the source {@code source}: see the class description. */
    static JsonNode id(BindingCall call, String source) {
        BlockInstance block = call.block();
        String name = block.name().orElse("");
        if (source.equals(POST_DATA)
                && (name.equals("core/navigation-link") || name.equals("core/navigation-submenu"))) {
            return block.attributes().get("id");
        }
        return block.context().get("postId");
    }

    /** The post {@code id} resolves to for the request's viewer; see the class description. */
    static Resolved resolve(
            JsonNode id, RenderScope scope, RenderChains chains, PostLookups lookups, PostPermissions permissions) {
        if (!PhpValues.truthy(id)) {
            return new None();
        }
        if (SavedPosts.isNumeric(id)) {
            long value = PhpValues.toLong(id);
            if (value > 0) {
                PostId named = PostId.of(value);
                Optional<PostSnapshot> read = scope.post(named);
                if (read.isPresent()) {
                    return readable(read.get(), chains, permissions) ? new Readable(read.get()) : new Refused();
                }
                if (lookups.typeAndStatus(named).isPresent()) {
                    // a post the viewer may not read at all
                    return new Refused();
                }
            }
        }
        return fallBack(scope, chains, permissions);
    }

    /**
     * {@link #resolve} for {@code core/post-meta}: a numeric id whose PHP {@code (int)} is below 0 first runs the
     * checks on the global post; once they pass, the post with the positive id ({@code absint}) is read when it is
     * publicly viewable or the viewer may {@code read_post} it and its password, if any, was given. Otherwise, and when
     * that id names no post of the site, the source reads a missing post. {@link Long#MIN_VALUE} names no post.
     */
    static Resolved resolveForMeta(
            JsonNode id, RenderScope scope, RenderChains chains, PostLookups lookups, PostPermissions permissions) {
        if (!PhpValues.truthy(id) || !SavedPosts.isNumeric(id)) {
            return resolve(id, scope, chains, lookups, permissions);
        }
        long value = PhpValues.toLong(id);
        if (value >= 0) {
            return resolve(id, scope, chains, lookups, permissions);
        }
        Resolved fallBack = fallBack(scope, chains, permissions);
        if (!(fallBack instanceof Missing) || value == Long.MIN_VALUE) {
            return fallBack;
        }
        Optional<PostSnapshot> read = scope.post(PostId.of(-value));
        if (read.isPresent() && readable(read.get(), chains, permissions)) {
            return new Readable(read.get());
        }
        // a post the viewer may not read keeps reading as missing (core-blocks D85)
        return fallBack;
    }

    /** Whether the viewer may read {@code post}: publicly viewable or {@code read_post}, and its password given. */
    private static boolean readable(PostSnapshot post, RenderChains chains, PostPermissions permissions) {
        boolean allowed = permissions.publiclyViewable(post) || permissions.can("read_post", post);
        return allowed && !chains.passwordRequired(post);
    }

    /** An id that names no post: the checks run on the global post ({@link Missing} when they pass). */
    private static Resolved fallBack(RenderScope scope, RenderChains chains, PostPermissions permissions) {
        Optional<PostSnapshot> global = PostReads.globalPost(scope);
        if (global.isEmpty() || !permissions.publiclyViewable(global.get()) || chains.passwordRequired(global.get())) {
            return new Refused();
        }
        return new Missing();
    }
}
