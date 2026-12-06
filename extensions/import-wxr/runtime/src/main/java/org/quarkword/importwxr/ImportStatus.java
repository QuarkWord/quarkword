package org.quarkword.importwxr;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;

/**
 * A job as it stands.
 *
 * @param user the importing user; empty once that user's profile was deleted
 * @param done how far the current phase got, in the phase's own steps
 * @param total how many items the export holds (known once the job has read the file)
 * @param counts what the job created or matched, by kind
 * @param skipped what the job left out on purpose, by kind
 * @param problems what went wrong, in order; at most {@code quarkword.import.max-problems}, then one marker
 * @param cancelRequested whether a running job was asked to stop at its next batch
 * @param authors what became of each author of the export
 */
public record ImportStatus(
        ImportId id,
        SiteId site,
        Optional<UserId> user,
        ImportState state,
        ImportPhase phase,
        long done,
        long total,
        Map<String, Long> counts,
        Map<String, Long> skipped,
        List<ImportProblem> problems,
        boolean cancelRequested,
        List<AuthorOutcome> authors,
        Instant createdAt,
        Optional<Instant> finishedAt) {

    public ImportStatus {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(phase, "phase");
        counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
        skipped = Collections.unmodifiableMap(new LinkedHashMap<>(skipped));
        problems = List.copyOf(problems);
        authors = List.copyOf(authors);
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(finishedAt, "finishedAt");
    }
}
