package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jboss.logging.Logger;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.runtime.TermEntries.Entry;
import org.quarkword.importwxr.runtime.TermEntries.Group;
import org.quarkword.lib.wxr.WxrBytes;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.runtime.TermSlugs;

/**
 * The terms phase: the term definitions of the export, every category, then every tag, then every other term, each
 * group in file order, as WordPress's importer goes through them.
 *
 * <p>Per entry: a term an earlier import of the export mapped, and that still exists, is left alone. Otherwise the
 * entry's slug is looked up as WordPress's {@code term_exists} looks up text, as a slug and then as a name; a term
 * found is used as it is, and nothing of it changes. Otherwise the term is created with the entry's name, slug and
 * description, and gets the entry's meta, every key. Its parent is looked up the same way, at that moment, by the
 * text the export gives (a slug, or a name in old exports); a parent that is not there yet leaves the term at the
 * top level, with a mark in its map row ({@code pending.termParent}, the text) for the fix-ups to follow. A parent
 * text that the slug rule reduces to nothing ({@code !!!}) and that no term has as its name can name no term: it is
 * reported and not marked. Tags have no parent, and a term of a flat taxonomy gets none. Every term used or created
 * gets a map row.
 *
 * <p>A {@code nav_menu} term is left out and counted. A term of a taxonomy the site does not have, and a term that
 * cannot be created (no name, a name or slug the columns cannot hold, a name a sibling has when the entry gives no
 * slug, a taxonomy whose terms the importing user may not create), is reported with the line WordPress's importer
 * prints and counted. When a batch fails for another reason, its entries are done again one by one, and an entry
 * that fails on its own, twice, is reported the same way and left out, so one term never stops the import; when
 * entry after entry fails that way, the import stops.
 *
 * <p>The phase's position is the number of entries handled.
 */
@ApplicationScoped
public class TermStep implements ImportStep {

    private static final Logger LOG = Logger.getLogger(TermStep.class);

    /** The problem of a term that was not imported. */
    static final String FAILED = "term_failed";

    /** The problem of a parent text that names no term and never will. */
    static final String PARENT_FAILED = "term_parent_failed";

    /** The problem of a meta row a term did not get. */
    static final String META_FAILED = "term_meta_failed";

    /** Counts: terms created, existing terms used, terms an earlier import settled, terms that were not imported. */
    static final String CREATED = "terms_created";

    static final String REUSED = "terms_reused";

    static final String MAPPED = "terms_mapped";

    static final String FAILED_COUNT = "terms_failed";

    /** The taxonomy of classic menus, and the skipped kind its terms are counted under. */
    static final String NAV_MENU = "nav_menu";

    /** The skipped kind of a term of a taxonomy the site does not have, before the taxonomy's name. */
    static final String UNKNOWN_TAXONOMY = "unknown_taxonomy:";

    /** How many taxonomies get a skipped kind of their own; terms of any further one are counted together. */
    static final int MAX_UNKNOWN_KINDS = 50;

    /** What the taxonomies beyond {@link #MAX_UNKNOWN_KINDS} are counted under. */
    static final String OTHER_TAXONOMIES = UNKNOWN_TAXONOMY + "(others)";

    /** How many entries in a row may fail on their own before the import stops instead of leaving out more. */
    static final int MAX_FAILED_IN_A_ROW = 5;

    /** The field of a row's pending fix-ups that holds the parent a term is still to get, as the export names it. */
    static final String PENDING_PARENT = "termParent";

    /** A parent text longer than this names no term: it is looked up, but never marked for the fix-ups. */
    static final int MAX_PARENT = 1_000;

    @Inject
    ImportMap map;

    @Inject
    Terms terms;

    @Inject
    TermImports termImports;

    @Inject
    Taxonomies taxonomies;

    @Inject
    TermSlugs slugs;

    @Override
    public ImportPhase phase() {
        return ImportPhase.TERMS;
    }

    @Override
    public void run(ImportContext context) {
        List<Entry> entries = TermEntries.of(context.firstPass());
        int size = Math.max(1, context.config().batchSize());
        int failedInARow = 0;
        while (context.position() < entries.size()) {
            int from = (int) context.position();
            int to = Math.min(entries.size(), from + size);
            try {
                context.batch(to, () -> {
                    for (Entry entry : entries.subList(from, to)) {
                        handle(context, entry);
                    }
                    return null;
                });
                failedInARow = 0;
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException failure) {
                LOG.debugf(failure, "import %d: a batch of terms failed and is done again entry by entry", (Object)
                        context.id().value());
                failedInARow = oneByOne(context, entries.subList(from, to), failedInARow);
            }
        }
    }

