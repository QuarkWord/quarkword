package org.quarkword.importwxr;

import java.util.Objects;
import java.util.Optional;

/**
 * Something an import could not do, or did differently than asked.
 *
 * @param code a QuarkWord code, such as {@code quarkword_import_forbidden}
 * @param line the export's line, 1-based, or -1 when the problem has no place in the file
 * @param column the column, 1-based, or -1
 * @param item what the problem is about (a login, a term, a post title), when there is one
 * @param message the text WordPress's importer shows for the same problem, where it has one
 */
public record ImportProblem(String code, long line, long column, Optional<String> item, String message) {

    public ImportProblem {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(message, "message");
    }

    /** A problem with no place in the file. */
    public static ImportProblem of(String code, String message) {
        return new ImportProblem(code, -1, -1, Optional.empty(), message);
    }

    /** A problem about {@code item}, with no place in the file. */
    public static ImportProblem about(String code, String item, String message) {
        return new ImportProblem(code, -1, -1, Optional.of(item), message);
    }
}
