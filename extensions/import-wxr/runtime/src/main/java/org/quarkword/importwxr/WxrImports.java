package org.quarkword.importwxr;

import java.util.List;
import java.util.Optional;
import org.quarkword.core.SiteId;

/**
 * Imports WordPress exports (WXR files) into sites. An import is a job: {@link #start} copies the file into the
 * import spool and queues the job, and a background worker runs it as the user who started it, phase by phase,
 * committing after every batch. A job left running by a stopped application is taken up again, from its last batch,
 * by the next worker that sees its heartbeat grow old.
 *
 * <p>Every method needs the {@code import} capability on the site concerned. A job keeps running as its user only
 * while that user keeps the capability: it stops at its next batch, failed, once the user loses it or is deleted.
 */
public interface WxrImports {

    /**
     * Queues an import of {@code source} into {@code site}, as the current user.
     *
     * @throws ImportException {@code quarkword_import_forbidden} (403) without {@code import} on the site or without a
     *     user; {@code quarkword_import_running} (409) while the site has a queued or running import;
     *     {@code quarkword_import_path_not_allowed} (400) for a server path outside the allowed directories;
     *     {@code quarkword_import_too_large} (413) for a file over the limit; {@code quarkword_import_invalid_option}
     *     (400) for an option that cannot be used
     */
    ImportId start(SiteId site, ImportSource source, ImportOptions options);

    /** The job, when it exists and the current user has {@code import} on its site; else empty. */
    Optional<ImportStatus> status(ImportId id);

    /**
     * The site's jobs, newest first, at most {@code limit} (1 to 100).
     *
     * @throws ImportException {@code quarkword_import_forbidden} (403) without {@code import} on the site;
     *     {@code quarkword_import_invalid_option} (400) for a limit outside 1 to 100
     */
    List<ImportStatus> list(SiteId site, int limit);

    /**
     * Cancels the job: a queued job ends cancelled at once, a running job is asked to stop at its next batch (the
     * answer shows {@code cancelRequested}), and a job that has ended is answered as it is.
     *
     * @throws ImportException {@code quarkword_import_not_found} (404) when {@link #status} would be empty
     */
    ImportStatus cancel(ImportId id);
}