    /**
     * Does the entries of a batch that failed, each in a batch of its own. An entry that fails alone is tried once
     * more, so that a failure that was not the entry's (a lock that timed out) does not cost the term; one that fails
     * again is reported and left out. When {@value #MAX_FAILED_IN_A_ROW} entries in a row fail that way, the failure
     * is not theirs but the server's, and it is thrown: the import stops rather than leave out term after term.
     *
     * @param failedInARow how many entries right before these failed that way
     * @return how many entries at the end of these failed that way, counting on from {@code failedInARow}
     */
    private int oneByOne(ImportContext context, List<Entry> entries, int failedInARow) {
        int inARow = failedInARow;
        for (Entry entry : entries) {
            long next = context.position() + 1;
            try {
                alone(context, next, entry);
                inARow = 0;
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException first) {
                try {
                    alone(context, next, entry);
                    inARow = 0;
                } catch (ImportStopped stopped) {
                    throw stopped;
                } catch (RuntimeException second) {
                    if (++inARow >= MAX_FAILED_IN_A_ROW) {
                        throw second;
                    }
                    LOG.warnf(
                            "import %d: term definition %d could not be stored (%s) and is left out",
                            context.id().value(), next, second.getClass().getName());
                    LOG.debugf(
                            second,
                            "import %d: the failure of term definition %d",
                            context.id().value(),
                            next);
                    context.batch(next, () -> {
                        failed(context, entry);
                        return null;
                    });
                }
            }
        }
        return inARow;
    }

    private void alone(ImportContext context, long next, Entry entry) {
        context.batch(next, () -> {
            handle(context, entry);
            return null;
        });
    }

    /** Handles one entry inside a batch. */
    private void handle(ImportContext context, Entry entry) {
        if (entry.group() == Group.TERM && NAV_MENU.equals(entry.taxonomy())) {
            context.counts().skip(NAV_MENU);
            return;
        }
        Optional<TaxonomyDefinition> taxonomy = taxonomies.find(entry.taxonomy());
        if (taxonomy.isEmpty()) {
            context.problems().add(problem(entry));
            skipUnknownTaxonomy(context.counts(), entry.taxonomy());
            return;
        }
        Optional<ImportMapEntity> row = map.find(context.site(), context.source(), ImportMap.Kind.TERM, entry.key());
        Settled settled;
        try {
            settled = settle(context.site(), entry, taxonomy.get(), row);
        } catch (TermException | ForbiddenException | InvalidBytesRefused refused) {
            // refused before anything was written: the batch goes on
            failed(context, entry);
            return;
        }
        if (settled == null) {
            context.counts().add(MAPPED);
            return;
        }
        if (settled.created()) {
            addMeta(context, entry, settled.term());
        }
        if (settled.parentNamesNothing()) {
            context.problems().add(parentProblem(entry));
        }
        JsonNode pending = settled.pendingParent() == null
                ? null
                : JsonNodeFactory.instance.objectNode().put(PENDING_PARENT, settled.pendingParent());
        record(context, entry, row, settled.term(), settled.created(), pending);
        context.counts().add(settled.created() ? CREATED : REUSED);
    }

    /** The refusal of an entry WordPress cannot create, for its bytes that are not UTF-8. */
    private static final class InvalidBytesRefused extends RuntimeException {

        InvalidBytesRefused() {
            super(null, null, false, false);
        }
    }

    /**
     * The term of an entry, found or created, the parent it is still to get, if any, and whether its parent text
     * could never name a term.
     */
    private record Settled(TermId term, boolean created, String pendingParent, boolean parentNamesNothing) {}

    /**
     * Finds or creates the entry's term; null when the term its row names is still there. Every refusal comes before
     * anything is written.
     *
     * @throws TermException when the term cannot be created
     * @throws ForbiddenException when the importing user may not read or create terms of the taxonomy
     */
    private Settled settle(SiteId site, Entry entry, TaxonomyDefinition taxonomy, Optional<ImportMapEntity> row) {
        if (row.isPresent()
                && terms.find(TermId.of(row.get().newId), taxonomy.key()).isPresent()) {
            return null;
        }
        Optional<TermSnapshot> existing = terms.exists(taxonomy.key(), entry.slug(), OptionalLong.empty());
        if (existing.isPresent()) {
            return new Settled(existing.get().id(), false, null, false);
        }
        if (entry.invalidBytes()) {
            // a name or description with bytes that are not UTF-8: WordPress cannot create the term
            throw new InvalidBytesRefused();
        }
        TermChanges.Builder changes =
                TermChanges.builder().name(entry.name()).slug(entry.slug()).description(entry.description());
        String pendingParent = null;
        boolean namesNothing = false;
        if (taxonomy.hierarchical() && entry.group() != Group.TAG && !phpEmpty(entry.parent())) {
            Optional<TermSnapshot> parent = terms.exists(taxonomy.key(), entry.parent(), OptionalLong.empty());
            String wanted = phpTrim(entry.parent());
            if (parent.isPresent()) {
                changes.parent(parent.get().id().value());
            } else if (wanted.isEmpty()) {
                // nothing but blanks: no parent, in WordPress neither
                pendingParent = null;
            } else if (wanted.length() <= MAX_PARENT
                    && slugs.generate(site, taxonomy.key(), wanted).isEmpty()) {
                // no term has such a slug, and none has it as its name: there is nothing to wait for
                namesNothing = true;
            } else if (markable(entry)) {
                pendingParent = entry.parent();
            }
        }
        return new Settled(terms.create(taxonomy.key(), changes.build()).id(), true, pendingParent, namesNothing);
    }

