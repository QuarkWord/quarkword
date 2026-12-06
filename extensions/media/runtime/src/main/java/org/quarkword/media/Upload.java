package org.quarkword.media;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Consumer;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;

/**
 * A file to store in the media library, with the fields of its attachment that the request gives.
 *
 * @param clientName the file name the client sent
 * @param declaredType the MIME type the client declared for the file, when it declared one
 * @param file the received file; it is copied into the storage, never moved or changed
 * @param size the file's size in bytes; storing refuses an upload whose file holds another size
 * @param parent the post the attachment belongs to, when there is one
 * @param title the attachment's title; when absent or empty as PHP sees it ({@code ""} or {@code "0"}), the
 *     embedded title, then the client name
 * @param caption the attachment's caption; when absent or empty as PHP sees it, the embedded caption when there is
 *     one
 * @param description the attachment's description; when absent, empty
 * @param altText the alternative text; when absent, the embedded one
 * @param status the attachment's status; when absent, {@code inherit}
 * @param author the attachment's author; when absent, the caller (another user needs {@code edit_others_posts})
 * @param generateSubSizes whether sizes are generated (false also lets an image the processor cannot handle through)
 * @param convertFormat whether sizes may be written in another type than the file's (HEIC images in JPEG)
 * @param date the attachment's date in the site's time zone, as {@code PostChanges} takes it (a date never
 *     schedules an attachment)
 * @param dateGmt the attachment's date in UTC, as {@code PostChanges} takes it
 * @param slug the attachment's slug, made unique as any post's; when absent, from the title
 * @param commentStatus the comment status; when absent, the site's {@code default_comment_status}
 * @param pingStatus the ping status; when absent, {@code closed}
 * @param imageTypeCheck whether an image declared in a type the image processor cannot make sizes for is refused
 *     before its file is read; false lets it through, stored without sizes
 * @param clientNameTitle whether the client name gives the title when neither the request nor the file gives one;
 *     false for a name sent in a header with the file (a raw-body upload), whose title then comes from the stored
 *     file name, made clean and unique
 * @param sideloaded whether the server fetched the file itself (from a URL), which WordPress's sideload names as
 *     {@code clientNameTitle} false does and whose embedded caption becomes the description, not the caption, when
 *     the request gives no description
 * @param folder the year and month whose folder the file goes to, when the site keeps year and month folders, in
 *     place of the parent's date or now; see {@link Builder#folder}
 * @param importId the id the attachment post keeps when no post of the network has it; see {@link Builder#importId}
 * @param beforeWrite told the storage key of the file once its unique name is chosen and before any byte of it is
 *     written; see {@link Builder#beforeWrite}
 * @param keepFileOnRollback whether the stored file stays when the attachment's rows are not committed; see
 *     {@link Builder#keepFileOnRollback}
 */
