package org.quarkword.devui.runtime;

import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.devui.runtime.DevViews.ImportJobView;

/**
 * The Dev UI's JSON-RPC methods of the import module: a site's imports, starting one from a file on the server as a
 * user of the site, and cancelling one. Only for local development: an import starts as the user named, with that
 * user's {@code import} capability checked, and its file must lie under {@code quarkword.import.allowed-directories}.
 * The answers never hold a job's users CSV. The class names none of the import module's types.
 */
public class ImportDevJsonRpc {

    @Inject
    ImportDevCalls calls;

    /** The site's imports, newest first, at most {@code limit} (1 to 100). */
    public List<ImportJobView> importJobs(long siteId, int limit) {
        return calls.importJobs(siteId, limit);
    }

    /**
     * Starts an import into site {@code siteId} of the file at {@code path} on the server, as user {@code userId}, who
     * needs {@code import} on the site and, in a network, must be a network administrator; the other options are the
     * defaults.
     */
    public ImportJobView startImport(long siteId, String path, long userId, boolean fetchAttachments) {
        return calls.startImport(siteId, path, userId, fetchAttachments);
    }

    /** Cancels import {@code id} of site {@code siteId}: a queued one at once, a running one at its next batch. */
    public ImportJobView cancelImport(long siteId, long id) {
        return calls.cancelImport(siteId, id);
    }
}
