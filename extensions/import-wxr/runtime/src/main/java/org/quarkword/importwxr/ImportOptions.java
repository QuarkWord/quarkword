package org.quarkword.importwxr;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.UserId;

/**
 * How to import.
 *
 * @param fetchAttachments download the attachments' files
 * @param rewriteUrls rewrite links to the export's site so they point at this site
 * @param preserveIds keep each post's id when it is free
 * @param authorMapping what to do with each author of the export, by login; authors not listed are {@code Auto}
 * @param usersCsv a users CSV ({@code ID,user_login,user_email,user_pass}) whose password hashes new users get: a
 *     file the server received (an uploaded request part), trusted as it is, never a path a client named; the file
 *     is copied, and the copy is deleted when the authors are done
 * @param defaultAuthor the user who gets content of authors that cannot be mapped or created; else the importing user
 */
public record ImportOptions(
        boolean fetchAttachments,
        boolean rewriteUrls,
        boolean preserveIds,
        Map<String, AuthorChoice> authorMapping,
        Optional<Path> usersCsv,
        Optional<UserId> defaultAuthor) {

    public ImportOptions {
        authorMapping = Map.copyOf(Objects.requireNonNull(authorMapping, "authorMapping"));
        Objects.requireNonNull(usersCsv, "usersCsv");
        Objects.requireNonNull(defaultAuthor, "defaultAuthor");
    }

    /** Fetch attachments, rewrite URLs, keep ids, map every author automatically, no CSV, no default author. */
    public static ImportOptions defaults() {
        return new ImportOptions(true, true, true, Map.of(), Optional.empty(), Optional.empty());
    }
}
