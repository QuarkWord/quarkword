package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Predicate;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.posts.PostSnapshot;

/**
 * The files of an export's attachments, as the items phase uses them: fetched before a batch, stored inside it, and
 * their generated sizes made after it. The media module's side of the import; an application without that module has
 * no bean of this type, and its imports leave attachments out.
 */
public interface Attachments {

    /**
     * The fields of what an attachment's map row keeps for the fix-ups: the old URLs content may name it by, which
     * of them answered after redirects, and the new file's URL. A row without the last is an attachment without a
     * new file.
     */
    String URLS = "urls";

    String REDIRECT = "redirect";

    String URL = "url";

    /** The longest URL an import fetches, and keeps as a URL content may name an attachment by. */
    int MAX_URL = 2048;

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
     * The old URLs content may name an attachment by, each once: the URL it was fetched from, its guid, and the URL
     * that answered after redirects; any of them may be null. Only http and https URLs of a length the fetcher takes
     * are kept.
     */
    static List<String> oldUrls(String url, String guid, String finalUrl) {
        List<String> urls = new ArrayList<>(3);
        for (String one : new String[] {url, guid, finalUrl}) {
            if (one != null && web(one) && one.length() <= MAX_URL && !urls.contains(one)) {
                urls.add(one);
            }
        }
        return urls;
    }

    private static boolean web(String url) {
        return url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8);
    }

    /**
     * What an attachment's post is made of, as the items phase read it from the item: texts after the base URL
     * rewrite, the author the creator was mapped to, the parent when the import has it and an attachment may have
     * it, and the id to keep.
     *
     * @param date the local date, when the item gives one
     * @param dateGmt the GMT date, when the item gives one
     * @param altText the alternative text the item's meta gives, when it gives one
     */
    record Draft(
            String title,
            String content,
            String excerpt,
            String status,
            String slug,
            String password,
            String commentStatus,
            String pingStatus,
            int menuOrder,
            UserId author,
            Optional<LocalDateTime> date,
            Optional<Instant> dateGmt,
            OptionalLong importId,
            Optional<PostId> parent,
            Optional<String> altText) {

        public Draft {
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(excerpt, "excerpt");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(slug, "slug");
            Objects.requireNonNull(password, "password");
            Objects.requireNonNull(commentStatus, "commentStatus");
            Objects.requireNonNull(pingStatus, "pingStatus");
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(date, "date");
            Objects.requireNonNull(dateGmt, "dateGmt");
            Objects.requireNonNull(importId, "importId");
            Objects.requireNonNull(parent, "parent");
            Objects.requireNonNull(altText, "altText");
        }
    }

    /**
     * What became of an attachment's file.
     *
     * @param stored the attachment post with its file; empty when no file was stored, and the caller creates the
     *     post alone
     * @param data what the item's map row keeps for the fix-ups: the attachment's old URLs, and its new one when a
     *     file was stored
     * @param failure why no file was stored, as the import reports it; empty when a file was stored and when files
     *     are not fetched at all
     */
    record Outcome(Optional<PostSnapshot> stored, ObjectNode data, Optional<String> failure) {

        public Outcome {
            Objects.requireNonNull(stored, "stored");
            Objects.requireNonNull(data, "data");
            Objects.requireNonNull(failure, "failure");
        }
    }

    /**
     * Thrown by {@link Session#store} when the attachment was refused after its file was written (by the media
     * library, or by the posts module for the post that goes with the file): the batch cannot go on and rolls back.
     * The item is then imported without its file ({@link Session#withoutFile}).
     */
    final class StoreRefused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient WxrItem item;

        public StoreRefused(WxrItem item, RuntimeException cause) {
            super(cause.getMessage(), cause);
            this.item = Objects.requireNonNull(item, "item");
        }

        /** The item whose attachment was refused. */
        public WxrItem item() {
            return item;
        }
    }

    /**
     * Begins the attachments of one run of the items phase, before its first batch: a file an earlier run of the job
     * stored and never committed is removed, and the sizes of images such a run committed and never processed are
     * made.
     *
     * @throws ImportStopped when the job must stop
     */
    Session open(ImportContext context);

    /** The attachments of one run of the items phase. Owned by the worker's thread; closed when the run ends. */
    interface Session extends AutoCloseable {

        /**
         * Whether the site takes attachments; false while its media library is turned off. Call it inside a batch.
         */
        boolean available();

        /**
         * Fetches the files of the first attachments among {@code items}, as many at once as the configuration
         * allows, outside any transaction, and answers how many items from the start of the list that covers: these
         * may now be stored. An attachment is fetched when {@code wanted} says the item will be imported as a new
         * post; {@code wanted} is asked inside a transaction, bound to the site as the importing user.
         *
         * @throws ImportStopped when the job must stop
         */
        int fetch(List<WxrItem> items, Predicate<WxrItem> wanted);

        /**
         * Whether a file was fetched for the item: a batch begins with it, so that a batch stores one file and stores
         * it before any other write.
         */
        boolean bringsFile(WxrItem item);

        /**
         * Stores the item's file as an attachment of the media library, inside the batch; when it has none, or the
         * library refuses it before it writes, nothing is written and the outcome says why.
         *
         * @throws StoreRefused when the attachment is refused after its file was written
         */
        Outcome store(WxrItem item, Draft draft);

        /** What the map row of an attachment that is not stored keeps: its old URLs. */
        ObjectNode known(WxrItem item);

        /**
         * After the batch committed: makes the generated sizes of the images it stored.
         *
         * @throws ImportStopped when the job must stop
         */
        void committed();

        /**
         * After the batch failed: its rows are gone with it, and the file it stored is removed, while the job is
         * still this worker's.
         *
         * @throws ImportStopped when the job must stop; the file is then left to whoever has the job
         */
        void rolledBack();

        /**
         * Gives up the item's file: its next {@link #store} stores nothing and answers {@code reason}. For an item
         * whose file was stored and whose post was then refused.
         */
        void withoutFile(WxrItem item, String reason);

        /** Deletes the fetched files that are no longer needed: those of the items {@link #fetch} covered. */
        void release();

        @Override
        void close();
    }
}
