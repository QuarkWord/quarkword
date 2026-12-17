package org.quarkword.importwxr.runtime;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.taxonomy.TermCounting;

/**
 * The recount phase: the counts of the terms an import touched, which its batches left as they were (term counting
 * is deferred while a batch runs), are computed again, as WordPress flushes its deferred counts when an import ends.
 *
 * <p>Recounted are, each once:
 *
 * <ul>
 *   <li>every term the export's source has a map row for on the site: the terms of its definitions, created or
 *       used, and the terms created for its items;
 *   <li>every term, of any taxonomy, now assigned to a post or an attachment the job has a map row for: created or
 *       matched by it, or created by an earlier import of the export whose marks this job followed in its fix-ups
 *       (such a row becomes the job's). With the above, that is the default category a post without categories got,
 *       a taxonomy's default term, post formats, and the terms of an attachment that got its parent only now.
 * </ul>
 *
 * <p>Both sets are read from the map and the assignments as they are stored, by the job's id: a job that was resumed
 * recounts what all its runs did. The phase comes after the fix-ups, so an attachment is counted under the parent it
 * ended with. Its position is the id of the last term recounted; a recount can be made again without harm. The
 * assigned terms are gathered once per run, the job's posts read {@value #CHUNK} at a time, each read in a
 * transaction of its own; they are as many as the site has terms at most.
 *
 * <p>A job that fails or is cancelled recounts the same terms on its way out ({@link ImportAbortHook}), as the
 * system, from nothing but its map rows: what its committed batches did is counted, though the job never reached
 * this phase.
 *
 * <p>The phase ends with the site's fallback navigation menu ({@link NavigationFallbacks#ensure}), in a batch of its
 * own, as the job's user and authored by that user: the newest published menu is kept, and a site that has none, the
 * export's included, gets the published "Navigation" menu holding a page list. WordPress creates that menu the first
 * time a navigation without a menu is viewed; QuarkWord never writes during a page view, so an imported site gets it
 * here. A job whose user may not create menus leaves the site without one, as WordPress's importer creates none. A
 * failed or cancelled job creates none either.
 */
@ApplicationScoped
public class RecountStep implements ImportStep, ImportAbortHook {

    /** Counts: terms whose count was computed again. */
    static final String RECOUNTED = "terms_recounted";

    /** How many of the job's posts one read names. */
    static final int CHUNK = 5_000;

    @Inject
    ImportMap map;

    @Inject
    TermCounting counting;

    @Inject
    ImportConfig config;

    @Inject
    NavigationFallbacks fallbacks;

    /** Runs a read in a transaction of its own. */
    @FunctionalInterface
    private interface Reads {
        Page read(ImportContext.Work<Page> work);
    }

    /** What one read of the job's posts gave: the last row read, or -1 after the last, and the terms of the posts. */
    private record Page(long last, List<TermId> terms) {}

    @Override
    public ImportPhase phase() {
        return ImportPhase.RECOUNT;
    }

    @Override
    public void run(ImportContext context) {
        int size = Math.max(1, context.config().batchSize());
        List<String> sources = List.of(ImportMap.hash(context.source()));
        TreeSet<Long> assigned =
                assigned(context.site(), context.id(), work -> context.batch(context.position(), work));
        while (true) {
            long after = context.position();
            List<TermId> terms = context.batch(after, () -> next(context.site(), assigned, sources, after, size));
            if (terms.isEmpty()) {
                fallbackMenu(context);
                return;
            }
            context.batch(terms.get(terms.size() - 1).value(), () -> {
                counting.recount(context.site(), terms);
                context.counts().add(RECOUNTED, terms.size());
                return null;
            });
        }
    }

    /** The site's fallback navigation menu, found or created as the job's user (see the class). */
    private void fallbackMenu(ImportContext context) {
        context.batch(context.position(), () -> {
            try {
                fallbacks.ensure(Optional.of(context.user()));
            } catch (ForbiddenException | UnauthorizedException refused) {
                // refused before any write: the site stays without a menu, as after WordPress's importer
            }
            return null;
        });
    }

    @Override
    public void aborted(AbortContext context) {
        List<String> sources = context.asSystem(() -> map.sourceHashes(context.site(), context.id()));
        if (sources.isEmpty()) {
            // no row: the job changed nothing
            return;
        }
        TreeSet<Long> assigned = assigned(context.site(), context.id(), context::asSystem);
        int size = Math.max(1, config.batchSize());
        long after = 0;
        while (true) {
            long from = after;
            long last = context.asSystem(() -> {
                List<TermId> terms = next(context.site(), assigned, sources, from, size);
                if (terms.isEmpty()) {
                    return -1L;
                }
                counting.recount(context.site(), terms);
                return terms.get(terms.size() - 1).value();
            });
            if (last < 0) {
                return;
            }
            after = last;
        }
    }

    /** The ids of the terms, of any taxonomy, now assigned to the posts the job has rows for. */
    private TreeSet<Long> assigned(SiteId site, ImportId job, Reads reads) {
        TreeSet<Long> terms = new TreeSet<>();
        long after = 0;
        while (after >= 0) {
            long from = after;
            Page page = reads.read(() -> {
                List<long[]> rows = map.posts(site, job, from, CHUNK);
                if (rows.isEmpty()) {
                    return new Page(-1, List.of());
                }
                List<PostId> posts = rows.stream().map(row -> PostId.of(row[1])).toList();
                return new Page(rows.get(rows.size() - 1)[0], counting.assigned(site, posts));
            });
            page.terms().forEach(term -> terms.add(term.value()));
            after = page.last();
        }
        return terms;
    }

    /**
     * The next terms to recount, by ascending id above {@code after}, at most {@code limit}: those the sources have
     * rows for, and those of {@code assigned}.
     */
    private List<TermId> next(SiteId site, TreeSet<Long> assigned, List<String> sources, long after, int limit) {
        TreeSet<Long> ids = new TreeSet<>();
        for (Long id : assigned.tailSet(after, false)) {
            if (ids.size() == limit) {
                break;
            }
            ids.add(id);
        }
        for (String source : sources) {
            ids.addAll(map.mappedTerms(site, source, after, limit));
        }
        List<TermId> terms = new ArrayList<>(Math.min(limit, ids.size()));
        for (Long id : ids) {
            if (terms.size() == limit) {
                break;
            }
            terms.add(TermId.of(id));
        }
        return terms;
    }
}