    /**
     * Gives a new term the entry's meta, in one write. A value that cannot be stored, or that its registered key's
     * sanitizer refuses, is left out and reported.
     */
    private void addMeta(ImportContext context, Entry entry, TermId term) {
        List<TermImports.MetaEntry> rows = new ArrayList<>(entry.meta().size());
        for (WxrMeta meta : entry.meta()) {
            if (WxrBytes.invalid(meta.key()) || WxrBytes.invalid(meta.value())) {
                // a row with bytes that are not UTF-8 is left out: WordPress cannot store it
                context.problems().add(metaProblem(entry, WxrBytes.replaced(meta.key() == null ? "" : meta.key())));
                continue;
            }
            String key = meta.key();
            if (!MetaRules.key(key)) {
                // WordPress adds no row for such a key, and says nothing
                continue;
            }
            Optional<JsonNode> value = MetaRules.value(meta);
            if (value.isPresent()) {
                rows.add(new TermImports.MetaEntry(key, value.get()));
            } else {
                context.problems().add(metaProblem(entry, key));
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        for (TermImports.MetaEntry refused : termImports.addAcceptedMeta(term, rows)) {
            context.problems().add(metaProblem(entry, refused.key()));
        }
    }

    private static ImportProblem parentProblem(Entry entry) {
        String name = AuthorNames.shortened(entry.name());
        return ImportProblem.about(
                PARENT_FAILED,
                name,
                "The parent " + AuthorNames.shortened(entry.parent()) + " of the "
                        + AuthorNames.shortened(entry.taxonomy()) + " term " + name
                        + " names no term: the term has no parent.");
    }

    private static ImportProblem metaProblem(Entry entry, String key) {
        return ImportProblem.about(
                META_FAILED,
                AuthorNames.shortened(key),
                "The meta value " + AuthorNames.shortened(key) + " of the " + AuthorNames.shortened(entry.taxonomy())
                        + " term " + AuthorNames.shortened(entry.name()) + " could not be stored and was left out.");
    }

    /** Writes the entry's row; a row whose term is gone is pointed at the new one. */
    private void record(
            ImportContext context,
            Entry entry,
            Optional<ImportMapEntity> row,
            TermId term,
            boolean created,
            JsonNode pending) {
        if (row.isPresent()) {
            row.get().pending = pending;
            map.repoint(row.get(), term.value(), context.id(), created, null);
        } else {
            map.record(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.TERM,
                    entry.key(),
                    term.value(),
                    context.id(),
                    created,
                    null,
                    pending);
        }
    }

    /**
     * Whether a parent that was not found is worth a mark: not a text too long to name a term, and not the entry's
     * own slug, which the fix-ups would only find as the term itself.
     */
    private static boolean markable(Entry entry) {
        return entry.parent().length() <= MAX_PARENT && !phpTrim(entry.parent()).equals(phpTrim(entry.slug()));
    }

    private static void failed(ImportContext context, Entry entry) {
        context.problems().add(problem(entry));
        context.counts().add(FAILED_COUNT);
    }

    /** The line WordPress's importer prints for a term of the entry's group that it could not import. */
    static ImportProblem problem(Entry entry) {
        return switch (entry.group()) {
            case CATEGORY -> {
                String slug = AuthorNames.shortened(entry.slug());
                yield ImportProblem.about(FAILED, slug, "Failed to import category " + slug);
            }
            case TAG -> {
                String name = AuthorNames.shortened(entry.name());
                yield ImportProblem.about(FAILED, name, "Failed to import post tag " + name);
            }
            case TERM -> {
                String name = AuthorNames.shortened(entry.name());
                yield ImportProblem.about(
                        FAILED, name, "Failed to import " + AuthorNames.shortened(entry.taxonomy()) + " " + name);
            }
        };
    }

    /**
     * Counts one skipped term of a taxonomy the site does not have, under the taxonomy's name; once
     * {@value #MAX_UNKNOWN_KINDS} taxonomies have a kind of their own, any further one is counted with the others.
     */
    static void skipUnknownTaxonomy(Counts counts, String taxonomy) {
        skipKind(counts, UNKNOWN_TAXONOMY, OTHER_TAXONOMIES, taxonomy);
    }

    /**
     * Counts one skipped thing under {@code prefix} and its {@code name}; once {@value #MAX_UNKNOWN_KINDS} names have
     * a kind of their own under the prefix, any further one is counted under {@code others}, so an export cannot grow
     * the job's row name by name.
     */
    static void skipKind(Counts counts, String prefix, String others, String name) {
        String kind = prefix + AuthorNames.shortened(name);
        if (counts.skipped(kind) == 0) {
            long kinds = counts.skipped().keySet().stream()
                    .filter(known -> known.startsWith(prefix) && !known.equals(others))
                    .count();
            if (kinds >= MAX_UNKNOWN_KINDS) {
                kind = others;
            }
        }
        counts.skip(kind);
    }

    /** PHP's {@code empty()} for text: "" and "0". */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }

    /** PHP's {@code trim}: spaces, tabs, line breaks, vertical tabs and NUL. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && phpSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && phpSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean phpSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == 0;
    }
}
