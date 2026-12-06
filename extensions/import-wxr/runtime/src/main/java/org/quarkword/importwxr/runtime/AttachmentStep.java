package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Predicate;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.media.Media;
import org.quarkword.media.MediaException;
import org.quarkword.media.MediaFeature;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Processing;
import org.quarkword.media.Upload;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * The attachments of an export, each handled where it stands among the items.
 *
 * <p><b>The URL.</b> An attachment is fetched from its {@code attachment_url}, else from its guid, as WordPress's
 * importer fetches it; a URL that is a path ({@code /wp-content/…}) is read under the export's base site URL.
 *
 * <p><b>The file.</b> Files are fetched before the batch that stores them, several at once, outside any transaction
 * ({@link AttachmentFetcher}), and only for items that will become new posts. A batch then stores one file: it goes
 * through the media library's upload, so its name is cleaned and made unique, its type is checked against its name
 * and its content, and the attachment post and the media row are written in the batch's transaction. An HTML or
 * script file is never stored, whoever imports. The post gets the item's title, texts, dates, slug, statuses and
 * author, its id when ids are kept and it is free, and the alternative text of its meta. Nothing embedded in the file
 * becomes its title, its description or its alternative text. What an upload does not take (a menu order, a
 * password, an empty title) is set right after it, by a save of the post in the same batch.
 *
 * <p><b>A host that does not answer.</b> When as many downloads in a row as the configuration allows could not
 * connect to a host, or got no answer in time, no further download from that host is tried in this run: each fails at
 * once, with its reason. An answer of any kind, a 404 too, shows the host is there.
 *
 * <p><b>The folder.</b> The file goes to the year and month folder of the item's {@code _wp_attached_file} when that
 * starts with four digits, a slash and a month from 01 to 12, else to the folder of the post's date.
 *
 * <p><b>Without a file.</b> When files are not fetched, when a download fails and when the media library refuses the
 * file, nothing is stored here: the items phase then creates the attachment post alone and records why.
 *
 * <p><b>After a crash.</b> Before the file is written, its storage key is noted in the job with the file's size and
 * SHA-256, in a transaction of its own; the batch's checkpoint clears the note. The upload keeps its file when its
 * transaction rolls back, and the step removes it itself: after a batch that failed, at the start of a run that
 * finds a note, and when a job ends without finishing. Each removal is made only while the job is this worker's, and
 * only of a file that no media row names and that holds the noted bytes ({@code Media.removeUnreferenced}). So a
 * worker that lost its job removes nothing, another upload's file under the same name is never touched, and the
 * store that is done again finds the name free. Generated sizes are made after the batch has committed, so a store
 * that never committed has left none; a run that follows a crash makes the sizes of the images its last batch stored.
 */
@ApplicationScoped
public class AttachmentStep implements Attachments, ImportAbortHook {

    private static final Logger LOG = Logger.getLogger(AttachmentStep.class);

    /** The problem of an image whose generated sizes could not be made. */
    static final String SIZES_FAILED = "attachment_sizes_failed";

    /** The fields of a row's data: the old URLs, which of them answered after redirects, and the new file's URL. */
    static final String URLS = "urls";

    static final String REDIRECT = "redirect";

    static final String URL = "url";

    /** The reason of an attachment whose file was not fetched before its batch. */
    static final String NOT_FETCHED = "Request failed due to an error: The file was not fetched. (http_request_failed)";

    /** The problem of an attachment whose menu order, password or empty title the posts module did not take. */
    static final String FIELDS_REFUSED = "attachment_fields_refused";

    private static final String ATTACHED_FILE = "_wp_attached_file";

    /** The extensions of the types an import never stores: markup and scripts a browser would run. */
    private static final List<String> NEVER_STORED = List.of(".htm", ".html", ".js");

    @Inject
    Media media;

    @Inject
    AttachmentFetcher fetcher;

    @Inject
    SiteContext site;

    @Inject
    Posts posts;

    @Inject
    ImportMap map;

    @Inject
    ImportJobs jobs;

    @Inject
    QuarkWordClock clock;

    @Inject
    PostImports postImports;

    @Override
    public Session open(ImportContext context) {
        Optional<Note> crashed = context.pendingStorageKey().flatMap(Note::parse);
        if (crashed.isPresent() || context.position() > 0) {
            // outside a batch, and only while the job is this worker's
            context.outside(() -> {
                crashed.ifPresent(this::remove);
                if (context.position() > 0) {
                    processLeftPending(context);
                }
                return null;
            });
        }
        return new Run(context);
    }

