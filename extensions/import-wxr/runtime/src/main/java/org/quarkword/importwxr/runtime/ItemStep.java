package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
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
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrComment;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrItemTerm;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.lib.wxr.WxrReader;
import org.quarkword.posts.GlobalStylesSaveFilter;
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
import org.quarkword.taxonomy.TermCounting;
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
 *       ({@code wp_global_styles}) are saved through the global styles filter while the import's saves are
 *       filtered; in an application without a module that filters them they are left out, reported and counted.
 *   <li>An item this import already handled under the same id is left out and counted ({@code duplicate_id}); one an
 *       earlier import of the export mapped, whose post still exists, is left alone ({@code posts_mapped}). An
 *       auto-draft is left out and counted. An attachment is left out and counted in an application without the
 *       media module, and on a site whose media library is turned off.
 *   <li>An item whose date is no date is reported and left out.
 *   <li>A post the site already has with the item's title, date and type (WordPress's {@code post_exists}) is used:
 *       it gets the item's terms and those of its meta rows it does not hold yet, and the line WordPress prints for
 *       it is recorded.
 *   <li>Otherwise the post is created as the importing user would save it: with the item's id when ids are kept and
 *       no post of the network has it, its status, dates, slug, password, comment and ping status, menu order and
 *       guid, the user its author was mapped to, its parent when the import already has it, and its content and
 *       excerpt after the base URL rewrite. Then it gets its terms and its meta, and is made sticky when the item is.
 *       An attachment is created by the media library with its file ({@link Attachments}); when it has no file (files
 *       are not fetched, the download failed, the library refuses the file), its post is created alone, and a failure
 *       is reported with the line WordPress's importer prints.
 * </ol>
 *
 * <p>On a single site the save filters are the importing user's: kses applies as it applies to that user. In a
 * network every save of the import is filtered, whatever the user may save unfiltered, as WordPress filters every
 * import there: title, content and excerpt through kses, custom CSS stripped from blocks, the footnotes sanitized,
 * and the duplicate check compares the title filtered the same way.
 *
 * <p>A parent the import does not have yet, and a featured image it does not have yet, are noted in the post's map
 * row ({@code pending.parent}, {@code pending.thumbnail}: the export's ids) for the fix-ups, and every post it creates
 * is marked for the rewrite of its texts ({@code pending.text}). Every post created or
 * used gets a map row under the item's id; an item without a positive id gets one under a key made of its type,
 * title, date, slug, guid, content and excerpt.
 *
 * <p>The terms of an item are looked up by slug as WordPress looks them up, and created from name and slug when
 * missing; a created term gets a map row. Per taxonomy the item's terms replace the post's. A {@code nav_menu} term
 * is left out and counted, and a term of a taxonomy the site does not have is reported and counted. Only the first
 * terms of an item are read, as many as the configuration allows; the others are left out and reported.
 *
 * <p>A batch holds up to the configured number of items, fewer when they are large or name many terms, so that a
 * batch stays well inside the time a transaction may take. The files of a batch's attachments are fetched before it,
 * outside any transaction, and a batch begins with the attachment whose file it stores: a batch stores one file, and
 * stores it before it writes anything else. An item the posts or taxonomy module refuses before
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

    /** Counts: attachments created with their file, and attachment posts created without one. */
    static final String ATTACHMENTS_CREATED = "attachments_created";

    static final String ATTACHMENTS_WITHOUT_FILE = "attachments_without_file";

    /** The problem of an attachment whose file could not be fetched or stored: its post has none. */
    static final String FETCH_FAILED = "attachment_fetch_failed";

    /** The meta key of an attachment's alternative text, which the media library keeps with the file. */
    static final String ALT_TEXT = "_wp_attachment_image_alt";

    /**
     * The type of global styles, and the skipped kind its items are counted under while saves are filtered and no
     * module filters global styles.
     */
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

    /** The problem of global styles left out because the import's saves are filtered and cannot filter them. */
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

    static final String ATTACHMENT = "attachment";

    private static final String NAV_MENU = "nav_menu";

    /** The taxonomy whose term names the theme of a template or template part. */
    private static final String THEME = "wp_theme";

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
    TermCounting counting;

    @Inject
    UserProfiles profiles;

    @Inject
    LinkBuilder links;

    @Inject
    SiteContext site;

    @Inject
    InstallMode mode;

    /** WordPress's filter of global styles content; absent in an application without a module that filters them. */
    @Inject
    GlobalStylesSaveFilter globalStyles;

    /** The media module's side of the import; unsatisfied in an application without that module. */
    @Inject
    Instance<Attachments> attachments;

    @Override
    public ImportPhase phase() {
        return ImportPhase.ITEMS;
    }

    /**
     * An item and how many items of the export are done once it is.
     *
     * @param item the item as it is imported: without invalid bytes (see {@link InvalidBytes})
     * @param sorted what its invalid bytes leave out
     */
    private record Pending(long after, WxrItem item, InvalidBytes sorted) {

        Pending(long after, InvalidBytes sorted) {
            this(after, sorted.item(), sorted);
        }
    }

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

        /** The attachments of the run; null in an application without the media module. */
        private final Attachments.Session files;

        private final Map<String, Optional<TermId>> terms = new HashMap<>();

        Batch(SaveFilters filters, Attachments.Session files) {
            this.filters = filters;
            this.files = files;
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
        try (WxrReader reader = context.openReader();
                Files files =
                        new Files(attachments.isResolvable() ? attachments.get().open(context) : null)) {
            long items = 0;
            while (items < context.position() && reader.hasNext()) {
                if (reader.next() instanceof WxrItem) {
                    items++;
                }
            }
            while (true) {
                List<Pending> window = new ArrayList<>();
                long weight = 0;
                long named = 0;
                while (window.size() < size && weight < budget && named < termBudget && reader.hasNext()) {
                    // an item the end of a cut-off file broke in two is left out, as WordPress's importer leaves it,
                    // unless the break came after its first meta row or comment began: then it is imported with its
                    // whole rows, and a comment the break split is left out
                    if (reader.next() instanceof WxrItem read && (!reader.cutOff() || reader.cutAfterRows())) {
                        WxrItem item = reader.cutInComment() ? withoutLastComment(read) : read;
                        window.add(new Pending(++items, InvalidBytes.of(item)));
                        weight += weight(item);
                        named += Math.min(item.terms().size(), maxTerms);
                    }
                }
                if (window.isEmpty()) {
                    return;
                }
                int from = 0;
                while (from < window.size()) {
                    // the files of the next attachments, fetched before the batches that store them
                    int to = from + fetch(context, run, files.session, window.subList(from, window.size()));
                    int start = from;
                    for (int i = from + 1; i < to; i++) {
                        // a batch stores one file, first of all: it begins with the attachment that brings one
                        if (files.bringsFile(window.get(i).item())) {
                            failedInARow = commit(context, run, files.session, window.subList(start, i), failedInARow);
                            start = i;
                        }
                    }
                    failedInARow = commit(context, run, files.session, window.subList(start, to), failedInARow);
                    files.release();
                    from = to;
                }
            }
        }
    }

    /** The attachments of a run, or none in an application without the media module; closed with the run. */
    private record Files(Attachments.Session session) implements AutoCloseable {

        boolean bringsFile(WxrItem item) {
            return session != null && session.bringsFile(item);
        }

        void release() {
            if (session != null) {
                session.release();
            }
        }

        @Override
        public void close() {
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * Fetches the files of the first attachments among {@code rest}, and answers how many of its items may now be
     * stored: all of them when none is an attachment that is fetched.
     */
    private int fetch(ImportContext context, Run run, Attachments.Session files, List<Pending> rest) {
        if (files == null || !context.options().fetchAttachments()) {
            return rest.size();
        }
        List<WxrItem> items = new ArrayList<>(rest.size());
        boolean any = false;
        for (Pending pending : rest) {
            items.add(pending.item());
            // an attachment whose post cannot be stored fetches nothing
            any |= ATTACHMENT.equals(pending.item().postType())
                    && !pending.sorted().postInvalid();
        }
        if (!any) {
            return rest.size();
        }
        int covered = files.fetch(items, item -> wantsFile(context, run, item));
        return Math.max(1, Math.min(covered, rest.size()));
    }

    /**
     * Whether the attachment item will be imported as a new post, as {@link #handle} decides it: not one the import
     * has, not an auto-draft, not one whose date is no date, and not one the site already has.
     */
    private boolean wantsFile(ImportContext context, Run run, WxrItem item) {
        if (!types.registered(ATTACHMENT)) {
            return false;
        }
        Optional<ImportMapEntity> row = map.find(context.site(), context.source(), ImportMap.Kind.POST, key(item));
        if (row.isPresent() && present(PostId.of(row.get().newId))) {
            return false;
        }
        if ("auto-draft".equals(item.status())) {
            return false;
        }
        ItemDates.Parsed date = ItemDates.parse(item.postDate());
        if (date.kind() == ItemDates.Kind.INVALID) {
            return false;
        }
        run.load(context);
        Optional<Instant> gmt = ItemDates.gmt(item.postDateGmt());
        boolean[] exists = new boolean[1];
        filtered(() -> exists[0] = existing(context, run, text(item.title()), date, gmt, ATTACHMENT)
                .isPresent());
        return !exists[0];
    }

    /**
     * Runs the items as one batch, then makes the sizes of the images it stored. When the batch fails, its items are
     * done again one by one.
     *
     * @param failedInARow how many items right before these failed on their own
     * @return how many items at the end of these failed on their own, counting on from {@code failedInARow}
     */
    private int commit(
            ImportContext context, Run run, Attachments.Session files, List<Pending> batch, int failedInARow) {
        long next = batch.get(batch.size() - 1).after();
        try {
            context.batch(
                    next,
                    () -> filtered(() -> {
                        run.load(context);
                        Batch state = new Batch(postImports.saveFilters(), files);
                        for (Pending pending : batch) {
                            handle(context, run, state, pending);
                        }
                    }));
        } catch (ImportStopped stopped) {
            throw stopped;
        } catch (RuntimeException failure) {
            undone(files, failure);
            LOG.debugf(failure, "import %d: a batch of items failed and is done again item by item", (Object)
                    context.id().value());
            return oneByOne(context, run, files, batch, failedInARow);
        }
        if (files != null) {
            files.committed();
        }
        return 0;
    }

    /**
     * Does the items of a batch that failed, each in a batch of its own. An item that fails alone is tried once more,
     * so that a failure that was not the item's (a lock that timed out) does not cost the post; one that fails again
     * is reported and left out whole. An attachment that was refused after its file was written is done again
     * without its file. When {@value #MAX_FAILED_IN_A_ROW} items in a row fail that way, the failure is
     * not theirs but the server's, and it is thrown: the import stops rather than leave out item after item.
     *
     * @param failedInARow how many items right before these failed that way
     * @return how many items at the end of these failed that way, counting on from {@code failedInARow}
     */
    private int oneByOne(
            ImportContext context, Run run, Attachments.Session files, List<Pending> batch, int failedInARow) {
        int inARow = failedInARow;
        for (Pending pending : batch) {
            try {
                alone(context, run, files, pending);
                inARow = 0;
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException first) {
                undone(files, first);
                try {
                    alone(context, run, files, pending);
                    inARow = 0;
                } catch (ImportStopped stopped) {
                    throw stopped;
                } catch (RuntimeException second) {
                    undone(files, second);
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
                        failed(
                                context,
                                label(text(item.postType())),
                                pending.sorted().shownTitle(),
                                null);
                        return null;
                    });
                }
            }
        }
        return inARow;
    }

    /**
     * After a batch failed: the file it stored is removed, and an attachment that was refused after its file was
     * written is imported without the file from now on, since the file is not what failed.
     */
    private static void undone(Attachments.Session files, RuntimeException failure) {
        if (files == null) {
            return;
        }
        files.rolledBack();
        if (failure instanceof Attachments.StoreRefused refused) {
            files.withoutFile(refused.item(), refusal(refused));
        }
    }

    /** Why an attachment was refused, as a problem tells it: the refusal's own text when it has one. */
    private static String refusal(Attachments.StoreRefused refused) {
        String message = refused.getMessage();
        return message == null || message.isEmpty()
                ? "The attachment could not be saved with its file."
                : AuthorNames.shortened(message);
    }

    private void alone(ImportContext context, Run run, Attachments.Session files, Pending pending) {
        context.batch(
                pending.after(),
                () -> filtered(() -> {
                    run.load(context);
                    handle(context, run, new Batch(postImports.saveFilters(), files), pending);
                }));
        if (files != null) {
            files.committed();
        }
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
    private void handle(ImportContext context, Run run, Batch batch, Pending next) {
        WxrItem item = next.item();
        InvalidBytes sorted = next.sorted();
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
                            "Failed to import \u201c" + shown + "\u201d: Invalid post type "
                                    + AuthorNames.shortened(type)));
            TermStep.skipKind(context.counts(), UNKNOWN_TYPE, OTHER_TYPES, type);
            return;
        }
        if (type.equals(GLOBAL_STYLES) && batch.filters.kses() && !globalStyles.present()) {
            // WordPress filters the styles' JSON for such a save; without a module that does, nothing is stored
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(
                            GLOBAL_STYLES_FILTERED,
                            shown,
                            "The global styles \u201c" + shown
                                    + "\u201d were left out: the import's saves are filtered, and"
                                    + " global styles cannot be filtered without the global styles module."));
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
        boolean attachment = type.equals(ATTACHMENT);
        if (attachment && (batch.files == null || !batch.files.available())) {
            // no media library to hold it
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
                    .add(ImportProblem.about(
                            EXISTS, shown, label(type) + " \u201c" + shown + "\u201d already exists."));
            record(context, key, row, existing.get(), false, pending, attachment ? batch.files.known(item) : null);
            // a post the importing user may not read is known from now on, and gets nothing
            Optional<PostSnapshot> post = find(existing.get());
            if (post.isPresent()) {
                assign(context, batch, item, post.get(), title, true);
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
            if (sorted.postInvalid()) {
                // bytes that are not UTF-8 in its title, content, excerpt or guid: WordPress cannot store the post,
                // and leaves it out with its meta, terms and comments; a title with them is shown empty
                failed(context, label(type), sorted.shownTitle(), null);
                return;
            }
            List<PostImports.MetaEntry> entries = new ArrayList<>(meta.entries());
            Fields fields = fields(context, run, item, type, title, date, gmt, pending);
            Optional<PostSnapshot> post;
            JsonNode data = null;
            String counted = CREATED;
            if (attachment) {
                Attachments.Outcome outcome = batch.files.store(item, fields.draft(altText(entries)));
                data = outcome.data();
                if (outcome.stored().isPresent()) {
                    post = outcome.stored();
                    // the media library keeps the alternative text with the file
                    entries.removeIf(entry -> entry.key().equals(ALT_TEXT));
                    counted = ATTACHMENTS_CREATED;
                } else {
                    // no file: the post alone, so that what names it still finds it
                    post = create(context, fields, item);
                    if (post.isPresent() && outcome.failure().isPresent()) {
                        String shown = AuthorNames.shortened(title);
                        context.problems()
                                .add(ImportProblem.about(
                                        FETCH_FAILED,
                                        shown,
                                        "Failed to import " + label(type) + " \u201c" + shown + "\u201d: "
                                                + outcome.failure().get()));
                    }
                    counted = ATTACHMENTS_WITHOUT_FILE;
                }
            } else {
                post = create(context, fields, item);
            }
            if (post.isEmpty()) {
                return;
            }
            // its texts are rewritten in the fix-ups, by this job or, when it stops first, by the next import
            pending.put(FixupStep.PENDING_TEXT, true);
            record(context, key, row, post.get().id(), true, pending, data);
            assign(context, batch, item, post.get(), title, false);
            thumbnail.ifPresent(image ->
                    entries.add(new PostImports.MetaEntry(MetaRules.THUMBNAIL, LongNode.valueOf(image.value()))));
            addMeta(context, post.get(), title, entries, false);
            if (item.isSticky() != null && item.isSticky() == 1) {
                postImports.stick(post.get().id());
            }
            context.counts().add(counted);
        }
        for (String leftOut : meta.leftOut()) {
            context.problems().add(metaProblem(type, title, leftOut));
        }
        // the rows and terms that held bytes that are not UTF-8 were left out: WordPress drops a meta row silently, and
        // fails a term with its line, the name shown empty when it held them
        for (String leftOut : sorted.droppedMeta()) {
            context.problems().add(metaProblem(type, title, leftOut));
        }
        for (Map.Entry<String, String> term : sorted.droppedTerms()) {
            context.problems().add(termProblem(term.getKey(), term.getValue()));
        }
        if (!item.comments().isEmpty()) {
            context.counts().skip(COMMENTS, item.comments().size());
        }
    }

    /**
     * What an item's post is made of.
     *
     * @param guid the export's guid, or null when the item has none
     * @param parent the parent, when the import has it and the post may have it at once
     */
    private record Fields(
            String type,
            String title,
            String content,
            String excerpt,
            String status,
            String slug,
            String password,
            String commentStatus,
            String pingStatus,
            UserId author,
            int menuOrder,
            Optional<LocalDateTime> date,
            Optional<Instant> gmt,
            String guid,
            OptionalLong importId,
            Optional<PostId> parent) {

        /** These fields as the media library stores an attachment from them. */
        Attachments.Draft draft(Optional<String> altText) {
            return new Attachments.Draft(
                    title,
                    content,
                    excerpt,
                    status,
                    slug,
                    password,
                    commentStatus,
                    pingStatus,
                    menuOrder,
                    author,
                    date,
                    gmt,
                    importId,
                    parent,
                    altText);
        }
    }

    /**
     * Reads the fields of the item's post: its texts after the base URL rewrite, the user its creator was mapped to,
     * its dates, the id to keep, and its parent. A parent the import does not have yet is noted in {@code pending};
     * so is an attachment's parent that is itself an attachment, which the media library takes for no upload.
     */
    private Fields fields(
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
        Long id = item.postId();
        OptionalLong importId =
                context.options().preserveIds() && id != null && id > 0 ? OptionalLong.of(id) : OptionalLong.empty();
        Optional<PostId> parent = Optional.empty();
        Long oldParent = item.postParent();
        if (oldParent != null && oldParent > 0 && !oldParent.equals(id)) {
            parent = mapped(context, oldParent);
            if (parent.isPresent() && type.equals(ATTACHMENT) && !mayHoldAttachment(parent.get())) {
                parent = Optional.empty();
            }
            if (parent.isEmpty()) {
                pending.put(PENDING_PARENT, oldParent.longValue());
            }
        }
        return new Fields(
                type,
                title,
                content,
                excerpt,
                text(item.status()),
                text(item.postName()),
                text(item.postPassword()),
                text(item.commentStatus()),
                text(item.pingStatus()),
                run.authors.userOf(item.creator()),
                menuOrder(item.menuOrder()),
                date.given() ? Optional.of(date.at()) : Optional.empty(),
                gmt,
                item.guid() == null || item.guid().isEmpty() ? null : item.guid(),
                importId,
                parent);
    }

    /** Whether an upload may be attached to the post: one the importing user may read that is no attachment. */
    private boolean mayHoldAttachment(PostId parent) {
        return find(parent).filter(post -> !post.type().equals(ATTACHMENT)).isPresent();
    }

    /**
     * Creates the post; empty when the posts module refuses it before writing anything, which is reported. A template
     * or template part is made unique among the templates of the theme its item names, not the active theme's.
     */
    private Optional<PostSnapshot> create(ImportContext context, Fields fields, WxrItem item) {
        PostChanges.Builder changes = PostChanges.builder()
                .type(fields.type())
                .status(fields.status())
                .title(fields.title())
                .content(fields.content())
                .excerpt(fields.excerpt())
                .slug(fields.slug())
                .password(fields.password())
                .commentStatus(fields.commentStatus())
                .pingStatus(fields.pingStatus())
                .author(fields.author())
                .menuOrder(fields.menuOrder());
        fields.date().ifPresent(changes::date);
        fields.gmt().ifPresent(changes::dateGmt);
        if (fields.guid() != null) {
            changes.guid(fields.guid());
        }
        fields.importId().ifPresent(changes::importId);
        fields.parent().ifPresent(changes::parent);
        templateTheme(context, item, Math.max(0, context.config().maxItemTerms()))
                .ifPresent(changes::templateTheme);
        try {
            return Optional.of(posts.create(changes.build()));
        } catch (PostException refused) {
            // once the save has written, the batch cannot go on: it is done again item by item
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
            failed(context, label(fields.type()), fields.title(), refused.getMessage());
        } catch (ForbiddenException refused) {
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
            failed(context, label(fields.type()), fields.title(), "The importing user may not create this post.");
        }
        return Optional.empty();
    }

    /**
     * The name of the item's first {@code wp_theme} term among the terms {@link #assign} reads (those that carry a
     * slug, up to {@code limit} of them): the theme the post will be given. The term is found as {@link #assign}
     * finds it, by its slug, so a term the site already has gives its own name, which may differ from the item's.
     */
    private Optional<String> templateTheme(ImportContext context, WxrItem item, int limit) {
        int read = 0;
        for (WxrItemTerm term : item.terms()) {
            if (term.nicename() == null) {
                continue;
            }
            if (read >= limit) {
                break;
            }
            read++;
            if (term.taxonomy().equals(THEME)) {
                return Optional.of(themeName(context, term.nicename(), text(term.name())));
            }
        }
        return Optional.empty();
    }

    /**
     * The name of the {@code wp_theme} term {@link #findOrCreate} would give for {@code slug}: the site's term with
     * that slug (or name), else the one an earlier import created for it, else a new one named {@code name}.
     */
    private String themeName(ImportContext context, String slug, String name) {
        if (slug.isEmpty()) {
            return name;
        }
        try {
            Optional<TermSnapshot> existing = terms.exists(THEME, slug, OptionalLong.empty());
            if (existing.isPresent()) {
                return existing.get().name();
            }
            Optional<ImportMapEntity> row =
                    map.find(context.site(), context.source(), ImportMap.Kind.TERM, TermEntries.slugKey(THEME, slug));
            if (row.isPresent()) {
                Optional<TermSnapshot> mapped = terms.find(TermId.of(row.get().newId), THEME);
                if (mapped.isPresent()) {
                    return mapped.get().name();
                }
            }
        } catch (TermException | ForbiddenException refused) {
            if (QuarkusTransaction.isRollbackOnly()) {
                throw refused;
            }
        }
        return name;
    }

    /** The alternative text among an attachment's meta rows: the first row's text. */
    private static Optional<String> altText(List<PostImports.MetaEntry> entries) {
        for (PostImports.MetaEntry entry : entries) {
            if (entry.key().equals(ALT_TEXT)) {
                return entry.value().isValueNode() ? Optional.of(entry.value().asText()) : Optional.empty();
            }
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

    /**
     * Sets the item's terms on the post, taxonomy by taxonomy, replacing what the post had there. A post that was
     * there before the import ({@code existed}) may lose terms that way: their counts are computed again at once,
     * since no row of the import leads the recount to them.
     */
    private void assign(
            ImportContext context, Batch batch, WxrItem item, PostSnapshot post, String title, boolean existed) {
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
                            "The " + label(post.type()) + " \u201c" + shown + "\u201d names " + (limit + leftOut)
                                    + " terms: the first " + limit + " are imported, the others are left out."));
            context.counts().skip(TERMS_LEFT_OUT, leftOut);
        }
        for (Map.Entry<String, List<TermRef>> assignment : byTaxonomy.entrySet()) {
            try {
                List<TermId> before = new ArrayList<>();
                if (existed) {
                    terms.postTerms(post.id(), assignment.getKey()).forEach(term -> before.add(term.id()));
                }
                before.removeAll(terms.setPostTerms(post.id(), assignment.getKey(), assignment.getValue(), false));
                if (!before.isEmpty()) {
                    counting.recount(context.site(), before);
                }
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
                                        + label(post.type()) + " \u201c" + shown + "\u201d could not be set."));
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

    /**
     * Writes the item's row; a row whose post is gone is pointed at the new one.
     *
     * @param data what the fix-ups need of an attachment (its old URLs and its new one), or null
     */
    private void record(
            ImportContext context,
            String key,
            Optional<ImportMapEntity> row,
            PostId post,
            boolean created,
            ObjectNode pending,
            JsonNode data) {
        JsonNode marks = pending.isEmpty() ? null : pending;
        if (row.isPresent()) {
            row.get().pending = marks;
            map.repoint(row.get(), post.value(), context.id(), created, data);
        } else {
            map.record(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.POST,
                    key,
                    post.value(),
                    context.id(),
                    created,
                    data,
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
        return siteUrl(links);
    }

    /** As {@link #siteUrl()}, for the fix-ups, which move the attachments' URLs the same way. */
    static String siteUrl(LinkBuilder links) {
        String admin = links.admin("");
        return admin.endsWith(ADMIN_PATH) ? admin.substring(0, admin.length() - ADMIN_PATH.length()) : links.siteUrl();
    }

    /**
     * The singular name of a post type, as WordPress's importer names an item's type: a type that gives none is
     * named by its name ({@code Media}), as WordPress fills that label; the key of an unknown type.
     */
    private String label(String type) {
        return types.find(type)
                .map(PostTypeDefinition::labels)
                .map(labels -> {
                    String singular = labels.get("singular_name");
                    return singular == null || singular.isEmpty() ? labels.get("name") : singular;
                })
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
                        "Failed to import " + label + " \u201c" + shown + "\u201d"
                                + (reason == null ? "" : ": " + reason)));
        context.counts().add(FAILED_COUNT);
    }

    private ImportProblem metaProblem(String type, String title, String key) {
        String shown = AuthorNames.shortened(key);
        return ImportProblem.about(
                META_FAILED,
                shown,
                "The meta value " + shown + " of the " + label(type) + " \u201c" + AuthorNames.shortened(title)
                        + "\u201d could not be stored and was left out.");
    }

    /** The line WordPress's importer prints for a term of an item that it could not create. */
    private static ImportProblem termProblem(String taxonomy, String name) {
        String shown = AuthorNames.shortened(name);
        return ImportProblem.about(
                TermStep.FAILED, shown, "Failed to import " + AuthorNames.shortened(taxonomy) + " " + shown);
    }

    /** {@code item} without its last comment: the one a break split. */
    private static WxrItem withoutLastComment(WxrItem item) {
        List<WxrComment> comments = item.comments();
        return comments.isEmpty()
                ? item
                : item.toBuilder()
                        .comments(comments.subList(0, comments.size() - 1))
                        .build();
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