public record Upload(
        String clientName,
        Optional<String> declaredType,
        Path file,
        long size,
        Optional<PostId> parent,
        Optional<String> title,
        Optional<String> caption,
        Optional<String> description,
        Optional<String> altText,
        Optional<String> status,
        Optional<UserId> author,
        boolean generateSubSizes,
        boolean convertFormat,
        Optional<LocalDateTime> date,
        Optional<Instant> dateGmt,
        Optional<String> slug,
        Optional<String> commentStatus,
        Optional<String> pingStatus,
        boolean imageTypeCheck,
        boolean clientNameTitle,
        boolean sideloaded,
        Optional<YearMonth> folder,
        OptionalLong importId,
        Optional<Consumer<String>> beforeWrite,
        boolean keepFileOnRollback) {

    public Upload {
        Objects.requireNonNull(clientName, "clientName");
        Objects.requireNonNull(declaredType, "declaredType");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(caption, "caption");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(altText, "altText");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(dateGmt, "dateGmt");
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(commentStatus, "commentStatus");
        Objects.requireNonNull(pingStatus, "pingStatus");
        Objects.requireNonNull(folder, "folder");
        Objects.requireNonNull(importId, "importId");
        Objects.requireNonNull(beforeWrite, "beforeWrite");
        if (size < 0) {
            throw new IllegalArgumentException("a file size is not negative: " + size);
        }
        folder.ifPresent(Upload::requireFolderYear);
        if (importId.isPresent() && importId.getAsLong() <= 0) {
            throw new IllegalArgumentException("a kept id is positive: " + importId.getAsLong());
        }
    }

    /**
     * An upload stored in the folder of its parent's date or of now, with a new id and no callback, whose file goes
     * with its rows.
     */
    public Upload(
            String clientName,
            Optional<String> declaredType,
            Path file,
            long size,
            Optional<PostId> parent,
            Optional<String> title,
            Optional<String> caption,
            Optional<String> description,
            Optional<String> altText,
            Optional<String> status,
            Optional<UserId> author,
            boolean generateSubSizes,
            boolean convertFormat,
            Optional<LocalDateTime> date,
            Optional<Instant> dateGmt,
            Optional<String> slug,
            Optional<String> commentStatus,
            Optional<String> pingStatus,
            boolean imageTypeCheck,
            boolean clientNameTitle,
            boolean sideloaded) {
        this(
                clientName,
                declaredType,
                file,
                size,
                parent,
                title,
                caption,
                description,
                altText,
                status,
                author,
                generateSubSizes,
                convertFormat,
                date,
                dateGmt,
                slug,
                commentStatus,
                pingStatus,
                imageTypeCheck,
                clientNameTitle,
                sideloaded,
                Optional.empty(),
                OptionalLong.empty(),
                Optional.empty(),
                false);
    }

    /** A folder name holds the year in four digits, as WordPress writes it. */
    private static void requireFolderYear(YearMonth folder) {
        if (folder.getYear() < 0 || folder.getYear() > 9999) {
            throw new IllegalArgumentException("a folder's year is from 0 to 9999: " + folder);
        }
    }

    /**
     * An upload of {@code file} sent as {@code clientName}, its size read from the file, sizes generated and
     * converted as configured.
     *
     * @throws UncheckedIOException when the file's size cannot be read
     */
    public static Builder builder(String clientName, Path file) {
        return new Builder(clientName, file);
    }

    public static final class Builder {
        private final String clientName;
        private final Path file;
        private final long size;
        private String declaredType;
        private PostId parent;
        private String title;
        private String caption;
        private String description;
        private String altText;
        private String status;
        private UserId author;
        private boolean generateSubSizes = true;
        private boolean convertFormat = true;
        private LocalDateTime date;
        private Instant dateGmt;
        private String slug;
        private String commentStatus;
        private String pingStatus;
        private boolean imageTypeCheck = true;
        private boolean clientNameTitle = true;
        private boolean sideloaded;
        private YearMonth folder;
        private OptionalLong importId = OptionalLong.empty();
        private Consumer<String> beforeWrite;
        private boolean keepFileOnRollback;

        private Builder(String clientName, Path file) {
            this.clientName = Objects.requireNonNull(clientName, "clientName");
            this.file = Objects.requireNonNull(file, "file");
            try {
                this.size = Files.size(file);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        public Builder declaredType(String value) {
            this.declaredType = Objects.requireNonNull(value, "declaredType");
            return this;
        }

        public Builder parent(PostId value) {
            this.parent = Objects.requireNonNull(value, "parent");
            return this;
        }

        public Builder title(String value) {
            this.title = Objects.requireNonNull(value, "title");
            return this;
        }

        public Builder caption(String value) {
            this.caption = Objects.requireNonNull(value, "caption");
            return this;
        }

        public Builder description(String value) {
            this.description = Objects.requireNonNull(value, "description");
            return this;
        }

        public Builder altText(String value) {
            this.altText = Objects.requireNonNull(value, "altText");
            return this;
        }

        public Builder status(String value) {
            this.status = Objects.requireNonNull(value, "status");
            return this;
        }

        public Builder author(UserId value) {
            this.author = Objects.requireNonNull(value, "author");
            return this;
        }

        public Builder generateSubSizes(boolean value) {
            this.generateSubSizes = value;
            return this;
        }

        public Builder convertFormat(boolean value) {
            this.convertFormat = value;
            return this;
        }

        /** The attachment's date in the site's time zone. */
        public Builder date(LocalDateTime value) {
            this.date = Objects.requireNonNull(value, "date");
            return this;
        }

        /** The attachment's date in UTC. */
        public Builder dateGmt(Instant value) {
            this.dateGmt = Objects.requireNonNull(value, "dateGmt");
            return this;
        }

        public Builder slug(String value) {
            this.slug = Objects.requireNonNull(value, "slug");
            return this;
        }

        public Builder commentStatus(String value) {
            this.commentStatus = Objects.requireNonNull(value, "commentStatus");
            return this;
        }

        public Builder pingStatus(String value) {
            this.pingStatus = Objects.requireNonNull(value, "pingStatus");
            return this;
        }

        /** Whether an image the processor cannot make sizes for is refused (true by default). */
        public Builder imageTypeCheck(boolean value) {
            this.imageTypeCheck = value;
            return this;
        }

        /** Whether the client name gives the title before the stored file name does (true by default). */
        public Builder clientNameTitle(boolean value) {
            this.clientNameTitle = value;
            return this;
        }

        /**
         * A file the server fetched itself, named as WordPress's sideload names it: the title is the stored file name
         * without its extension (cleaned, made unique, its extension corrected to the content, such as {@code
         * photo-1}), replaced by an embedded title that is not blank and not a number once its slug is made; an
         * embedded caption goes to the description, not the caption; an embedded alternative text is stored; a
         * title, caption or description the request gives wins as for any upload.
         */
        public Builder sideloaded() {
            this.clientNameTitle = false;
            this.sideloaded = true;
            return this;
        }

        /**
         * Stores the file in the folder of {@code value}'s year and month ({@code 2019/03}, under {@code sites/<id>}
         * for a site other than the main one) instead of the folder of the parent's date or of now, as WordPress's
         * importer keeps an attachment's original folder. A site that turned year and month folders off stores it
         * at the root of its uploads, as WordPress does. The attachment's own date is not changed.
         *
         * @throws IllegalArgumentException for a year below 0 or above 9999, which no four-digit folder names
         */
        public Builder folder(YearMonth value) {
            Objects.requireNonNull(value, "folder");
            requireFolderYear(value);
            this.folder = value;
            return this;
        }

        /**
         * The id the attachment post keeps when no post of the network has it, else a new one, as the posts module's
         * {@code PostChanges.importId} keeps it (bounded by {@code quarkword.posts.max-kept-id}). Keeping an id needs
         * the {@code import} capability, checked before the file is stored.
         *
         * @throws IllegalArgumentException for an id below 1
         */
        public Builder importId(long id) {
            if (id <= 0) {
                throw new IllegalArgumentException("a kept id is positive: " + id);
            }
            this.importId = OptionalLong.of(id);
            return this;
        }

        /**
         * Tells {@code callback} the storage key of the file (such as {@code 2019/03/photo-1.jpg}) once its unique
         * name is chosen, before any byte is written under it, on the caller's thread (inside the caller's
         * transaction when there is one, never inside the upload's own). When another upload takes the name before
         * the write, a new name is chosen and the callback is told again: the last key it was told is the stored
         * file's. An exception it throws ends the upload with nothing written under that key, and reaches the caller
         * unchanged. A caller that must find a file a crash left behind records the key here, before the write.
         */
        public Builder beforeWrite(Consumer<String> callback) {
            this.beforeWrite = Objects.requireNonNull(callback, "beforeWrite");
            return this;
        }

        /**
         * Leaves the stored file in place when the attachment's rows are not committed (the rows' transaction rolls
         * back, or cannot begin), where an upload otherwise removes it: the caller owns the clean-up. For a caller
         * that records the file's key ({@link #beforeWrite}) and may lose its right to the upload while its
         * transaction is open, such as a job another worker took over: a rollback of the worker that lost the job
         * must not remove a file the new owner has stored under the same key since. The caller removes the file of
         * an upload that failed with {@code Media.removeUnreferenced}.
         */
        public Builder keepFileOnRollback() {
            this.keepFileOnRollback = true;
            return this;
        }

        public Upload build() {
            return new Upload(
                    clientName,
                    Optional.ofNullable(declaredType),
                    file,
                    size,
                    Optional.ofNullable(parent),
                    Optional.ofNullable(title),
                    Optional.ofNullable(caption),
                    Optional.ofNullable(description),
                    Optional.ofNullable(altText),
                    Optional.ofNullable(status),
                    Optional.ofNullable(author),
                    generateSubSizes,
                    convertFormat,
                    Optional.ofNullable(date),
                    Optional.ofNullable(dateGmt),
                    Optional.ofNullable(slug),
                    Optional.ofNullable(commentStatus),
                    Optional.ofNullable(pingStatus),
                    imageTypeCheck,
                    clientNameTitle,
                    sideloaded,
                    Optional.ofNullable(folder),
                    importId,
                    Optional.ofNullable(beforeWrite),
                    keepFileOnRollback);
        }
    }
}