    @Override
    public void aborted(AbortContext context) {
        Optional<Note> noted = jobs.inOwnTransaction(
                        () -> jobs.byId(context.id()).map(job -> job.pendingStorageKey))
                .flatMap(Note::parse);
        if (noted.isPresent()) {
            // refused when another worker took the job over
            context.asSystem(() -> {
                remove(noted.get());
                return null;
            });
        }
    }

    /**
     * What the job notes before a file is written: the storage key, and the size and SHA-256 of the file that goes
     * there. Written as {@code <size>:<sha256>:<key>}.
     */
    record Note(String key, long size, String sha256) {

        String text() {
            return size + ":" + sha256 + ":" + key;
        }

        /** The note a job holds; empty for a text that is none. */
        static Optional<Note> parse(String text) {
            int first = text.indexOf(':');
            int second = first < 0 ? -1 : text.indexOf(':', first + 1);
            if (first <= 0 || first > 19 || second != first + 65 || second == text.length() - 1) {
                return Optional.empty();
            }
            for (int i = 0; i < first; i++) {
                if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                    return Optional.empty();
                }
            }
            try {
                return Optional.of(new Note(
                        text.substring(second + 1),
                        Long.parseLong(text.substring(0, first)),
                        text.substring(first + 1, second)));
            } catch (NumberFormatException tooLarge) {
                return Optional.empty();
            }
        }
    }

    /**
     * Removes the noted file when it is the file of a store that never committed: one no media row of the site names,
     * holding the noted bytes. Call it bound to the site, and only while the job is this worker's.
     */
    private void remove(Note note) {
        try {
            if (enabled() && media.removeUnreferenced(note.key(), note.size(), note.sha256())) {
                LOG.infof("the file %s, stored by an import batch that did not commit, was removed", note.key());
            }
        } catch (RuntimeException failure) {
            LOG.warnf(failure, "the file %s of an import batch that did not commit could not be removed", note.key());
        }
    }

    /**
     * Makes the generated sizes of the attachments among the job's last rows that are still to be processed: those of
     * a batch that committed right before the job stopped. Only where the caller of a store makes them; where the
     * media library makes them in the background, it takes them up itself.
     */
    private void processLeftPending(ImportContext context) {
        if (!enabled() || media.backgroundProcessing()) {
            return;
        }
        List<Long> last = QuarkusTransaction.requiringNew()
                .call(
                        () -> map
                                .recent(
                                        context.site(),
                                        context.id(),
                                        ImportMap.Kind.POST,
                                        context.config().batchSize())
                                .stream()
                                .map(row -> row.newId)
                                .toList());
        for (int i = last.size() - 1; i >= 0; i--) {
            PostId post = PostId.of(last.get(i));
            Optional<MediaSnapshot> stored = media.read(post);
            if (stored.isPresent() && stored.get().processing() == Processing.PENDING) {
                process(context, post, stored.get().post().title());
            }
        }
    }

    private void process(ImportContext context, PostId post, String title) {
        try {
            media.process(post);
        } catch (RuntimeException failure) {
            LOG.warnf(
                    failure,
                    "import %d: the sizes of attachment %d could not be made",
                    (Object) context.id().value(),
                    post.value());
            String shown = AuthorNames.shortened(title);
            context.problems()
                    .add(ImportProblem.about(
                            SIZES_FAILED, shown, "The image sizes of Media “" + shown + "” could not be made."));
        }
    }

    private boolean enabled() {
        return site.features().isEnabled(MediaFeature.KEY);
    }

    /** The attachments of one run of the items phase. */
    private final class Run implements Session {

        private final ImportContext context;

        private Boolean available;

        /** The downloads of the items the last fetch covered. */
        private final Map<WxrItem, AttachmentFetcher.Download> downloads = new IdentityHashMap<>();

        /** The files the last fetch made, downloaded into or not. */
        private final List<Path> files = new ArrayList<>();

        /** The items whose file was given up, with the reason. */
        private final Map<WxrItem, String> givenUp = new IdentityHashMap<>();

        /** The images the running batch stored, with their titles. */
        private final List<Map.Entry<PostId, String>> stored = new ArrayList<>();

        /** What the running batch noted before it wrote its file; null while it wrote none. */
        private Note noted;

        /** Per host, how many downloads in a row got no connection or no answer in time. */
        private final Map<String, Integer> unreachable = new HashMap<>();

        Run(ImportContext context) {
            this.context = context;
        }

        @Override
        public boolean available() {
            if (available == null) {
                available = enabled();
            }
            return available;
        }

        @Override
        public int fetch(List<WxrItem> items, Predicate<WxrItem> wanted) {
            if (!context.options().fetchAttachments()) {
                return items.size();
            }
            return context.outside(() -> fetchOutside(items, wanted));
        }

        /** A download to make: the item, its URL, the host it names and the file to fill. */
        private record Wanted(WxrItem item, String url, Optional<String> host, Path file) {}

        /** Whether as many downloads in a row as allowed got nothing from the host: no more are tried. */
        private boolean givenUp(Optional<String> host) {
            int limit = context.config().fetch().hostFailureLimit();
            return limit > 0 && host.isPresent() && unreachable.getOrDefault(host.get(), 0) >= limit;
        }

        private AttachmentFetcher.Download notTried(String url) {
            return AttachmentFetcher.Download.unreachable(
                    url,
                    "Request failed due to an error: The host did not answer the last "
                            + context.config().fetch().hostFailureLimit()
                            + " downloads; this one was not tried. (http_request_failed)");
        }

        private int fetchOutside(List<WxrItem> items, Predicate<WxrItem> wanted) throws IOException {
            int parallelism = Math.max(1, context.config().fetch().parallelism());
            List<Wanted> wave = new ArrayList<>(parallelism);
            // which items want a file, and the largest file taken: read in one transaction, before any download
            long[] cap = new long[1];
            int covered = QuarkusTransaction.requiringNew().call(() -> {
                if (!available()) {
                    return items.size();
                }
                cap[0] = cap();
                int index = 0;
                while (index < items.size() && wave.size() < parallelism) {
                    WxrItem item = items.get(index++);
                    if (ItemStep.ATTACHMENT.equals(item.postType()) && wanted.test(item)) {
                        String url = remoteUrl(item, context.source());
                        Optional<String> host = AttachmentFetcher.hostOf(url);
                        if (givenUp(host)) {
                            downloads.put(item, notTried(url));
                            continue;
                        }
                        Path file = media.spool(InputStream.nullInputStream());
                        files.add(file);
                        wave.add(new Wanted(item, url, host, file));
                    }
                }
                return index;
            });
            if (wave.isEmpty()) {
                return covered;
            }
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                List<Future<AttachmentFetcher.Download>> running = new ArrayList<>(wave.size());
                for (Wanted one : wave) {
                    running.add(executor.submit(() -> fetcher.fetch(one.url(), one.file(), cap[0])));
                }
                for (int i = 0; i < wave.size(); i++) {
                    AttachmentFetcher.Download download = await(running.get(i));
                    downloads.put(wave.get(i).item(), download);
                    Optional<String> host = wave.get(i).host();
                    if (host.isPresent()) {
                        if (download.unreachable()) {
                            unreachable.merge(host.get(), 1, Integer::sum);
                        } else if (download.answered()) {
                            unreachable.remove(host.get());
                        }
                    }
                }
            }
            return covered;
        }

        private AttachmentFetcher.Download await(Future<AttachmentFetcher.Download> download) {
            boolean interrupted = false;
            try {
                while (true) {
                    try {
                        return download.get();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    } catch (ExecutionException e) {
                        if (e.getCause() instanceof Error error) {
                            throw error;
                        }
                        throw new IllegalStateException(e.getCause());
                    }
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        /** The largest file fetched: the configured size, else what the media library takes as an upload. */
        private long cap() {
            return context.config()
                    .fetch()
                    .maxSize()
                    .map(size -> size.asLongValue())
                    .orElseGet(media::maxUploadSize);
        }

        @Override
        public boolean bringsFile(WxrItem item) {
            AttachmentFetcher.Download download = downloads.get(item);
            return download != null && download.file() != null && !givenUp.containsKey(item);
        }

        @Override
        public ObjectNode known(WxrItem item) {
            return data(remoteUrl(item, context.source()), item.guid(), null);
        }

        @Override
        public Outcome store(WxrItem item, Draft draft) {
            String url = remoteUrl(item, context.source());
            if (!context.options().fetchAttachments()) {
                return new Outcome(Optional.empty(), data(url, item.guid(), null), Optional.empty());
            }
            String reason = givenUp.get(item);
            if (reason != null) {
                return new Outcome(Optional.empty(), data(url, item.guid(), null), Optional.of(reason));
            }
            AttachmentFetcher.Download download = downloads.get(item);
            if (download == null) {
                // an item no fetch covered: one the import held for known when the fetch asked. Nothing is fetched
                // inside a batch's transaction.
                return new Outcome(Optional.empty(), data(url, item.guid(), null), Optional.of(NOT_FETCHED));
            }
            if (download.failure() != null) {
                return new Outcome(Optional.empty(), data(url, item.guid(), null), Optional.of(download.failure()));
            }
            ObjectNode data = data(url, item.guid(), download.finalUrl());
            if (neverStored(download.name())) {
                return new Outcome(Optional.empty(), data, Optional.of(MediaException.TYPE_NOT_ALLOWED));
            }
            long size = download.size();
            String sha256 = download.sha256();
            Upload.Builder upload = Upload.builder(download.name(), download.file())
                    .sideloaded()
                    .imageTypeCheck(false)
                    .title(draft.title())
                    .caption(draft.excerpt())
                    .description(draft.content())
                    .altText(draft.altText().orElse(""))
                    .author(draft.author())
                    .folder(folder(
                            item.postMeta(),
                            draft.date(),
                            YearMonth.from(clock.now().atZone(site.zone()))))
                    // the file stays when the batch rolls back: a worker that lost the job must remove nothing
                    .keepFileOnRollback()
                    // noted before the file is written: a batch that does not commit leaves the name to clean up
                    .beforeWrite(key -> note(new Note(key, size, sha256)));
            if (!draft.status().isEmpty()) {
                upload.status(draft.status());
            }
            if (!draft.slug().isEmpty()) {
                upload.slug(draft.slug());
            }
            if (!draft.commentStatus().isEmpty()) {
                upload.commentStatus(draft.commentStatus());
            }
            if (!draft.pingStatus().isEmpty()) {
                upload.pingStatus(draft.pingStatus());
            }
            draft.date().ifPresent(upload::date);
            draft.dateGmt().ifPresent(upload::dateGmt);
            draft.importId().ifPresent(upload::importId);
            draft.parent().ifPresent(upload::parent);
            PostSnapshot post;
            try {
                post = media.store(upload.build()).post();
                post = withFields(post, draft);
            } catch (RuntimeException refused) {
                boolean refusal = refused instanceof IllegalArgumentException || refused instanceof ForbiddenException;
                if (!refusal) {
                    throw refused;
                }
                if (QuarkusTransaction.isRollbackOnly()) {
                    // once the store has written, the batch cannot go on: it is done again item by item, and this
                    // item without its file
                    throw new StoreRefused(item, refused);
                }
                String why = refused instanceof ForbiddenException
                        ? "The importing user may not upload this file."
                        : refused.getMessage();
                return new Outcome(Optional.empty(), data, Optional.of(why));
            }
            stored.add(Map.entry(post.id(), post.title()));
            String guid = post.guid();
            if (guid.length() <= AttachmentFetcher.MAX_URL) {
                data.put(URL, guid);
            }
            return new Outcome(Optional.of(post), data, Optional.empty());
        }

        /** Notes the file about to be written, in the job, and for the clean-up of this batch should it fail. */
        private void note(Note note) {
            context.pendingStorageKey(note.text());
            noted = note;
        }

        /**
         * Gives the stored attachment what an upload does not take from the item: an empty description (an upload
         * puts the caption embedded in its file there), and, by a save of the post, a menu order, a password, and a
         * title that is empty as PHP sees it (an upload titles such a post after its file). The save follows every
         * rule of a save, so it moves the post's modification date. What the posts module refuses before it writes
         * is reported, and the attachment stays as the upload made it.
         */
        private PostSnapshot withFields(PostSnapshot post, Draft draft) {
            PostSnapshot saved = post;
            boolean title = phpEmpty(draft.title()) && !post.title().equals(draft.title());
            if (title || draft.menuOrder() != 0 || !draft.password().isEmpty()) {
                PostChanges.Builder changes = PostChanges.builder();
                if (title) {
                    // the slug an upload made from the file's name goes too: the item's, or the one a save makes
                    changes.title(draft.title()).slug(draft.slug());
                }
                if (draft.menuOrder() != 0) {
                    changes.menuOrder(draft.menuOrder());
                }
                if (!draft.password().isEmpty()) {
                    changes.password(draft.password());
                }
                try {
                    saved = posts.update(post.id(), changes.build());
                } catch (PostException | ForbiddenException refused) {
                    if (QuarkusTransaction.isRollbackOnly()) {
                        throw refused;
                    }
                    String shown = AuthorNames.shortened(post.title());
                    context.problems()
                            .add(ImportProblem.about(
                                    FIELDS_REFUSED,
                                    shown,
                                    "The menu order, password or title of Media “" + shown + "” could not be set"
                                            + (refused instanceof PostException ? ": " + refused.getMessage() : ".")));
                }
            }
            if (phpEmpty(draft.content()) && !saved.content().equals(draft.content())) {
                // WordPress's importer stores the item's description as it is, empty too
                postImports.replaceText(saved.id(), draft.content(), saved.excerpt());
            }
            return saved;
        }

        @Override
        public void committed() {
            // the checkpoint cleared the job's note with the commit
            noted = null;
            if (stored.isEmpty()) {
                return;
            }
            List<Map.Entry<PostId, String>> images = List.copyOf(stored);
            stored.clear();
            try {
                context.outside(() -> {
                    // where sizes are made in the background, the media library has taken the images up itself
                    if (media.backgroundProcessing()) {
                        return null;
                    }
                    for (Map.Entry<PostId, String> image : images) {
                        process(context, image.getKey(), image.getValue());
                    }
                    return null;
                });
            } catch (ImportStopped stopped) {
                throw stopped;
            } catch (RuntimeException failure) {
                // the batch is committed: its images keep their files, and their sizes can be made later
                LOG.warnf(failure, "import %d: the sizes of the images of a batch could not be made", (Object)
                        context.id().value());
            }
        }

        @Override
        public void rolledBack() {
            stored.clear();
            Note left = noted;
            noted = null;
            if (left != null) {
                // the upload kept its file; it is removed here, and only while the job is still this worker's:
                // a worker that lost the job is stopped before the removal, and leaves the file to the new owner
                context.outside(() -> {
                    remove(left);
                    return null;
                });
            }
        }

        @Override
        public void withoutFile(WxrItem item, String reason) {
            givenUp.put(item, reason);
        }

        @Override
        public void release() {
            for (Path file : files) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException failure) {
                    LOG.warnf(failure, "the fetched file %s could not be deleted", file);
                }
            }
            files.clear();
            downloads.clear();
            givenUp.clear();
        }

        @Override
        public void close() {
            release();
        }
    }

    /**
     * The URL an attachment is fetched from: its {@code attachment_url}, else its guid; one that is a path (a slash
     * and more) under {@code baseUrl}, the export's base site URL. Empty when the item has neither.
     */
    static String remoteUrl(WxrItem item, String baseUrl) {
        String url = item.attachmentUrl();
        if (url == null || url.isEmpty()) {
            url = item.guid() == null ? "" : item.guid();
        }
        if (url.length() > 1 && url.charAt(0) == '/') {
            url = (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl) + url;
        }
        return url;
    }

    /**
     * The year and month whose folder an attachment's file goes to: those the first {@code _wp_attached_file} row
     * starts with, when it starts with four digits, a slash and a month from 01 to 12; else those of the post's date,
     * and of {@code now} for a post without one.
     */
    static YearMonth folder(List<WxrMeta> meta, Optional<LocalDateTime> date, YearMonth now) {
        for (WxrMeta row : meta) {
            if (ATTACHED_FILE.equals(row.key())) {
                String file = row.value() == null ? "" : row.value();
                if (file.length() >= 7 && file.charAt(4) == '/' && digits(file, 0, 4) && digits(file, 5, 7)) {
                    int month = Integer.parseInt(file, 5, 7, 10);
                    if (month >= 1 && month <= 12) {
                        return YearMonth.of(Integer.parseInt(file, 0, 4, 10), month);
                    }
                }
                break;
            }
        }
        return date.filter(at -> at.getYear() >= 0 && at.getYear() <= 9999)
                .map(YearMonth::from)
                .orElse(now);
    }

    private static boolean digits(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a file of this name is never stored by an import: the media library reads a file's type from the end
     * of its name as sent, and stores these types for a user who may write unfiltered HTML.
     */
    static boolean neverStored(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String extension : NEVER_STORED) {
            if (lower.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    /**
     * What a map row keeps of an attachment: {@code urls}, the old URLs content may name it by, each once (the URL
     * it was fetched from, its guid, and the URL that answered after redirects), and {@code redirect}, which of them
     * is that last one, when the download was redirected. Only http and https URLs of a length the fetcher takes are
     * kept.
     */
    static ObjectNode data(String url, String guid, String finalUrl) {
        ObjectNode data = JsonNodeFactory.instance.objectNode();
        ArrayNode urls = data.putArray(URLS);
        List<String> seen = new ArrayList<>(3);
        for (String one : new String[] {url, guid, finalUrl}) {
            if (one != null && web(one) && one.length() <= AttachmentFetcher.MAX_URL && !seen.contains(one)) {
                seen.add(one);
                urls.add(one);
            }
        }
        if (finalUrl != null && !finalUrl.equals(url) && seen.contains(finalUrl)) {
            data.put(REDIRECT, finalUrl);
        }
        return data;
    }

    /** PHP's {@code empty()} for text: "" and "0". */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }

    private static boolean web(String url) {
        return url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8);
    }
}
