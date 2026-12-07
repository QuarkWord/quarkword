package org.quarkword.taxonomy.runtime;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.posts.runtime.Acting;
import org.quarkword.posts.runtime.PostLocks;
import org.quarkword.taxonomy.TermCounting;

/**
 * Deferred counting with a flag of the calling thread. The module's own count updates (assignments, removals, a post's
 * move into or out of a counted status, a post's delete) go through {@link #changed}, which recounts unless the flag is
 * set.
 */
@ApplicationScoped
public class DeferredTermCounting implements TermCounting {

    private static final ThreadLocal<Boolean> DEFERRED = new ThreadLocal<>();

    @Inject
    SiteContext site;

    @Inject
    Acting acting;

    @Inject
    PostLocks locks;

    @Inject
    TermCounts counts;

    @Inject
    TermAssignmentRepository assignments;

    /** How many posts one query of {@link #assigned} names. */
    static final int ASSIGNED_CHUNK = 1_000;

    @Override
    public <T> T deferred(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        acting.require(site.siteId(), "import", Optional.empty());
        if (active()) {
            return work.get();
        }
        DEFERRED.set(Boolean.TRUE);
        try {
            return work.get();
        } finally {
            DEFERRED.remove();
        }
    }

    @Override
    public boolean active() {
        return Boolean.TRUE.equals(DEFERRED.get());
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void recount(SiteId siteId, Collection<TermId> terms) {
        Objects.requireNonNull(siteId, "site");
        List<TermId> ids = List.copyOf(Objects.requireNonNull(terms, "terms"));
        SiteId current = site.siteId();
        if (!current.equals(siteId)) {
            throw new IllegalArgumentException(
                    "terms are recounted on the current site " + current.value() + ", not on " + siteId.value());
        }
        acting.require(current, "import", Optional.empty());
        if (ids.isEmpty()) {
            return;
        }
        locks.lock(current);
        counts.recount(current, ids);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public List<TermId> assigned(SiteId siteId, Collection<PostId> posts) {
        Objects.requireNonNull(siteId, "site");
        List<PostId> ids = List.copyOf(Objects.requireNonNull(posts, "posts"));
        SiteId current = site.siteId();
        if (!current.equals(siteId)) {
            throw new IllegalArgumentException(
                    "assignments are read on the current site " + current.value() + ", not on " + siteId.value());
        }
        acting.require(current, "import", Optional.empty());
        TreeSet<Long> found = new TreeSet<>();
        for (int from = 0; from < ids.size(); from += ASSIGNED_CHUNK) {
            found.addAll(assignments.termsOf(current, ids.subList(from, Math.min(ids.size(), from + ASSIGNED_CHUNK))));
        }
        return found.stream().map(TermId::of).toList();
    }

    /** Recomputes the counts of {@code terms} unless counting is deferred on this thread; the caller holds the locks. */
    public void changed(SiteId siteId, Collection<TermId> terms) {
        if (!active()) {
            counts.recount(siteId, terms);
        }
    }
}
