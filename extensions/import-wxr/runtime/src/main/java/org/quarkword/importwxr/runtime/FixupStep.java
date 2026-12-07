package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrReader;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The fix-ups phase: what an import can only do once every term and every post of the export is there.
 *
 * <ol>
 *   <li><b>Parents and featured images of posts.</b> A post whose map row names a parent it was still to get
 *       ({@code pending.parent}, the export's id) gets the post the import has for that id; a parent the import does
 *       not have leaves the post without one, as in WordPress. A parent that would close a loop (two items that name
 *       each other, or a longer ring) is not set and is reported: WordPress stores the loop. A row that names a
 *       featured image ({@code pending.thumbnail}) gets it the same way, whatever the type of the post it names, and
 *       keeps none when the import does not have that post.
 *   <li><b>Parents of terms.</b> A term whose map row names a parent ({@code pending.termParent}, the export's text)
 *       gets the term that text names now, looked up in the term's own taxonomy as WordPress's {@code term_exists}
 *       looks up text. A parent that would close a loop is not set and is reported; a text that names no term leaves
 *       the term at the top level.
 *   <li><b>Texts.</b> In the posts an import of this export created ({@code pending.text}), and in no other post,
 *       the URLs of the export's attachments point at their new files ({@link AttachmentUrlRemap}: content, excerpt
 *       and the {@code enclosure} meta), and the ids written into the content follow the ids the import gave
 *       ({@link BlockIdRemap}).
 * </ol>
 *
 * <p>A mark is cleared in the batch that follows it, whether its fix-up was made or could not be: so each is tried
 * once, also when the job is resumed, and marks an earlier import of the same export left behind (it failed or was
 * cancelled before its fix-ups) are followed by the next one. That holds for the texts too: a text is rewritten in
 * the batch that clears its mark, so never twice, which matters when an attachment's new URL is another attachment's
 * old one. A row whose marks this job followed becomes this job's row, so that the recount, which goes by the job's
 * rows, counts the terms of its post again: an attachment is counted under the parent it got here.
 *
 * <p>The attachment map is built once per run from the rows of the export's attachments, of this import and of
 * earlier ones: each attachment that has a new file under its original URL, its guid and the URL that answered after
 * redirects, and, when URLs are rewritten, under each of those as the base URL rewrite writes it. Every other
 * attachment URL of the export, of a row without a new file or of an item that has no row at all, only owns its
 * names, so that no other attachment's entry takes them. A new URL that cannot be written safely is reported.
 *
 * <p>The rewritten text is stored as it is, without the save filters: it is text a save has filtered, in which only
 * URLs of file-path characters and numbers were exchanged.
 *
 * <p>A batch that fails is done again row by row, and a row that fails on its own, twice, is reported and left as it
 * is; when row after row fails that way, the import stops.
 */
@ApplicationScoped
public class FixupStep implements ImportStep {

    private static final Logger LOG = Logger.getLogger(FixupStep.class);

    /** Counts: parents and featured images set, and posts whose texts changed. */
    static final String PARENTS_SET = "post_parents_set";

    static final String TERM_PARENTS_SET = "term_parents_set";

    static final String THUMBNAILS_SET = "featured_images_set";

    static final String REWRITTEN = "posts_rewritten";

    /**
     * The problems: a parent that would close a loop, a fix-up that was refused, a new URL that cannot be written, an
     * old URL that cannot be looked for.
     */
    static final String PARENT_LOOP = "post_parent_loop";

    static final String PARENT_FAILED = "post_parent_failed";

    static final String THUMBNAIL_FAILED = "post_thumbnail_failed";

    static final String TERM_PARENT_LOOP = "term_parent_loop";

    static final String TERM_PARENT_FAILED = TermStep.PARENT_FAILED;

    static final String URL_REFUSED = "attachment_url_refused";

    static final String URL_UNMATCHED = "attachment_url_unmatched";

    /** The field of a post row's pending fix-ups that says its texts are still to rewrite. */
    static final String PENDING_TEXT = "text";

    static final String REWRITE_FAILED = "post_rewrite_failed";

    /** The problem of a row whose fix-ups failed on their own, twice. */
    static final String FAILED = "fixup_failed";

    /** How many rows in a row may fail on their own before the import stops instead of leaving more as they are. */
    static final int MAX_FAILED_IN_A_ROW = 5;

    /** How many row ids are read at once; they are then handled in batches. */
    static final int CHUNK = 5_000;

    /** How many old ids, and how many parents, a run remembers. */
    static final int MAX_REMEMBERED = 100_000;

    /**
     * How many posts one check of a new parent may read on its way up the chain above that parent. The posts a run has
     * read before, and the links it set itself, are remembered and cost nothing, so this is no limit on how deep a
     * chain may be.
     */
    static final int MAX_CHAIN = 20_000;

    private static final String ENCLOSURE = "enclosure";

    @Inject
    ImportMap map;

    @Inject
    Posts posts;

    @Inject
    PostImports postImports;

    @Inject
    Terms terms;

    @Inject
    TermImports termImports;

    @Inject
    Taxonomies taxonomies;

    @Inject
    LinkBuilder links;

    @Override
    public ImportPhase phase() {
        return ImportPhase.FIXUPS;
    }

    /** Thrown when a check would read more than {@value #MAX_CHAIN} posts of a parent chain: nothing was written. */
    private static final class ChainTooLong extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ChainTooLong() {
            super("a parent chain is too long to follow", null, false, false);
        }
    }

    /** A row of the map: its id and the id of its object. */
    private record Row(long id, long object) {}

    /** Reads the next rows of a stage, inside a batch. */
    @FunctionalInterface
    private interface Rows {
        List<long[]> after(long row, int limit);
    }

    /** Does one row's fix-ups, inside a batch. */
    @FunctionalInterface
    private interface Fix {
        void row(Row row);
    }

    @Override
    public void run(ImportContext context) {
        Run run = new Run(context);
        boolean marked = !context.batch(
                        context.position(),
                        () -> map.pending(context.site(), context.source(), ImportMap.Kind.POST, 0, 1))
                .isEmpty();
        if (marked) {
            run.prepareTexts();
            run.stage(
                    "post",
                    (after, limit) -> map.pending(context.site(), context.source(), ImportMap.Kind.POST, after, limit),
                    run::postMarks);
            run.reportUrls();
        }
        run.stage(
                "term",
                (after, limit) -> map.pending(context.site(), context.source(), ImportMap.Kind.TERM, after, limit),
                run::termMarks);
    }

    /** One run of the phase: what it reads once and remembers while it goes. */
    private final class Run {

        private final ImportContext context;

        /** Per post, a post further up its parent chain; the top of a chain names itself. */
        private final Map<Long, Long> above = new HashMap<>();

        /** Posts whose chain was found too long to follow: asking again would read it all again. */
        private final Set<Long> endless = new HashSet<>();

        private Texts texts;

        Run(ImportContext context) {
            this.context = context;
        }

        /** Goes through the rows {@code rows} gives, in the order of their ids, a batch at a time. */
        void stage(String what, Rows rows, Fix fix) {
            int size = Math.max(1, context.config().batchSize());
            long after = 0;
            int failedInARow = 0;
            while (true) {
                long from = after;
                List<long[]> chunk = context.batch(context.position(), () -> rows.after(from, CHUNK));
                if (chunk.isEmpty()) {
                    return;
                }
                for (int i = 0; i < chunk.size(); i += size) {
                    List<long[]> batch = chunk.subList(i, Math.min(chunk.size(), i + size));
                    failedInARow = commit(what, batch, fix, failedInARow);
                }
                after = chunk.get(chunk.size() - 1)[0];
            }
        }

        /**
         * Does the rows as one batch; when it fails, each in a batch of its own. A row that fails alone is tried once
         * more, and one that fails again is reported and left as it is. When {@value #MAX_FAILED_IN_A_ROW} rows in a
         * row fail that way, the failure is not theirs but the server's, and it is thrown.
         *
         * @return how many rows at the end of these failed on their own, counting on from {@code failedInARow}
         */
        private int commit(String what, List<long[]> batch, Fix fix, int failedInARow) {
            try {
                context.batch(context.position(), () -> {
                    for (long[] row : batch) {
                        fix.row(new Row(row[0], row[1]));
                    }
                    return null;
                });
                return 0;
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException failure) {
                forgetChains();
                LOG.debugf(failure, "import %d: a batch of fix-ups failed and is done again row by row", (Object)
                        context.id().value());
            }
            int inARow = failedInARow;
            for (long[] row : batch) {
                try {
                    alone(row, fix);
                    inARow = 0;
                } catch (ImportStopped stopped) {
                    throw stopped;
                } catch (RuntimeException first) {
                    forgetChains();
                    try {
                        alone(row, fix);
                        inARow = 0;
                    } catch (ImportStopped stopped) {
                        throw stopped;
                    } catch (RuntimeException second) {
                        forgetChains();
                        if (++inARow >= MAX_FAILED_IN_A_ROW) {
                            throw second;
                        }
                        LOG.warnf(
                                "import %d: the fix-ups of the %s %d could not be made (%s)",
                                context.id().value(),
                                what,
                                row[1],
                                second.getClass().getName());
                        LOG.debugf(
                                second,
                                "import %s: the failure of the %s %s",
                                Long.toString(context.id().value()),
                                what,
                                Long.toString(row[1]));
                        context.batch(context.position(), () -> {
                            context.problems()
                                    .add(ImportProblem.about(
                                            FAILED,
                                            Long.toString(row[1]),
                                            "The fix-ups of the " + what + " " + row[1] + " could not be made."));
                            return null;
                        });
                    }
                }
            }
            return inARow;
        }

        private void alone(long[] row, Fix fix) {
            context.batch(context.position(), () -> {
                fix.row(new Row(row[0], row[1]));
                return null;
            });
        }

        // ---- parents and featured images of posts ----

        /**
         * Follows the marks of a post's row and clears them: its parent, its featured image, its texts. The row
         * becomes this job's.
         */
        void postMarks(Row at) {
            Optional<ImportMapEntity> row = map.row(context.site(), at.id());
            if (row.isEmpty() || row.get().pending == null || !row.get().pending.isObject()) {
                return;
            }
            ObjectNode left = row.get().pending.deepCopy();
            JsonNode parent = left.remove(ItemStep.PENDING_PARENT);
            JsonNode thumbnail = left.remove(ItemStep.PENDING_THUMBNAIL);
            JsonNode text = left.remove(PENDING_TEXT);
            if (parent == null && thumbnail == null && text == null) {
                return;
            }
            PostId post = PostId.of(row.get().newId);
            if (parent != null && parent.canConvertToLong()) {
                parent(post, parent.longValue());
            }
            if (thumbnail != null && thumbnail.canConvertToLong()) {
                thumbnail(post, thumbnail.longValue());
            }
            if (text != null) {
                texts(post);
            }
            forget();
            // read again: the reads above let go of every row
            map.row(context.site(), at.id()).ifPresent(again -> map.followed(again, left, context.id()));
        }

        /** Gives {@code post} the post the import has for the export's {@code oldParent}, unless that closes a loop. */
        private void parent(PostId post, long oldParent) {
            OptionalLong mapped = mappedPost(oldParent);
            if (mapped.isEmpty()) {
                return;
            }
            PostId parent = PostId.of(mapped.getAsLong());
            try {
                if (closesLoop(post.value(), parent.value())) {
                    String shown = title(post);
                    context.problems()
                            .add(ImportProblem.about(
                                    PARENT_LOOP,
                                    shown,
                                    "The parent of “" + shown + "” was not set: the post would be its own"
                                            + " ancestor."));
                    return;
                }
                boolean wasTop = Long.valueOf(post.value()).equals(above.get(post.value()));
                postImports.setParent(post, parent);
                if (wasTop) {
                    above.put(post.value(), parent.value());
                } else {
                    // the post had a parent and left that chain: what is remembered of the posts below it is stale
                    forgetChains();
                }
                context.counts().add(PARENTS_SET);
            } catch (PostException gone) {
                // the post or its parent is no longer there: nothing to set
                rethrowWhenWritten(gone);
            } catch (ChainTooLong tooLong) {
                context.problems()
                        .add(ImportProblem.about(
                                PARENT_FAILED,
                                Long.toString(post.value()),
                                "The parent of the post " + post.value() + " was not set: to see whether it would"
                                        + " be its own ancestor, more than " + MAX_CHAIN + " posts above it would"
                                        + " have to be read."));
            } catch (ForbiddenException unreadable) {
                rethrowWhenWritten(unreadable);
                context.problems()
                        .add(ImportProblem.about(
                                PARENT_FAILED,
                                Long.toString(post.value()),
                                "The parent of the post " + post.value() + " was not set: the importing user may"
                                        + " not read the posts above it."));
            }
        }

        /**
         * Whether {@code parent} as the parent of {@code post} would make the post its own ancestor. A post that has
         * no parent yet, as every marked post, is above {@code parent} exactly when it is the top of its chain, which
         * is remembered; for any other post the chain is walked.
         *
         * @throws PostException when one of the two is gone
         * @throws ForbiddenException when the importing user may not read a post of the chain
         * @throws ChainTooLong when more than {@value #MAX_CHAIN} posts had to be read on the way up
         */
        private boolean closesLoop(long post, long parent) {
            if (post == parent) {
                return true;
            }
            if (storedParent(post).isEmpty()) {
                above.put(post, post);
                return top(parent) == post;
            }
            Set<Long> seen = new HashSet<>();
            long current = parent;
            while (seen.add(current)) {
                if (current == post) {
                    return true;
                }
                if (seen.size() > MAX_CHAIN) {
                    throw new ChainTooLong();
                }
                OptionalLong next = storedParent(current);
                if (next.isEmpty()) {
                    return false;
                }
                current = next.getAsLong();
            }
            // a ring further up that the post is not part of
            return false;
        }

        /** The top of the parent chain of {@code post}; of a chain that is a ring, one of its posts. */
        private long top(long post) {
            if (above.size() > MAX_REMEMBERED || endless.size() > MAX_REMEMBERED) {
                forgetChains();
            }
            List<Long> path = new ArrayList<>();
            Set<Long> walked = new HashSet<>();
            long current = post;
            int read = 0;
            while (true) {
                Long known = above.get(current);
                if (known == null) {
                    if (endless.contains(current) || ++read > MAX_CHAIN) {
                        endless.addAll(path);
                        endless.add(current);
                        throw new ChainTooLong();
                    }
                    OptionalLong parent = storedParent(current);
                    known = parent.isPresent() && !walked.contains(parent.getAsLong()) ? parent.getAsLong() : current;
                }
                if (known == current || !walked.add(current)) {
                    break;
                }
                path.add(current);
                current = known;
            }
            for (Long below : path) {
                above.put(below, current);
            }
            above.put(current, current);
            return current;
        }

        private void forgetChains() {
            above.clear();
            endless.clear();
        }

        /**
         * The parent the post has now; empty for a post without one.
         *
         * @throws PostException when the post is gone
         * @throws ForbiddenException when the importing user may not read it
         */
        private OptionalLong storedParent(long post) {
            Optional<PostSnapshot> found = posts.find(PostId.of(post));
            forget();
            if (found.isEmpty()) {
                throw PostException.invalidPost(PostId.of(post));
            }
            Optional<PostId> parent = found.get().parent();
            return parent.isPresent() ? OptionalLong.of(parent.get().value()) : OptionalLong.empty();
        }

        /** Gives {@code post} the featured image the import has for the export's {@code oldImage}. */
        private void thumbnail(PostId post, long oldImage) {
            OptionalLong mapped = mappedPost(oldImage);
            if (mapped.isEmpty()) {
                return;
            }
            try {
                if (posts.find(PostId.of(mapped.getAsLong())).isEmpty()) {
                    return;
                }
            } catch (ForbiddenException unreadable) {
                // a post the importing user may not read is there all the same
                rethrowWhenWritten(unreadable);
            }
            try {
                postImports.replaceMeta(post, MetaRules.THUMBNAIL, List.of(MetaRules.number(mapped.getAsLong())));
                context.counts().add(THUMBNAILS_SET);
            } catch (PostException gone) {
                rethrowWhenWritten(gone);
            } catch (IllegalArgumentException refused) {
                rethrowWhenWritten(refused);
                context.problems()
                        .add(ImportProblem.about(
                                THUMBNAIL_FAILED,
                                Long.toString(post.value()),
                                "The featured image of the post " + post.value() + " could not be set."));
            }
        }

        /** The title of a post for a problem, cut; its id when it cannot be read. */
        private String title(PostId post) {
            try {
                Optional<PostSnapshot> found = posts.find(post);
                forget();
                if (found.isPresent() && !found.get().title().isEmpty()) {
                    return AuthorNames.shortened(found.get().title());
                }
            } catch (ForbiddenException unreadable) {
                rethrowWhenWritten(unreadable);
            }
            return Long.toString(post.value());
        }

        // ---- parents of terms ----

        /** Follows the mark of a term's row and clears it. */
        void termMarks(Row at) {
            Optional<ImportMapEntity> row = map.row(context.site(), at.id());
            if (row.isEmpty() || row.get().pending == null || !row.get().pending.isObject()) {
                return;
            }
            ObjectNode left = row.get().pending.deepCopy();
            JsonNode parent = left.remove(TermStep.PENDING_PARENT);
            if (parent == null) {
                return;
            }
            if (parent.isTextual()) {
                termParent(TermId.of(row.get().newId), parent.textValue());
            }
            map.followed(row.get(), left, context.id());
        }

        /** Gives the term the parent {@code text} names in the term's own taxonomy, unless that closes a loop. */
        private void termParent(TermId term, String text) {
            String shown = AuthorNames.shortened(text);
            try {
                Optional<TermSnapshot> found = terms.find(term);
                if (found.isEmpty()) {
                    return;
                }
                Optional<TermSnapshot> parent = terms.exists(found.get().taxonomy(), text, OptionalLong.empty());
                if (parent.isEmpty()) {
                    return;
                }
                String name = AuthorNames.shortened(found.get().name());
                String taxonomy = AuthorNames.shortened(found.get().taxonomy());
                if (parent.get().id().equals(term)) {
                    context.problems().add(termLoop(name, taxonomy, shown));
                    return;
                }
                try {
                    termImports.setParent(term, parent.get().id());
                    context.counts().add(TERM_PARENTS_SET);
                } catch (TermException refused) {
                    rethrowWhenWritten(refused);
                    if (refused.code().equals(TERM_PARENT_LOOP)) {
                        context.problems().add(termLoop(name, taxonomy, shown));
                    } else {
                        context.problems()
                                .add(ImportProblem.about(
                                        TERM_PARENT_FAILED,
                                        name,
                                        "The parent " + shown + " of the " + taxonomy + " term " + name
                                                + " could not be set: " + refused.getMessage()));
                    }
                }
            } catch (TermException | ForbiddenException refused) {
                rethrowWhenWritten(refused);
                context.problems()
                        .add(ImportProblem.about(
                                TERM_PARENT_FAILED,
                                Long.toString(term.value()),
                                "The parent " + shown + " of the term " + term.value() + " could not be set."));
            }
        }

        private ImportProblem termLoop(String name, String taxonomy, String parent) {
            return ImportProblem.about(
                    TERM_PARENT_LOOP,
                    name,
                    "The parent " + parent + " of the " + taxonomy + " term " + name
                            + " was not set: the term would be its own ancestor.");
        }

        // ---- texts ----

        /**
         * Builds what the texts are rewritten with. The rows are read in batches; the export is read outside any
         * transaction, however long that takes.
         */
        void prepareTexts() {
            long start = context.position();
            String source = context.source();
            String siteUrl = context.options().rewriteUrls() && !source.isEmpty()
                    ? context.batch(start, () -> ItemStep.siteUrl(links))
                    : null;
            List<AttachmentUrlRemap.Entry> entries = new ArrayList<>();
            List<String> owners = new ArrayList<>();
            Set<String> known = new HashSet<>();
            long[] after = {0};
            while (true) {
                boolean more = context.batch(start, () -> {
                    List<ImportMapEntity> rows = map.withData(context.site(), source, after[0], CHUNK);
                    for (ImportMapEntity row : rows) {
                        JsonNode url = row.data.path(Attachments.URL);
                        String target = url.isTextual() && !url.textValue().isEmpty() ? url.textValue() : null;
                        for (JsonNode old : row.data.path(Attachments.URLS)) {
                            if (!old.isTextual()) {
                                continue;
                            }
                            for (String form : forms(old.textValue(), source, siteUrl)) {
                                known.add(form);
                                if (target == null) {
                                    owners.add(form);
                                } else {
                                    entries.add(new AttachmentUrlRemap.Entry(form, target));
                                }
                            }
                        }
                        after[0] = row.id;
                    }
                    return !rows.isEmpty();
                });
                if (!more) {
                    break;
                }
            }
            AttachmentUrlRemap remap = null;
            if (!entries.isEmpty()) {
                // the attachments of the export that have no row at all: left out, refused or failed
                try (WxrReader reader = context.openReader()) {
                    while (reader.hasNext()) {
                        if (reader.next() instanceof WxrItem read
                                && (!reader.cutOff() || reader.cutAfterRows())
                                && ItemStep.ATTACHMENT.equals(
                                        InvalidBytes.of(read).item().postType())) {
                            WxrItem item = InvalidBytes.of(read).item();
                            String fetched = Attachments.remoteUrl(item, source);
                            for (String old : Attachments.oldUrls(fetched, item.guid(), null)) {
                                for (String form : forms(old, source, siteUrl)) {
                                    if (known.add(form)) {
                                        owners.add(form);
                                    }
                                }
                            }
                        }
                    }
                }
                remap = AttachmentUrlRemap.of(entries, owners);
            }
            texts = new Texts(context, remap);
        }

        /** An old URL as content may hold it: as written, and as the base URL rewrite wrote it. */
        private List<String> forms(String url, String source, String siteUrl) {
            if (siteUrl == null) {
                return List.of(url);
            }
            String moved = BaseUrlRewriter.rewriteUrl(url, source, siteUrl);
            return moved.equals(url) ? List.of(url) : List.of(url, moved);
        }

        /**
         * Reports, once the texts are done, the attachments whose links could not be followed: a new URL the map could
         * not write, and an old URL it could not look for. One problem per attachment and reason.
         */
        void reportUrls() {
            if (texts.remap == null
                    || (texts.remap.refused().isEmpty()
                            && texts.remap.unmatched().isEmpty())) {
                return;
            }
            context.batch(context.position(), () -> {
                Set<String> reported = new HashSet<>();
                for (AttachmentUrlRemap.Entry refused : texts.remap.refused()) {
                    if (reported.add(refused.newUrl())) {
                        String shown = AuthorNames.shortened(refused.newUrl());
                        context.problems()
                                .add(ImportProblem.about(
                                        URL_REFUSED,
                                        shown,
                                        "The address " + shown + " of an imported file cannot be written into"
                                                + " posts: links to " + AuthorNames.shortened(refused.oldUrl())
                                                + " stay as they are."));
                    }
                }
                Set<String> unmatched = new HashSet<>();
                for (AttachmentUrlRemap.Entry entry : texts.remap.unmatched()) {
                    if (unmatched.add(entry.newUrl())) {
                        String shown = AuthorNames.shortened(entry.oldUrl());
                        context.problems()
                                .add(ImportProblem.about(
                                        URL_UNMATCHED,
                                        shown,
                                        "The address " + shown + " of an attachment holds a character no link is"
                                                + " followed through: links to it stay as they are."));
                    }
                }
                return null;
            });
        }

        /** Rewrites the texts of a post an import of the export created. */
        private void texts(PostId id) {
            Optional<PostSnapshot> found;
            try {
                found = posts.find(id);
            } catch (ForbiddenException unreadable) {
                rethrowWhenWritten(unreadable);
                context.problems()
                        .add(ImportProblem.about(
                                REWRITE_FAILED,
                                Long.toString(id.value()),
                                "The links and ids in the post " + id.value() + " were not followed: the importing"
                                        + " user may not read it."));
                return;
            }
            if (found.isEmpty()) {
                return;
            }
            PostSnapshot post = found.get();
            String content;
            String excerpt;
            List<JsonNode> enclosures = post.meta(ENCLOSURE);
            List<JsonNode> remapped = new ArrayList<>(enclosures.size());
            try {
                content = BlockIdRemap.remap(texts.urls(post.content()), texts);
                excerpt = texts.urls(post.excerpt());
                for (JsonNode enclosure : enclosures) {
                    remapped.add(
                            enclosure.isTextual() ? TextNode.valueOf(texts.urls(enclosure.textValue())) : enclosure);
                }
            } catch (RuntimeException failure) {
                // nothing is written yet: the post keeps its texts
                LOG.warnf(
                        failure,
                        "import %d: the texts of the post %d could not be rewritten",
                        context.id().value(),
                        id.value());
                context.problems()
                        .add(ImportProblem.about(
                                REWRITE_FAILED,
                                AuthorNames.shortened(post.title()),
                                "The links and ids in “" + AuthorNames.shortened(post.title())
                                        + "” could not be followed; the post keeps its text."));
                forget();
                return;
            }
            boolean changed = false;
            try {
                if (!content.equals(post.content()) || !excerpt.equals(post.excerpt())) {
                    postImports.replaceText(id, content, excerpt);
                    changed = true;
                }
                if (!remapped.equals(enclosures)) {
                    postImports.replaceMeta(id, ENCLOSURE, remapped);
                    changed = true;
                }
            } catch (PostException gone) {
                // deleted since it was read
                rethrowWhenWritten(gone);
            }
            if (changed) {
                context.counts().add(REWRITTEN);
            }
            forget();
        }

        // ---- shared ----

        /** The post the import has for the export's post {@code oldId}. */
        private OptionalLong mappedPost(long oldId) {
            if (oldId <= 0) {
                return OptionalLong.empty();
            }
            return map.newId(context.site(), context.source(), ImportMap.Kind.POST, Long.toString(oldId));
        }

        /**
         * Writes what is pending and lets go of every row read so far: a batch then holds one post at a time, however
         * large its posts are.
         */
        private void forget() {
            EntityManager entities = map.getEntityManager();
            entities.flush();
            entities.clear();
        }
    }

    /** A refusal that came after a write leaves a transaction that can only roll back: the batch is done again. */
    private static void rethrowWhenWritten(RuntimeException refused) {
        if (QuarkusTransaction.isRollbackOnly()) {
            throw refused;
        }
    }

    /**
     * What the texts of a run are rewritten with: the attachment map, built before the first text, and the ids the
     * import gave, looked up when a text names one and remembered.
     */
    private final class Texts implements IdMapping {

        private final ImportContext context;

        /** Null when no attachment of the export has a new file. */
        private final AttachmentUrlRemap remap;

        private final Map<Long, OptionalLong> postIds = remembered();

        private final Map<Long, OptionalLong> termIds = remembered();

        Texts(ImportContext context, AttachmentUrlRemap remap) {
            this.context = context;
            this.remap = remap;
        }

        String urls(String text) {
            return remap == null ? text : remap.remap(text);
        }

        @Override
        public OptionalLong post(long oldId) {
            if (oldId <= 0) {
                return OptionalLong.empty();
            }
            OptionalLong known = postIds.get(oldId);
            if (known == null) {
                known = map.newId(context.site(), context.source(), ImportMap.Kind.POST, Long.toString(oldId));
                postIds.put(oldId, known);
            }
            return known;
        }

        /**
         * The term the import has for the export's term {@code oldId}. A term's row is known by its taxonomy and its
         * old id, and a text names only the id: when terms of two taxonomies have that id in the export, as terms
         * that old versions of WordPress shared between taxonomies do, the id is left as it is.
         */
        @Override
        public OptionalLong term(long oldId) {
            if (oldId <= 0) {
                return OptionalLong.empty();
            }
            OptionalLong known = termIds.get(oldId);
            if (known == null) {
                Set<Long> found = new HashSet<>();
                for (TaxonomyDefinition taxonomy : taxonomies.all()) {
                    map.newId(context.site(), context.source(), ImportMap.Kind.TERM, taxonomy.key() + ":" + oldId)
                            .ifPresent(found::add);
                }
                known = found.size() == 1 ? OptionalLong.of(found.iterator().next()) : OptionalLong.empty();
                termIds.put(oldId, known);
            }
            return known;
        }

        private static Map<Long, OptionalLong> remembered() {
            return new LinkedHashMap<>(256, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, OptionalLong> eldest) {
                    return size() > MAX_REMEMBERED;
                }
            };
        }
    }
}
