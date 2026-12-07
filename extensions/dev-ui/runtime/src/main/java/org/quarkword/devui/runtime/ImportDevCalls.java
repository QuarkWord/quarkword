package org.quarkword.devui.runtime;

import jakarta.inject.Inject;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.devui.runtime.DevViews.ImportAuthorView;
import org.quarkword.devui.runtime.DevViews.ImportJobView;
import org.quarkword.devui.runtime.DevViews.ImportProblemView;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportException;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.security.RunAs;

/**
 * The work of {@link ImportDevJsonRpc} on the import module. It is a class of its own so that the provider's class
 * names none of the module's types: the Dev UI plan reads the provider's methods, which must load without the module.
 */
public class ImportDevCalls {

    /** The most jobs a list answers. */
    static final int MAX_JOBS = 100;

    @Inject
    DevCalls calls;

    @Inject
    WxrImports imports;

    @Inject
    RunAs runAs;

    /** The site's imports, newest first, at most {@code limit} (1 to {@value #MAX_JOBS}). */
    public List<ImportJobView> importJobs(long siteId, int limit) {
        int bounded = Math.max(1, Math.min(MAX_JOBS, limit));
        return calls.onSite(
                siteId,
                () -> refusals(() -> {
                    List<ImportJobView> jobs = new ArrayList<>();
                    for (ImportStatus status : imports.list(SiteId.of(siteId), bounded)) {
                        jobs.add(view(status));
                    }
                    return jobs;
                }));
    }

    /**
     * Starts an import into site {@code siteId} of the file at {@code path} on the server, as user {@code userId}, who
     * needs {@code import} on the site and, in a network, must be a network administrator; the other options are the
     * defaults.
     */
    public ImportJobView startImport(long siteId, String path, long userId, boolean fetchAttachments) {
        Path file = serverPath(path);
        UserId user = user(userId);
        ImportOptions defaults = ImportOptions.defaults();
        ImportOptions options = new ImportOptions(
                fetchAttachments,
                defaults.rewriteUrls(),
                defaults.preserveIds(),
                Map.of(),
                Optional.empty(),
                Optional.empty());
        return calls.onSite(siteId, () -> {
            try {
                return runAs.call(
                        user,
                        () -> refusals(() -> {
                            ImportId id = imports.start(SiteId.of(siteId), new ImportSource.ServerPath(file), options);
                            return imports.status(id).map(ImportDevCalls::view).orElseThrow();
                        }));
            } catch (RunAs.UnknownUserException unknown) {
                throw refused(ImportException.invalidOption("No user has the id " + userId + "."));
            }
        });
    }

    /** The longest server path taken, in characters, as the import routes take it. */
    static final int MAX_PATH_CHARS = 4096;

    /**
     * The path named, refused as the import routes refuse it: none, empty, longer than {@value #MAX_PATH_CHARS}
     * characters, holding a NUL or not a path at all; the refusal never repeats it.
     */
    static Path serverPath(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_PATH_CHARS || text.indexOf('\0') >= 0) {
            throw refused(ImportException.pathNotAllowed());
        }
        try {
            return Path.of(text);
        } catch (InvalidPathException e) {
            throw refused(ImportException.pathNotAllowed());
        }
    }

    /** The user to import as: a positive id. */
    static UserId user(long userId) {
        if (userId <= 0) {
            throw refused(ImportException.invalidOption("A user id is a positive number."));
        }
        return UserId.of(userId);
    }

    /** Cancels import {@code id} of site {@code siteId}: a queued one at once, a running one at its next batch. */
    public ImportJobView cancelImport(long siteId, long id) {
        return calls.onSite(
                siteId,
                () -> refusals(() -> {
                    ImportStatus status = imports.status(ImportId.of(id))
                            .filter(job -> job.site().value() == siteId)
                            .orElseThrow(ImportException::notFound);
                    return view(imports.cancel(status.id()));
                }));
    }

    static ImportJobView view(ImportStatus status) {
        List<ImportProblemView> problems = new ArrayList<>();
        for (ImportProblem problem : status.problems()) {
            problems.add(new ImportProblemView(
                    problem.code(),
                    problem.line(),
                    problem.column(),
                    problem.item().orElse(null),
                    problem.message()));
        }
        boolean active = status.state() == ImportState.QUEUED || status.state() == ImportState.RUNNING;
        List<ImportAuthorView> authors = new ArrayList<>();
        for (AuthorOutcome author : status.authors()) {
            authors.add(new ImportAuthorView(
                    author.login(),
                    author.user().map(UserId::value).orElse(null),
                    outcome(author, active),
                    author.passwordImported()));
        }
        return new ImportJobView(
                status.id().value(),
                status.site().value(),
                status.user().map(UserId::value).orElse(null),
                status.state().name().toLowerCase(Locale.ROOT),
                status.phase().name().toLowerCase(Locale.ROOT),
                status.done(),
                status.total(),
                status.counts(),
                status.skipped(),
                problems,
                authors,
                status.cancelRequested(),
                status.createdAt().toString(),
                status.finishedAt().map(Instant::toString).orElse(null));
    }

    /**
     * What became of the author, named as the import routes name it: {@code created} or {@code matched} with a user,
     * {@code creating} or {@code unfinished} for a user being created by a running or an ended job, else
     * {@code default_author}.
     */
    static String outcome(AuthorOutcome author, boolean jobActive) {
        if (author.user().isPresent()) {
            return author.created() ? "created" : "matched";
        }
        if (author.created()) {
            return jobActive ? "creating" : "unfinished";
        }
        return "default_author";
    }

    private interface Work<T> {
        T run();
    }

    /** The service's refusals as failures whose message starts with their code, for the page to show. */
    private static <T> T refusals(Work<T> work) {
        try {
            return work.run();
        } catch (ImportException refusal) {
            throw refused(refusal);
        }
    }

    private static IllegalStateException refused(ImportException refusal) {
        return new IllegalStateException(refusal.code() + ": " + refusal.getMessage());
    }
}
