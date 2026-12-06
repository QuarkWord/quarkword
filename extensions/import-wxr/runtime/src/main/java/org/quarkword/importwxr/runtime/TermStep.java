package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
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
import org.quarkword.lib.phpserialize.MaybeUnserializeResult;
import org.quarkword.lib.phpserialize.ParseOptions;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpCustomObject;
import org.quarkword.lib.phpserialize.PhpEnum;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.phpserialize.PhpObject;
import org.quarkword.lib.phpserialize.PhpSerializeException;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.persistence.runtime.JsonValues;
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

    /** The longest meta key WordPress's column holds; a longer key is left out, as WordPress leaves it out. */
    static final int MAX_META_KEY = 255;

    /**
     * The most characters a stored meta value holds, texts and names together, and the longest name of a field in
     * it: the JSON reader the rows of the database go through reads no text beyond 20,000,000 characters and no name
     * beyond 50,000, so more could be written but never read again.
     */
    static final int MAX_META_TEXT = 16 * 1024 * 1024;

    static final int MAX_META_NAME = 32 * 1024;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** How serialized meta is written out: the copies made for back-references hold no more than a value may. */
    private static final ParseOptions EXPANSION = ParseOptions.PHP_COMPATIBLE.withMaxExpandedBytes(MAX_META_TEXT);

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
        } catch (TermException | ForbiddenException refused) {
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
            String key = meta.key();
            if (key == null || phpEmpty(key) || key.codePointCount(0, key.length()) > MAX_META_KEY) {
                // WordPress adds no row for such a key, and says nothing
                continue;
            }
            Optional<JsonNode> value = metaValue(meta);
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
        String kind = UNKNOWN_TAXONOMY + AuthorNames.shortened(taxonomy);
        if (counts.skipped(kind) == 0) {
            long kinds = counts.skipped().keySet().stream()
                    .filter(known -> known.startsWith(UNKNOWN_TAXONOMY) && !known.equals(OTHER_TAXONOMIES))
                    .count();
            if (kinds >= MAX_UNKNOWN_KINDS) {
                kind = OTHER_TAXONOMIES;
            }
        }
        counts.skip(kind);
    }

    /**
     * A meta value as stored: plain text as it is; serialized PHP as the JSON of what it holds, an object as a JSON
     * object whatever its class, a back-reference as a copy of what it points at. The text stays as it is when it
     * looks serialized but cannot be read, and when it holds what JSON or a stored value cannot keep: PHP's null as
     * the whole value, an enum or a custom-serialized object (whose class no site here has), a number that is not
     * finite or beyond a double, more than {@value JsonValues#MAX_DEPTH} levels, a name longer than
     * {@value #MAX_META_NAME} characters, more than {@value #MAX_META_TEXT} characters in all, or back-references
     * whose copies would hold more than that many bytes. Empty when not even the text can be stored: it is longer
     * than that.
     */
    static Optional<JsonNode> metaValue(WxrMeta meta) {
        if (meta.unserialized() instanceof MaybeUnserializeResult.Parsed parsed && plainData(parsed.value())) {
            try {
                Object plain = parsed.value().toJavaObject(EXPANSION);
                if (fits(plain, 0, new long[] {MAX_META_TEXT})) {
                    return Optional.of(JsonValues.requireStorable(JSON.valueToTree(plain)));
                }
            } catch (PhpSerializeException | IllegalArgumentException unstorable) {
                // a reference that loops or multiplies, or more than a stored value takes: the text stays what it is
            }
        }
        String text = meta.value() == null ? "" : meta.value();
        if (text.length() > MAX_META_TEXT) {
            return Optional.empty();
        }
        try {
            return Optional.of(JsonValues.requireStorable(TextNode.valueOf(text)));
        } catch (IllegalArgumentException unstorable) {
            return Optional.empty();
        }
    }

    /** Whether JSON keeps everything the value holds: no enum, no custom-serialized object, no number but finite ones. */
    private static boolean plainData(PhpValue root) {
        Deque<PhpValue> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            switch (pending.pop()) {
                case PhpEnum named -> {
                    return false;
                }
                case PhpCustomObject custom -> {
                    return false;
                }
                case PhpFloat number -> {
                    if (!Double.isFinite(number.value())) {
                        return false;
                    }
                }
                case PhpArray array -> array.entries().values().forEach(pending::push);
                case PhpObject object -> pending.push(object.properties());
                default -> {}
            }
        }
        return true;
    }

    /**
     * Whether a value read from serialized PHP, as plain lists, maps and scalars, nests no deeper than a stored value
     * may and holds no more characters than {@code budget[0]}, which it counts down; a text a back-reference repeats
     * counts every time.
     */
    private static boolean fits(Object value, int depth, long[] budget) {
        budget[0]--;
        if (value instanceof String text) {
            budget[0] -= text.length();
        } else if (value instanceof List<?> list) {
            if (depth >= JsonValues.MAX_DEPTH) {
                return false;
            }
            for (Object element : list) {
                if (!fits(element, depth + 1, budget)) {
                    return false;
                }
            }
        } else if (value instanceof Map<?, ?> map) {
            if (depth >= JsonValues.MAX_DEPTH) {
                return false;
            }
            for (Map.Entry<?, ?> field : map.entrySet()) {
                String name = (String) field.getKey();
                budget[0] -= name.length();
                if (name.length() > MAX_META_NAME || !fits(field.getValue(), depth + 1, budget)) {
                    return false;
                }
            }
        }
        return budget[0] >= 0;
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
