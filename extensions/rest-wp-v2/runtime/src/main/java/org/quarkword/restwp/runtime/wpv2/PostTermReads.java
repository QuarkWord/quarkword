package org.quarkword.restwp.runtime.wpv2;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.MembershipChanged;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SuperAdminChanged;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.TermCreated;
import org.quarkword.taxonomy.TermDeleted;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.TermsAssigned;

/**
 * The terms and formats a collection's items read, read once per taxonomy for the whole page, as WordPress's
 * {@code WP_Query} primes the term cache of the posts it lists: a collection marks its posts ({@link #prime}), and the
 * first item that needs its terms of a taxonomy (its term ids, its class list, its format) reads that taxonomy's terms
 * of every marked post at once. A taxonomy no item needs is never read. Each answer is what {@link
 * Terms#postTerms(PostId, String)} and {@link PostFormats#of} give for the post; the terms are kept per site and
 * viewer (the read checks the viewer's capabilities) and forgotten when a post's terms change, a term is created,
 * updated or deleted, or a user's roles or super-admin grant change. A read the viewer may not make in one batch is
 * left to each item, which makes it and is refused as before.
 */
@RequestScoped
class PostTermReads {

    /** At most this many posts go into one read. */
    private static final int CHUNK = 1000;

    private static final String FORMAT_TAXONOMY = "post_format";

    @Inject
    Terms terms;

    @Inject
    PostFormats formats;

    @Inject
    SiteContext site;

    @Inject
    Instance<CurrentIdentityAssociation> identities;

    /** The posts marked for a batch read, not read yet per taxonomy. */
    private final Set<PostId> marked = new LinkedHashSet<>();

    /** The taxonomies already read for the marked posts, by site and viewer. */
    private final Set<Batch> batches = new java.util.HashSet<>();

    private final Map<Key, List<TermSnapshot>> held = new HashMap<>();

    /** A post's terms of a taxonomy read for a viewer. */
    private record Key(long site, String viewer, String taxonomy, long post) {}

    /** A taxonomy read for the marked posts for a viewer. */
    private record Batch(long site, String viewer, String taxonomy) {}

    /** Marks {@code posts}, a page a collection lists, so the terms its items read are read for all of them at once. */
    void prime(Collection<PostSnapshot> posts) {
        for (PostSnapshot post : posts) {
            marked.add(post.id());
        }
        batches.clear();
    }

    /** {@code post}'s terms of {@code taxonomy}, as {@link Terms#postTerms(PostId, String)} gives them. */
    List<TermSnapshot> postTerms(PostId post, String taxonomy) {
        long siteId = site.siteId().value();
        String who = viewer();
        Key key = new Key(siteId, who, taxonomy, post.value());
        List<TermSnapshot> found = held.get(key);
        if (found == null && marked.contains(post) && batches.add(new Batch(siteId, who, taxonomy))) {
            read(siteId, who, taxonomy);
            found = held.get(key);
        }
        if (found == null) {
            found = terms.postTerms(post, taxonomy);
            held.put(key, found);
        }
        return found;
    }

    /**
     * {@code post}'s format, as {@link PostFormats#of} gives it: {@link PostFormats#fromSlugs} of its {@code
     * post_format} terms in ascending id. A post not marked,
     * or whose terms the viewer may not read in a batch, is asked of the formats module.
     */
    String format(PostId post) {
        if (!marked.contains(post)) {
            return formats.of(post);
        }
        List<TermSnapshot> list;
        try {
            list = postTerms(post, FORMAT_TAXONOMY);
        } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
            return formats.of(post);
        }
        return PostFormats.fromSlugs(list.stream()
                .sorted(Comparator.comparingLong(term -> term.id().value()))
                .map(TermSnapshot::slug)
                .toList());
    }

    private void read(long siteId, String who, String taxonomy) {
        List<PostId> unread = new ArrayList<>();
        for (PostId post : marked) {
            if (!held.containsKey(new Key(siteId, who, taxonomy, post.value()))) {
                unread.add(post);
            }
        }
        for (int from = 0; from < unread.size(); from += CHUNK) {
            List<PostId> chunk = unread.subList(from, Math.min(unread.size(), from + CHUNK));
            Map<PostId, List<TermSnapshot>> found;
            try {
                found = terms.postTerms(chunk, taxonomy);
            } catch (UnauthorizedException | ForbiddenException | PostException | TermException refused) {
                // each item reads, and is refused, as before
                return;
            }
            for (PostId post : chunk) {
                held.put(new Key(siteId, who, taxonomy, post.value()), found.getOrDefault(post, List.of()));
            }
        }
    }

    void termsAssigned(@Observes(notifyObserver = Reception.IF_EXISTS) TermsAssigned event) {
        forget();
    }

    void termCreated(@Observes(notifyObserver = Reception.IF_EXISTS) TermCreated event) {
        forget();
    }

    void termUpdated(@Observes(notifyObserver = Reception.IF_EXISTS) TermUpdated event) {
        forget();
    }

    void termDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) TermDeleted event) {
        forget();
    }

    void membershipChanged(@Observes(notifyObserver = Reception.IF_EXISTS) MembershipChanged event) {
        forget();
    }

    void superAdminChanged(@Observes(notifyObserver = Reception.IF_EXISTS) SuperAdminChanged event) {
        forget();
    }

    private void forget() {
        held.clear();
        batches.clear();
    }

    /** The key of the current identity: the system, a QuarkWord user, another principal, or nobody. */
    private String viewer() {
        if (!identities.isResolvable()) {
            return "anonymous";
        }
        SecurityIdentity identity = identities.get().getIdentity();
        if (identity == null || identity.isAnonymous()) {
            return "anonymous";
        }
        if (SystemIdentity.isSystem(identity)) {
            return "system";
        }
        return QuarkWordPrincipal.of(identity)
                .map(principal -> "user:" + principal.user().value())
                .orElseGet(() -> "principal:" + identity.getPrincipal().getName());
    }
}
