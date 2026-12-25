package org.quarkword.coreblocks.runtime.blocks;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * What a loop reads once per query, as WordPress primes its caches for a query's posts ({@code update_post_caches},
 * {@code update_post_author_caches}): the posts themselves (into the request's post cache,
 * {@link RenderScope#primePosts}), their authors' profiles and their terms of every public or publicly queryable
 * taxonomy of their types. The post blocks inside the loop read here first and read the database themselves only for
 * what is not held. One per request, a slot of its render scope, so two requests never share one.
 *
 * <p>Nothing held here shows a viewer more than the blocks' own reads would:
 *
 * <ul>
 *   <li>The posts are primed with the request's read rule for the current viewer, kept apart per viewer and site by
 *       the post cache.
 *   <li>A post's terms are read through {@link Terms#postTerms(java.util.Collection, String)}, with its post and
 *       taxonomy read checks for the viewer who primed them, and served only while the post cache gives the current
 *       viewer the very post read that was primed: another viewer, another site, or a post written since (saved,
 *       trashed, restored, deleted, re-parented) reads its terms itself. New terms of a post, and a renamed or deleted
 *       term, forget them ({@link LoopCacheWrites}).
 *   <li>A profile is read as {@link UserProfiles#find} reads it, which checks nothing; the blocks take the author from
 *       their own read of the post.
 * </ul>
 */
final class LoopCaches {

    /** The post cache's read of each primed post, when it was primed. */
    private final Map<PostId, PostSnapshot> primed = new HashMap<>();

    private final Map<UserId, Optional<UserProfile>> authors = new HashMap<>();

    private final Map<PostId, Map<String, List<TermSnapshot>>> terms = new HashMap<>();

    /** The request's loop caches. */
    static LoopCaches of(RenderScope scope) {
        return Objects.requireNonNull(scope, "scope").slot(LoopCaches.class, LoopCaches::new);
    }

    /**
     * Reads, for {@code posts} (a query's posts, in its order), what the post blocks of its loop read: the posts into
     * the request's post cache, the profiles of their authors, and their terms of each public or publicly queryable
     * taxonomy of their types, one batch per taxonomy. Posts already primed for this viewer, and still as primed, are
     * not read again; a taxonomy the viewer may not read is left to the blocks.
     */
    void prime(
            RenderScope scope, List<PostSnapshot> posts, UserProfiles users, Terms termReads, Taxonomies taxonomies) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(posts, "posts");
        List<PostId> ids = new ArrayList<>(
                new LinkedHashSet<>(posts.stream().map(PostSnapshot::id).toList()));
        scope.primePosts(ids);
        List<PostSnapshot> fresh = new ArrayList<>();
        for (PostId id : ids) {
            Optional<PostSnapshot> read = scope.post(id);
            if (read.isPresent() && !current(scope, id)) {
                fresh.add(read.get());
            }
        }
        if (fresh.isEmpty()) {
            return;
        }
        Set<UserId> unread = new LinkedHashSet<>();
        for (PostSnapshot post : fresh) {
            post.author().filter(author -> !authors.containsKey(author)).ifPresent(unread::add);
        }
        if (!unread.isEmpty()) {
            Map<UserId, UserProfile> found = new HashMap<>();
            for (UserProfile profile : users.findAll(unread)) {
                found.put(profile.id(), profile);
            }
            for (UserId author : unread) {
                authors.put(author, Optional.ofNullable(found.get(author)));
            }
        }
        Set<String> keys = new LinkedHashSet<>();
        for (PostSnapshot post : fresh) {
            for (TaxonomyDefinition taxonomy : taxonomies.forType(post.type())) {
                if (taxonomy.publicly() || taxonomy.publiclyQueryable()) {
                    keys.add(taxonomy.key());
                }
            }
        }
        List<PostId> freshIds = fresh.stream().map(PostSnapshot::id).toList();
        for (PostSnapshot post : fresh) {
            primed.put(post.id(), post);
            terms.put(post.id(), new HashMap<>());
        }
        for (String taxonomy : keys) {
            Map<PostId, List<TermSnapshot>> found;
            try {
                found = termReads.postTerms(freshIds, taxonomy);
            } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
                // the viewer may not read this taxonomy's terms: each block reads, and is refused, as before
                continue;
            }
            found.forEach((post, list) -> {
                Map<String, List<TermSnapshot>> held = terms.get(post);
                if (held != null) {
                    held.put(taxonomy, list);
                }
            });
        }
    }

    /**
     * Marks for {@code links} what the links of a list of {@code posts} read: the posts (their categories and authors
     * under a pretty structure), their authors, and their primed terms of each taxonomy, so the link builder reads them
     * at once when a link first needs one (WordPress's caches hold them for the loop).
     */
    void primeLinks(List<PostSnapshot> posts, LinkBuilder links) {
        Objects.requireNonNull(links, "links");
        links.primePosts(posts);
        Set<UserId> users = new LinkedHashSet<>();
        Map<String, Set<TermId>> byTaxonomy = new LinkedHashMap<>();
        for (PostSnapshot post : posts) {
            post.author().ifPresent(users::add);
            Map<String, List<TermSnapshot>> held = terms.get(post.id());
            if (held != null) {
                held.forEach((taxonomy, list) -> {
                    Set<TermId> ids = byTaxonomy.computeIfAbsent(taxonomy, key -> new LinkedHashSet<>());
                    for (TermSnapshot term : list) {
                        ids.add(term.id());
                    }
                });
            }
        }
        links.primeAuthors(users);
        byTaxonomy.forEach(links::primeTerms);
    }

    /** The primed profile of {@code user}, empty inside when no user has that id; empty when not primed. */
    Optional<Optional<UserProfile>> author(UserId user) {
        return Optional.ofNullable(authors.get(Objects.requireNonNull(user, "user")));
    }

    /**
     * The primed terms of {@code post} in {@code taxonomy}, as {@link Terms#postTerms(PostId, String)} gives them to
     * the current viewer; empty when they were not primed, or not for the post cache's current read of the post for
     * this viewer.
     */
    Optional<List<TermSnapshot>> postTerms(RenderScope scope, PostId post, String taxonomy) {
        Objects.requireNonNull(taxonomy, "taxonomy");
        if (!current(scope, post)) {
            return Optional.empty();
        }
        Map<String, List<TermSnapshot>> held = terms.get(post);
        return held == null ? Optional.empty() : Optional.ofNullable(held.get(taxonomy));
    }

    /** Forgets what was primed for {@code post}. */
    void forget(PostId post) {
        primed.remove(post);
        terms.remove(post);
    }

    /** Forgets the primed profile of {@code user} (it was renamed, or made after a list found it missing). */
    void forgetAuthor(UserId user) {
        authors.remove(Objects.requireNonNull(user, "user"));
    }

    /** Forgets every post's primed terms (a term was renamed or deleted). */
    void forgetTerms() {
        primed.clear();
        terms.clear();
    }

    /** Whether {@code post} was primed and the post cache still gives the current viewer the read that was primed. */
    private boolean current(RenderScope scope, PostId post) {
        PostSnapshot held = primed.get(Objects.requireNonNull(post, "post"));
        if (held == null) {
            return false;
        }
        Optional<PostSnapshot> now = scope.post(post);
        return now.isPresent() && now.get() == held;
    }
}
