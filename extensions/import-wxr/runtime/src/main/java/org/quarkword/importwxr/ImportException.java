package org.quarkword.importwxr;

import java.util.Objects;

/** An import request that was refused, with a REST error code and HTTP status. */
public class ImportException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The caller may not import into the site, or the job's user no longer may. */
    public static final String FORBIDDEN = "quarkword_import_forbidden";

    /** The file is larger than {@code quarkword.import.max-size}. */
    public static final String TOO_LARGE = "quarkword_import_too_large";

    /** The site already has a queued or running import. */
    public static final String RUNNING = "quarkword_import_running";

    /** A server path outside the allowed directories, or one that cannot be read. */
    public static final String PATH_NOT_ALLOWED = "quarkword_import_path_not_allowed";

    /** An option that cannot be used, such as a default author who does not exist. */
    public static final String INVALID_OPTION = "quarkword_import_invalid_option";

    /** No job has that id, or the caller may not see it. */
    public static final String NOT_FOUND = "quarkword_import_not_found";

    private final String code;

    private final int status;

    public ImportException(String code, String message, int status) {
        super(message);
        this.code = Objects.requireNonNull(code, "code");
        this.status = status;
    }

    public static ImportException forbidden() {
        return new ImportException(FORBIDDEN, "Sorry, you are not allowed to import into this site.", 403);
    }

    /**
     * In a network, a caller who is no network administrator named a server path: refused the same way whatever the
     * path names.
     */
    public static ImportException serverPathForbidden() {
        return new ImportException(FORBIDDEN, "Sorry, you are not allowed to import a file from the server.", 403);
    }

    public static ImportException tooLarge(long limit) {
        return new ImportException(TOO_LARGE, "The file is larger than the import limit of " + limit + " bytes.", 413);
    }

    public static ImportException running() {
        return new ImportException(RUNNING, "An import into this site is already queued or running.", 409);
    }

    public static ImportException pathNotAllowed() {
        return new ImportException(
                PATH_NOT_ALLOWED, "The file is not in a directory imports may read from, or cannot be read.", 400);
    }

    public static ImportException invalidOption(String message) {
        return new ImportException(INVALID_OPTION, message, 400);
    }

    public static ImportException notFound() {
        return new ImportException(NOT_FOUND, "No import has that id.", 404);
    }

    /** The REST error code, such as {@code quarkword_import_forbidden}. */
    public String code() {
        return code;
    }

    /** The HTTP status that goes with the code. */
    public int status() {
        return status;
    }
}
