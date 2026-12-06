package org.quarkword.taxonomy;

import java.util.Collection;
import java.util.function.Supplier;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;

/**
 * Deferred term counting, as WordPress's {@code wp_defer_term_counting} defers it while an import runs: assignments,
 * removals, status changes and post deletes made by the deferred work leave the stored counts as they were, and the
 * caller recounts the terms it touched afterwards. Both methods need the {@code import} capability on the current
 * site (else Quarkus's {@code ForbiddenException}, or {@code UnauthorizedException} for nobody).
 */
public interface TermCounting {

    /**
     * Runs {@code work} with term counting deferred, and recounts nothing at the end. The deferral belongs to the
     * calling thread: work that another thread does (a {@code SiteScope} call that is not bound to this site, say,
     * which runs on a thread of its own) counts as usual, so set it inside the site scope, after the identity is in
     * place. It ends with the work, also when the work throws; a nested deferral keeps the outer one.
     */
    <T> T deferred(Supplier<T> work);

    /** Whether term counting is deferred on the calling thread. */
    boolean active();

    /**
     * Recounts {@code terms} now, as the counts are kept (see the module's README): terms missing from the site are
     * ignored. {@code site} must be the current site ({@link IllegalArgumentException} otherwise). Takes the site's
     * post lock, then the term rows in ascending id order.
     */
    void recount(SiteId site, Collection<TermId> terms);
}
