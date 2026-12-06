package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TermId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrComment;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrItemTerm;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.lib.wxr.WxrReader;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.posts.RegisteredMeta;
import org.quarkword.posts.SaveFilters;
import org.quarkword.security.UserProfiles;
import org.quarkword.security.runtime.InstallMode;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The items phase: the posts of the export, of every type the site has, in file order, as WordPress's importer goes
 * through them.
 *
 * <p>Per item:
 *
 * <ol>
 *   <li>A menu item ({@code nav_menu_item}) and a revision are left out and counted. An item of a type the site does
 *       not have is reported with the line WordPress's importer prints and counted. Global styles
 *       ({@code wp_global_styles}) are left out, reported and counted while the import's saves are filtered.
 *   <li>An item this import already handled under the same id is left out and counted ({@code duplicate_id}); one an
 *       earlier import of the export mapped, whose post still exists, is left alone ({@code posts_mapped}). An
 *       auto-draft is left out and counted. An attachment is left out and counted.
 *   <li>An item whose date is no date is reported and left out.
 *   <li>A post the site already has with the item's title, date and type (WordPress's {@code post_exists}) is used:
 *       it gets the item's terms and those of its meta rows it does not hold yet, and the line WordPress prints for
 *       it is recorded.
 *   <li>Otherwise the post is created as the importing user would save it: with the item's id when ids are kept and
 *       no post of the network has it, its status, dates, slug, password, comment and ping status, menu order and
 *       guid, the user its author was mapped to, its parent when the import already has it, and its content and
 *       excerpt after the base URL rewrite. Then it gets its terms and its meta, and is made sticky when the item is.
 * </ol>
 *
 * <p>On a single site the save filters are the importing user's: kses applies as it applies to that user. In a
 * network every save of the import is filtered, whatever the user may save unfiltered, as WordPress filters every
 * import there: title, content and excerpt through kses, custom CSS stripped from blocks, the footnotes sanitized,
 * and the duplicate check compares the title filtered the same way.
 *
 * <p>A parent the import does not have yet, and a featured image it does not have yet, are noted in the post's map
 * row ({@code pending.parent}, {@code pending.thumbnail}: the export's ids) for the fix-ups. Every post created or
 * used gets a map row under the item's id; an item without a positive id gets one under a key made of its type,
 * title, date, slug, guid, content and excerpt.
 *
 * <p>The terms of an item are looked up by slug as WordPress looks them up, and created from name and slug when
 * missing; a created term gets a map row. Per taxonomy the item's terms replace the post's. A {@code nav_menu} term
 * is left out and counted, and a term of a taxonomy the site does not have is reported and counted. Only the first
 * terms of an item are read, as many as the configuration allows; the others are left out and reported.
 *
 * <p>A batch holds up to the configured number of items, fewer when they are large or name many terms, so that a
 * batch stays well inside the time a transaction may take. An item the posts or taxonomy module refuses before
 * writing anything is reported and the batch goes on. When a batch fails for another reason, its items are done
 * again one by one, and an item that fails on its own, twice, is reported and left out whole; when item after item
 * fails that way, the import stops.
 *
 * <p>The phase's position is the number of items done, in file order.
 */
@ApplicationScoped
public class ItemStep implements ImportStep {

    private static final Logger LOG = Logger.getLogger(ItemStep.class);

    /** Counts: posts created, existing posts used, items an earlier import settled, items that were not imported. */
    static final String CREATED = "posts_created";

    static final String EXISTING = "posts_existing";

    static final String MAPPED = "posts_mapped";

    static final String FAILED_COUNT = "posts_failed";

    /** The skipped kinds. */
    static final String NAV_MENU_ITEM = "nav_menu_item";

    static final String REVISION = "revision";

    static final String AUTO_DRAFT = "auto_draft";

    static final String DUPLICATE_ID = "duplicate_id";

    static final String COMMENTS = "comments";

    static final String ATTACHMENTS = "attachments";

    /** The type of global styles, and the skipped kind its items are counted under while saves are filtered. */
    static final String GLOBAL_STYLES = "wp_global_styles";

    /** The skipped kind of an item of a type the site does not have, before the type's name. */
    static final String UNKNOWN_TYPE = "unknown_type:";

    /** What the types beyond {@link TermStep#MAX_UNKNOWN_KINDS} are counted under. */
    static final String OTHER_TYPES = UNKNOWN_TYPE + "(others)";

    /** The problems: an unknown type, a post that was there, an item or a meta row that was not imported. */
    static final String INVALID_TYPE = "post_invalid_type";

    static final String EXISTS = "post_exists";

    static final String FAILED = "post_failed";

    static final String META_FAILED = "post_meta_failed";

    static final String TERMS_FAILED = "post_terms_failed";

    /** The problem of global styles left out because the import's saves are filtered. */
    static final String GLOBAL_STYLES_FILTERED = "post_global_styles_filtered";

    /** The problem of an item that names more terms than an item may, and the skipped kind of the terms left out. */
    static final String TERMS_OVER_LIMIT = "post_terms_over_limit";

    static final String TERMS_LEFT_OUT = "terms_over_limit";

    /** The fields of a row's pending fix-ups: the export's id of the parent, and of the featured image. */
    static final String PENDING_PARENT = "parent";

    static final String PENDING_THUMBNAIL = "thumbnail";

    /** The start of the key of an item without a positive id. */
    static final String NO_ID = "noid:";

    /** How many items in a row may fail on their own before the import stops instead of leaving out more. */
    static final int MAX_FAILED_IN_A_ROW = 5;

    private static final String ATTACHMENT = "attachment";

    private static final String NAV_MENU = "nav_menu";

    private static final String ADMIN_PATH = "/wp-admin/";

    @Inject
    ImportMap map;

    @Inject
    Posts posts;

    @Inject
    PostImports postImports;

    @Inject
    PostLookups lookups;

    @Inject
    PostTypes types;

    @Inject
    RegisteredMeta registered;

    @Inject
    Terms terms;

    @Inject
    Taxonomies taxonomies;

    @Inject
    UserProfiles profiles;

    @Inject
    LinkBuilder links;

    @Inject
    SiteContext site;

    @Inject
    InstallMode mode;

    @Override
    public ImportPhase phase() {
        return ImportPhase.ITEMS;
    }

    /** An item and how many items of the export are done once it is. */
    private record Pending(long after, WxrItem item) {}

    /** What a run of the phase reads once, inside its first batch, and keeps: nothing of it changes while it runs. */
    private final class Run {

        private AuthorMap authors;

        private String siteUrl;

        private ZoneId zone;

        void load(ImportContext context) {
            if (authors == null) {
                authors = AuthorMap.load(context, map, profiles);
                siteUrl = siteUrl();
                zone = site.zone();
            }
        }
    }

    /**
     * What one batch works with: the save filters its saves go through, and the terms its items named so far (a batch
     * that fails takes them with it).
     */
    private static final class Batch {

        private final SaveFilters filters;

        private final Map<String, Optional<TermId>> terms = new HashMap<>();

        Batch(SaveFilters filters) {
            this.filters = filters;
        }
    }

    @Override
    public void run(ImportContext context) {
        int size = Math.max(1, context.config().batchSize());
        // a batch holds no more text than one value of the export may: memory follows the largest item
        long budget = context.config().maxValueChars();
        // and names about as many terms as one item may: the time a batch takes follows the item with the most
        int maxTerms = Math.max(0, context.config().maxItemTerms());
        long termBudget = Math.max(1, maxTerms / 2);
        Run run = new Run();
        int failedInARow = 0;
        try (WxrReader reader = context.openReader()) {
            long items = 0;
            while (items < context.position() && reader.hasNext()) {
                if (reader.next() instanceof WxrItem) {
                    items++;
                }
            }
            while (true) {
                List<Pending> batch = new ArrayList<>();
                long weight = 0;
                long named = 0;
                while (batch.size() < size && weight < budget && named < termBudget && reader.hasNext()) {
                    if (reader.next() instanceof WxrItem item) {
                        batch.add(new Pending(++items, item));
                        weight += weight(item);
                        named += Math.min(item.terms().size(), maxTerms);
                    }
                }
                if (batch.isEmpty()) {
                    return;
                }
                long next = items;
                try {
                    context.batch(
                            next,
                            () -> filtered(() -> {
                                run.load(context);
                                Batch state = new Batch(postImports.saveFilters());
                                for (Pending pending : batch) {
                                    handle(context, run, state, pending.item());
                                }
                            }));
                    failedInARow = 0;
                } catch (ImportStopped stopped) {
                    throw stopped;
                } catch (RuntimeException failure) {
                    LOG.debugf(failure, "import %d: a batch of items failed and is done again item by item", (Object)
                            context.id().value());
                    failedInARow = oneByOne(context, run, batch, failedInARow);
                }
            }
        }
    }

    /**
     * Does the items of a batch that failed, each in a batch of its own. An item that fails alone is tried once more,
     * so that a failure that was not the item's (a lock that timed out) does not cost the post; one that fails again
     * is reported and left out whole. When {@value #MAX_FAILED_IN_A_ROW} items in a row fail that way, the failure is
     * not theirs but the server's, and it is thrown: the import stops rather than leave out item after item.
     *
     * @param failedInARow how many items right before these failed that way
     * @return how many items at the end of these failed that way, counting on from {@code failedInARow}
     */
    private int oneByOne(ImportContext context, Run run, List<Pending> batch, int failedInARow) {
        int inARow = failedInARow;
        for (Pending pending : batch) {
            try {
                alone(context, run, pending);
                inARow = 0;
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException first) {
                try {
                    alone(context, run, pending);
                    inARow = 0;
                } catch (ImportStopped stopped) {
                    throw stopped;
                } catch (RuntimeException second) {
                    if (++inARow >= MAX_FAILED_IN_A_ROW) {
                        throw second;
                    }
                    LOG.warnf(
                            "import %d: item %d of the export could not be stored (%s) and is left out",
                            context.id().value(),
                            pending.after(),
                            second.getClass().getName());
                    LOG.debugf(
                            second,
                            "import %d: the failure of item %d",
                            context.id().value(),
                            pending.after());
                    context.batch(pending.after(), () -> {
                        WxrItem item = pending.item();
                        failed(context, label(text(item.postType())), text(item.title()), null);
                        return null;
                    });
                }
            }
        }
        return inARow;
    }

    private void alone(ImportContext context, Run run, Pending pending) {
        context.batch(
                pending.after(),
                () -> filtered(() -> {
                    run.load(context);
                    handle(context, run, new Batch(postImports.saveFilters()), pending.item());
                }));
    }

    /**
     * Runs the work of a batch. In a network every save it makes is filtered, whatever the importing user may save
     * unfiltered, as WordPress filters every import in a network; on a single site the user's own filters apply.
     */
    private Void filtered(Runnable work) {
        if (mode.multisite()) {
            return postImports.filtered(() -> {
                work.run();
                return null;
            });
        }
        work.run();
        return null;
    }

    /** Handles one item inside a batch. */
    private void handle(ImportContext context, Run run, Batch batch, WxrItem item) {
        String type = text(item.postType());
        String title = text(item.title());
        if (type.equals(NAV_MENU_ITEM)) {
            context.counts().skip(NAV_MENU_ITEM);
            return;
        }
        if (type.equals(REVISION)) {
            context.counts().skip(REVISION);
            return;
        }
        if (!types.registered(type)) {
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(
                            INVALID_TYPE,
                            shown,
                            "Failed to import “" + shown + "”: Invalid post type " + AuthorNames.shortened(type)));
            TermStep.skipKind(context.counts(), UNKNOWN_TYPE, OTHER_TYPES, type);
            return;
        }
        if (type.equals(GLOBAL_STYLES) && batch.filters.kses()) {
            // WordPress filters the styles' JSON for such a save; that filter is not here yet, so nothing is stored
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(
                            GLOBAL_STYLES_FILTERED,
                            shown,
                            "The global styles “" + shown + "” were left out: the import's saves are filtered, and"
                                    + " global styles cannot be filtered yet."));
            context.counts().skip(GLOBAL_STYLES);
            return;
        }
        String key = key(item);
        Optional<ImportMapEntity> row = map.find(context.site(), context.source(), ImportMap.Kind.POST, key);
        if (row.isPresent() && present(PostId.of(row.get().newId))) {
            if (Objects.equals(row.get().jobId, context.id().value())) {
                // the same id a second time in the export: WordPress takes the first and says nothing
                context.counts().skip(DUPLICATE_ID);
            } else {
                context.counts().add(MAPPED);
            }
            return;
        }
        if ("auto-draft".equals(item.status())) {
            context.counts().skip(AUTO_DRAFT);
            return;
        }
        if (type.equals(ATTACHMENT)) {
            context.counts().skip(ATTACHMENTS);
            return;
        }
        ItemDates.Parsed date = ItemDates.parse(item.postDate());
        if (date.kind() == ItemDates.Kind.INVALID) {
            failed(context, label(type), title, PostException.invalidDate().getMessage());
            return;
        }
        Optional<Instant> gmt = ItemDates.gmt(item.postDateGmt());
        MetaRules.PostRows meta = MetaRules.postMeta(item.postMeta(), run.authors.byOldId());
        ObjectNode pending = JsonNodeFactory.instance.objectNode();
        Optional<PostId> thumbnail = Optional.empty();
        if (meta.thumbnail().isPresent()) {
            thumbnail = mapped(context, meta.thumbnail().getAsLong());
            if (thumbnail.isEmpty()) {
                pending.put(PENDING_THUMBNAIL, meta.thumbnail().getAsLong());
            }
        }
        Optional<PostId> existing = existing(context, run, title, date, gmt, type);
        if (existing.isPresent()) {
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(EXISTS, shown, label(type) + " “" + shown + "” already exists."));
            record(context, key, row, existing.get(), false, pending);
            // a post the importing user may not read is known from now on, and gets nothing
            Optional<PostSnapshot> post = find(existing.get());
            if (post.isPresent()) {
                assign(context, batch, item, post.get(), title);
                addMeta(context, post.get(), title, meta.entries(), true);
                if (thumbnail.isPresent()) {
                    postImports.replaceMeta(
                            post.get().id(),
                            MetaRules.THUMBNAIL,
                            List.of(LongNode.valueOf(thumbnail.get().value())));
                }
            }
            context.counts().add(EXISTING);
        } else {
            Optional<PostSnapshot> post = create(context, run, item, type, title, date, gmt, pending);
            if (post.isEmpty()) {
                return;
            }
            record(context, key, row, post.get().id(), true, pending);
            assign(context, batch, item, post.get(), title);
            List<PostImports.MetaEntry> entries = new ArrayList<>(meta.entries());
            thumbnail.ifPresent(image ->
                    entries.add(new PostImports.MetaEntry(MetaRules.THUMBNAIL, LongNode.valueOf(image.value()))));
            addMeta(context, post.get(), title, entries, false);
            if (item.isSticky() != null && item.isSticky() == 1) {
                postImports.stick(post.get().id());
            }
            context.counts().add(CREATED);
        }
        for (String leftOut : meta.leftOut()) {
            context.problems().add(metaProblem(type, title, leftOut));
        }
        if (!item.comments().isEmpty()) {
            context.counts().skip(COMMENTS, item.comments().size());
        }
    }

    /**
     * Creates the item's post; empty when the posts module refuses it before writing anything, which is reported.
     * A parent the import does not have yet is noted in {@code pending}.
     */
    private Optional<PostSnapshot> create(
            ImportContext context,
            Run run,
            WxrItem item,
            String type,
            String title,
            ItemDates.Parsed date,
            Optional<Instant> gmt,
            ObjectNode pending) {
        String content = text(item.content());
        String excerpt = text(item.excerpt());
        if (context.options().rewriteUrls() && !context.source().isEmpty()) {
            content = BaseUrlRewriter.rewrite(content, context.source(), run.siteUrl);
            excerpt = BaseUrlRewriter.rewrite(excerpt, context.source(), run.siteUrl);
        }
        PostChanges.Builder changes = PostChanges.builder()
                .type(type)
                .status(text(item.status()))
                .title(title)
                .content(content)
                .excerpt(excerpt)
                .slug(text(item.postName()))
                .password(text(item.postPassword()))
                .commentStatus(text(item.commentStatus()))
                .pingStatus(text(item.pingStatus()))
                .author(run.authors.userOf(item.creator()))
                .menuOrder(menuOrder(item.menuOrder()));
        if (date.given()) {
            changes.date(date.at());
        }
        gmt.ifPresent(changes::dateGmt);
        if (item.guid() != null && !item.guid().isEmpty()) {
            changes.guid(item.guid());
        }
        Long id = item.postId();
        if (context.options().preserveIds() && id != null && id > 0) {
            changes.importId(id);
        }
        Long parent = item.postParent();
        if (parent != null && parent > 0 && !parent.equals(id)) {
            Optional<PostId> known = mapped(context, parent);
            if (known.isPresent()) {
                changes.parent(known.get());
            } else {
                pending.put(PENDING_PARENT, parent.longValue());
            }
        }
        try {
            return Optional.of(posts.create(changes.build()));
        } catch (PostException refused) {
            // once the save has written, the batch cannot go on: it is done again item by item
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
            failed(context, label(type), title, refused.getMessage());
        } catch (ForbiddenException refused) {
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
            failed(context, label(type), title, "The importing user may not create this post.");
        }
        return Optional.empty();
    }

    /**
     * WordPress's duplicate check for an item: a post of the site with the item's title, date and type. The date is
     * compared as the export writes it, and also as a post imported from the item is dated here: its GMT date in the
     * site's time zone, and its local date as the zone has it (a time the zone skips is the time after the gap). An
     * item with the zero date finds nothing, as in WordPress, where no post has that date. An item without title and
     * date finds nothing either: WordPress then takes whichever post of the type its database answers first.
     */
    private Optional<PostId> existing(
            ImportContext context, Run run, String title, ItemDates.Parsed date, Optional<Instant> gmt, String type) {
        if (date.kind() == ItemDates.Kind.ZERO || (!date.given() && phpEmpty(title))) {
            return Optional.empty();
        }
        if (!date.given()) {
            return lookups.exists(context.site(), title, Optional.empty(), type);
        }
        Set<LocalDateTime> dates = new LinkedHashSet<>();
        dates.add(date.at());
        gmt.ifPresent(instant -> dates.add(LocalDateTime.ofInstant(instant, run.zone)));
        dates.add(ZonedDateTime.ofLocal(date.at(), run.zone, null).toLocalDateTime());
        for (LocalDateTime local : dates) {
            Optional<PostId> found = lookups.exists(context.site(), title, Optional.of(local), type);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** Sets the item's terms on the post, taxonomy by taxonomy, replacing what the post had there. */
    private void assign(ImportContext context, Batch batch, WxrItem item, PostSnapshot post, String title) {
        Map<String, List<TermRef>> byTaxonomy = new LinkedHashMap<>();
        int limit = Math.max(0, context.config().maxItemTerms());
        int read = 0;
        long leftOut = 0;
        for (WxrItemTerm term : item.terms()) {
            if (term.nicename() == null) {
                // WordPress reads only the terms of an item that carry a slug
                continue;
            }
            if (read >= limit) {
                leftOut++;
                continue;
            }
            read++;
            String taxonomy = term.taxonomy();
            if (taxonomy.equals(NAV_MENU)) {
                context.counts().skip(NAV_MENU);
                continue;
            }
            String name = text(term.name());
            if (!taxonomies.registered(taxonomy)) {
                context.problems().add(termProblem(taxonomy, name));
                TermStep.skipUnknownTaxonomy(context.counts(), taxonomy);
                continue;
            }
            Optional<TermId> id = term(context, batch, taxonomy, term.nicename(), name);
            if (id.isPresent()) {
                byTaxonomy.computeIfAbsent(taxonomy, tax -> new ArrayList<>()).add(TermRef.id(id.get()));
            }
        }
        if (leftOut > 0) {
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(
                            TERMS_OVER_LIMIT,
                            shown,
                            "The " + label(post.type()) + " “" + shown + "” names " + (limit + leftOut)
                                    + " terms: the first " + limit + " are imported, the others are left out."));
            context.counts().skip(TERMS_LEFT_OUT, leftOut);
        }
        for (Map.Entry<String, List<TermRef>> assignment : byTaxonomy.entrySet()) {
            try {
                terms.setPostTerms(post.id(), assignment.getKey(), assignment.getValue(), false);
            } catch (TermException | ForbiddenException refused) {
                if (QuarkusTransaction.isRollbackOnly()) {
                    throw refused;
                }
                String shown = AuthorNames.shortened(title);
                context.problems()
                        .add(ImportProblem.about(
                                TERMS_FAILED,
                                shown,
                                "The " + AuthorNames.shortened(assignment.getKey()) + " terms of the "
                                        + label(post.type()) + " “" + shown + "” could not be set."));
            }
        }
    }

    /**
     * The term an item names: the one that has the slug (as a slug, then as a name), else the one an earlier import
     * created for that slug, else a new one, which gets a map row. Empty when the term cannot be created, which is
     * reported with the line WordPress's importer prints.
     */
    private Optional<TermId> term(ImportContext context, Batch batch, String taxonomy, String slug, String name) {
        // without a slug nothing is looked up, in WordPress neither: every such term is created, or refused
        String cached = slug.isEmpty() ? null : taxonomy + '\u0000' + slug;
        if (cached != null) {
            Optional<TermId> known = batch.terms.get(cached);
            if (known != null && known.isPresent()) {
                return known;
            }
        }
        Optional<TermId> found;
        try {
            found = Optional.of(findOrCreate(context, taxonomy, slug, name));
        } catch (TermException | ForbiddenException refused) {
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
            context.problems().add(termProblem(taxonomy, name));
            context.counts().add(TermStep.FAILED_COUNT);
            found = Optional.empty();
        }
        if (cached != null) {
            batch.terms.put(cached, found);
        }
        return found;
    }

    private TermId findOrCreate(ImportContext context, String taxonomy, String slug, String name) {
        Optional<ImportMapEntity> row = Optional.empty();
        if (!slug.isEmpty()) {
            Optional<TermSnapshot> existing = terms.exists(taxonomy, slug, OptionalLong.empty());
            if (existing.isPresent()) {
                return existing.get().id();
            }
            row = map.find(context.site(), context.source(), ImportMap.Kind.TERM, TermEntries.slugKey(taxonomy, slug));
            if (row.isPresent()) {
                // the term an earlier import created for the slug, which has another slug by now
                TermId mapped = TermId.of(row.get().newId);
                if (terms.find(mapped, taxonomy).isPresent()) {
                    return mapped;
                }
            }
        }
        TermSnapshot created = terms.create(
                taxonomy, TermChanges.builder().name(name).slug(slug).build());
        if (slug.isEmpty()) {
            // known by the slug it got
            row = map.find(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.TERM,
                    TermEntries.slugKey(taxonomy, created.slug()));
        }
        if (row.isPresent()) {
            row.get().pending = null;
            map.repoint(row.get(), created.id().value(), context.id(), true, null);
        } else {
            map.record(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.TERM,
                    TermEntries.slugKey(taxonomy, slug.isEmpty() ? created.slug() : slug),
                    created.id().value(),
                    context.id(),
                    true,
                    null,
                    null);
        }
        context.counts().add(TermStep.CREATED);
        return created.id();
    }

    /**
     * Adds the rows to the post. When a value is refused (a registered key's sanitizer does not take it), the rows of
     * registered keys are tried one by one, the refused ones are reported and the others are added.
     */
    private void addMeta(
            ImportContext context,
            PostSnapshot post,
            String title,
            List<PostImports.MetaEntry> entries,
            boolean skipIdentical) {
        if (skipIdentical) {
            entries = withoutRowsHeld(post, entries);
        }
        if (entries.isEmpty()) {
            return;
        }
        try {
            postImports.addMeta(post.id(), entries, skipIdentical);
            return;
        } catch (PostException gone) {
            throw gone;
        } catch (IllegalArgumentException refused) {
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
        }
        Map<String, MetaKeyDefinition> keys = new HashMap<>();
        for (MetaKeyDefinition definition : registered.keys(post.type())) {
            // the type's own registration of a key comes after the one for every type, and wins
            keys.put(definition.key(), definition);
        }
        List<PostImports.MetaEntry> accepted = new ArrayList<>(entries.size());
        for (PostImports.MetaEntry entry : entries) {
            MetaKeyDefinition definition = keys.get(entry.key());
            if (definition != null) {
                try {
                    registered.sanitize(post, definition, entry.value());
                } catch (IllegalArgumentException refused) {
                    context.problems().add(metaProblem(post.type(), title, entry.key()));
                    continue;
                }
            }
            accepted.add(entry);
        }
        if (!accepted.isEmpty()) {
            postImports.addMeta(post.id(), accepted, skipIdentical);
        }
    }

    /**
     * The rows without those the post holds as they are, the same key and the very same value: the posts module then
     * compares only what is left, value by value, in its own looser way. An export imported into its posts again
     * leaves nothing to compare.
     */
    private static List<PostImports.MetaEntry> withoutRowsHeld(PostSnapshot post, List<PostImports.MetaEntry> entries) {
        Map<String, List<JsonNode>> stored = post.meta();
        if (stored.isEmpty()) {
            return entries;
        }
        Map<String, Set<JsonNode>> held = new HashMap<>();
        List<PostImports.MetaEntry> left = new ArrayList<>(entries.size());
        for (PostImports.MetaEntry entry : entries) {
            List<JsonNode> values = stored.get(entry.key());
            if (values != null
                    && held.computeIfAbsent(entry.key(), key -> new HashSet<>(values))
                            .contains(entry.value())) {
                continue;
            }
            left.add(entry);
        }
        return left;
    }

    /** Writes the item's row; a row whose post is gone is pointed at the new one. */
    private void record(
            ImportContext context,
            String key,
            Optional<ImportMapEntity> row,
            PostId post,
            boolean created,
            ObjectNode pending) {
        JsonNode marks = pending.isEmpty() ? null : pending;
        if (row.isPresent()) {
            row.get().pending = marks;
            map.repoint(row.get(), post.value(), context.id(), created, null);
        } else {
            map.record(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.POST,
                    key,
                    post.value(),
                    context.id(),
                    created,
                    null,
                    marks);
        }
    }

    /** The post the import has for the export's post {@code oldId}, while that post exists. */
    private Optional<PostId> mapped(ImportContext context, long oldId) {
        return map.find(context.site(), context.source(), ImportMap.Kind.POST, Long.toString(oldId))
                .map(row -> PostId.of(row.newId))
                .filter(this::present);
    }

    /** Whether the site has the post; a post the importing user may not read is there all the same. */
    private boolean present(PostId post) {
        try {
            return posts.find(post).isPresent();
        } catch (ForbiddenException unreadable) {
            return true;
        }
    }

    private Optional<PostSnapshot> find(PostId post) {
        try {
            return posts.find(post);
        } catch (ForbiddenException unreadable) {
            return Optional.empty();
        }
    }

    /**
     * The site's URL as links are rewritten to it: the application's address in the scheme its admin has, since an
     * import is an admin's doing and no request is at hand to take the scheme from.
     */
    private String siteUrl() {
        String admin = links.admin("");
        return admin.endsWith(ADMIN_PATH) ? admin.substring(0, admin.length() - ADMIN_PATH.length()) : links.siteUrl();
    }

    /** The singular name of a post type, as WordPress's importer names an item's type; the key of an unknown type. */
    private String label(String type) {
        return types.find(type)
                .map(PostTypeDefinition::labels)
                .map(labels -> labels.get("singular_name"))
                .filter(name -> !name.isEmpty())
                .orElse(AuthorNames.shortened(type));
    }

    /** Reports an item that was not imported, with the line WordPress's importer prints and the reason, if any. */
    private static void failed(ImportContext context, String label, String title, String reason) {
        String shown = AuthorNames.shortened(title);
        context.problems()
                .add(ImportProblem.about(
                        FAILED,
                        shown,
                        "Failed to import " + label + " “" + shown + "”" + (reason == null ? "" : ": " + reason)));
        context.counts().add(FAILED_COUNT);
    }

    private ImportProblem metaProblem(String type, String title, String key) {
        String shown = AuthorNames.shortened(key);
        return ImportProblem.about(
                META_FAILED,
                shown,
                "The meta value " + shown + " of the " + label(type) + " “" + AuthorNames.shortened(title)
                        + "” could not be stored and was left out.");
    }

    /** The line WordPress's importer prints for a term of an item that it could not create. */
    private static ImportProblem termProblem(String taxonomy, String name) {
        String shown = AuthorNames.shortened(name);
        return ImportProblem.about(
                TermStep.FAILED, shown, "Failed to import " + AuthorNames.shortened(taxonomy) + " " + shown);
    }

    /**
     * The key of an item's map row: its id in the export, or, for an item without a positive id, {@value #NO_ID} and
     * the SHA-256 of its type, title, date, slug, guid, content and excerpt, so that the same item of the same export
     * has the same key, and only an item that repeats all of them shares it.
     */
    static String key(WxrItem item) {
        Long id = item.postId();
        if (id != null && id > 0) {
            return Long.toString(id);
        }
        return NO_ID
                + ImportMap.hash(String.join(
                        "\u0000",
                        text(item.postType()),
                        text(item.title()),
                        text(item.postDate()),
                        text(item.postName()),
                        text(item.guid()),
                        text(item.content()),
                        text(item.excerpt())));
    }

    /** A menu order as the column holds it: WordPress's database stores the nearest number it can. */
    static int menuOrder(Long order) {
        if (order == null) {
            return 0;
        }
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, order));
    }

    /** How much text an item holds, in characters: what a batch is measured by. */
    static long weight(WxrItem item) {
        long weight = length(item.title()) + length(item.content()) + length(item.excerpt());
        for (WxrMeta meta : item.postMeta()) {
            weight += length(meta.key()) + length(meta.value());
        }
        for (WxrItemTerm term : item.terms()) {
            weight += length(term.nicename()) + length(term.name());
        }
        for (WxrComment comment : item.comments()) {
            weight += length(comment.content());
            for (WxrMeta meta : comment.commentMeta()) {
                weight += length(meta.key()) + length(meta.value());
            }
        }
        return weight;
    }

    private static int length(String text) {
        return text == null ? 0 : text.length();
    }

    private static String text(String field) {
        return field == null ? "" : field;
    }

    /** PHP's {@code empty()} for text: "" and "0". */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }
}
