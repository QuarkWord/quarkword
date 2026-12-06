package org.quarkword.taxonomy.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.posts.runtime.Acting;
import org.quarkword.posts.runtime.MetaRows;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The importer's term writes. Each checks the {@code import} capability and the term first, then takes the site's post
 * lock and the term's row lock and reads the row again under it. Meta and parent are written on the managed row, so
 * they move the term's version.
 */
@ApplicationScoped
public class JpaTermImports implements TermImports {

    @Inject
    SiteContext site;

    @Inject
    Acting acting;

    @Inject
    Taxonomies taxonomies;

    @Inject
    TermRepository terms;

    @Inject
    TermLookups lookups;

    @Inject
    TermWrites writes;

    @Inject
    TermEvents events;

    @Inject
    QuarkWordClock clock;

    @Inject
    JpaTermMeta meta;

    @Inject
    RegisteredTermMeta registered;

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public int addMeta(TermId term, List<MetaEntry> entries) {
        return add(term, entries, null);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public List<MetaEntry> addAcceptedMeta(TermId term, List<MetaEntry> entries) {
        List<MetaEntry> refused = new ArrayList<>();
        add(term, entries, refused);
        return List.copyOf(refused);
    }

    /**
     * Adds the entries in one write and answers how many. Without {@code refused}, a refused value fails the call
     * before anything is written; with it, the entry is collected there and the others are added.
     */
    private int add(TermId term, List<MetaEntry> entries, List<MetaEntry> refused) {
        Objects.requireNonNull(term, "term");
        List<MetaEntry> given = new ArrayList<>(Objects.requireNonNull(entries, "entries"));
        given.forEach(entry -> Objects.requireNonNull(entry, "entry"));
        SiteId siteId = allowed();
        TermEntity unlocked = meta.stored(siteId, term);
        TermSnapshot snapshot = unlocked.toSnapshot();
        List<MetaEntry> sanitized = new ArrayList<>(given.size());
        for (MetaEntry entry : given) {
            if (!MetaRows.validKey(entry.key())) {
                continue;
            }
            if (refused == null) {
                sanitized.add(new MetaEntry(entry.key(), registered.sanitize(snapshot, entry.key(), entry.value())));
                continue;
            }
            try {
                sanitized.add(new MetaEntry(entry.key(), registered.sanitize(snapshot, entry.key(), entry.value())));
            } catch (IllegalArgumentException refusal) {
                refused.add(entry);
            }
        }
        if (sanitized.isEmpty()) {
            return 0;
        }
        TermEntity row = meta.locked(siteId, term, unlocked.taxonomy);
        ObjectNode stored = MetaRows.copy(row.meta);
        sanitized.forEach(entry -> MetaRows.add(stored, entry.key(), entry.value(), false));
        return writes.written(() -> {
            row.meta = stored;
            terms.flush();
            return sanitized.size();
        });
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void setParent(TermId term, TermId parent) {
        Objects.requireNonNull(term, "term");
        Objects.requireNonNull(parent, "parent");
        SiteId siteId = allowed();
        TermEntity unlocked = meta.stored(siteId, term);
        TaxonomyDefinition taxonomy = taxonomies.require(unlocked.taxonomy);
        if (writes.requireParent(siteId, taxonomy, OptionalLong.of(parent.value()))
                .isEmpty()) {
            throw TermException.missingParent();
        }
        requireNoLoop(siteId, taxonomy, term, parent);
        TermEntity row = meta.locked(siteId, term, taxonomy.key());
        // checked again under the site's post lock, which every term write of the site holds
        writes.requireParent(siteId, taxonomy, OptionalLong.of(parent.value()));
        requireNoLoop(siteId, taxonomy, term, parent);
        if (Long.valueOf(parent.value()).equals(row.parentId)) {
            return;
        }
        Instant now = clock.now().truncatedTo(ChronoUnit.MICROS);
        TermSnapshot before = row.toSnapshot();
        writes.written(() -> {
            row.parentId = parent.value();
            terms.flush();
            events.updated(siteId, now, before, row.toSnapshot());
            return null;
        });
    }

    /** Refuses a parent that is the term itself or one of its descendants: the term would be its own ancestor. */
    private void requireNoLoop(SiteId siteId, TaxonomyDefinition taxonomy, TermId term, TermId parent) {
        if (parent.equals(term)
                || TermHierarchy.ancestors(parent, id -> lookups.storedParent(siteId, taxonomy.key(), id))
                        .contains(term)) {
            throw TermException.parentLoop();
        }
    }

    /** The current site, once the caller may import there. */
    private SiteId allowed() {
        SiteId siteId = site.siteId();
        acting.require(siteId, "import", Optional.empty());
        return siteId;
    }
}
