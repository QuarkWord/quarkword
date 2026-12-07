package org.quarkword.importwxr.runtime;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportException;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.Capabilities;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.UserProfiles;
import org.quarkword.security.runtime.InstallMode;

/** The import service: spools and queues jobs, answers their status and cancels them. */
@ApplicationScoped
public class JpaWxrImports implements WxrImports {

    /** The most jobs {@link #list} answers. */
    static final int MAX_LIST = 100;

    /** The marker of the unique index that lets a site have one active job. */
    private static final String ACTIVE_INDEX = "qw_import_job_active_uq";

    /** The capability a caller needs in a network to import a file from the server: a network administrator's. */
    static final String MANAGE_NETWORK_OPTIONS = "manage_network_options";

    @Inject
    ImportJobs jobs;

    @Inject
    InstallMode mode;

    @Inject
    ImportSpool spool;

    @Inject
    ImportWorker worker;

    @Inject
    ImportConfig config;

    @Inject
    SiteScope siteScope;

    @Inject
    Capabilities capabilities;

    @Inject
    UserProfiles profiles;

    @Inject
    CurrentIdentityAssociation identities;

    @Inject
    QuarkWordClock clock;

    @Override
    public ImportId start(SiteId site, ImportSource source, ImportOptions options) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(options, "options");
        SecurityIdentity identity = identities.getIdentity();
        UserId user =
                QuarkWordPrincipal.of(identity).map(QuarkWordPrincipal::user).orElseThrow(ImportException::forbidden);
        if (!capabilities.canForSite(identity, site, ImportRun.IMPORT, Optional.empty())) {
            throw ImportException.forbidden();
        }
        // a server file may belong to any site of the network: only a network administrator may name one, and the
        // refusal comes before the path is looked at, so it tells nothing about the file
        if (source instanceof ImportSource.ServerPath
                && mode.multisite()
                && !capabilities.canForSite(identity, site, MANAGE_NETWORK_OPTIONS, Optional.empty())) {
            throw ImportException.serverPathForbidden();
        }
        checkUsers(options);
        if (jobs.inOwnTransaction(() -> jobs.activeOn(site))) {
            throw ImportException.running();
        }
        long maxBytes = config.maxSize().map(size -> size.asLongValue()).orElse(Long.MAX_VALUE);
        String name;
        Path file;
        switch (source) {
            case ImportSource.ServerPath server -> {
                Path real = spool.allowedServerPath(server.path());
                name = real.getFileName().toString();
                // only reading the named file is the caller's problem; a failure to write the copy is the server's
                InputStream in = openChecked(real);
                try (in) {
                    file = spool.spool(in, maxBytes, ".wxr");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            case ImportSource.Upload upload -> {
                name = upload.name();
                file = spool.spool(upload.file(), maxBytes, ".wxr");
            }
        }
        Path csv = null;
        try {
            if (options.usersCsv().isPresent()) {
                csv = spool.spool(options.usersCsv().get(), maxBytes, ".csv");
            }
            Path csvFile = csv;
            ImportId id = siteScope.call(
                    site,
                    () -> QuarkusTransaction.requiringNew()
                            .call(() -> insert(site, user, shorten(name), file, csvFile, options)));
            worker.wake();
            return id;
        } catch (RuntimeException e) {
            spool.delete(file.toString());
            spool.delete(csv == null ? null : csv.toString());
            if (mentions(e, ACTIVE_INDEX)) {
                throw ImportException.running();
            }
            throw e;
        } catch (Exception e) {
            spool.delete(file.toString());
            spool.delete(csv == null ? null : csv.toString());
            throw new IllegalStateException(e);
        }
    }

    /**
     * Opens the checked file without following a link at its end, and refuses it when the file opened is not the one
     * checked: a regular file whose identity (its file key, where the file system has one) is the same before and after
     * the opening. So a name swapped for a link or another file between the check and the opening is refused.
     */
    static InputStream openChecked(Path real) {
        InputStream in = null;
        try {
            BasicFileAttributes before =
                    Files.readAttributes(real, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!before.isRegularFile()) {
                throw ImportException.pathNotAllowed();
            }
            in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS);
            BasicFileAttributes after =
                    Files.readAttributes(real, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!after.isRegularFile() || !Objects.equals(before.fileKey(), after.fileKey())) {
                throw ImportException.pathNotAllowed();
            }
            return in;
        } catch (IOException | RuntimeException e) {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException closing) {
                    e.addSuppressed(closing);
                }
            }
            if (e instanceof ImportException refused) {
                throw refused;
            }
            throw ImportException.pathNotAllowed();
        }
    }

    /** Users the options name must exist. */
    private void checkUsers(ImportOptions options) {
        if (options.defaultAuthor().isPresent()
                && profiles.find(options.defaultAuthor().get()).isEmpty()) {
            throw ImportException.invalidOption("The default author does not exist.");
        }
        for (AuthorChoice choice : options.authorMapping().values()) {
            if (choice instanceof AuthorChoice.Existing existing
                    && profiles.find(existing.user()).isEmpty()) {
                throw ImportException.invalidOption("A user the author mapping names does not exist.");
            }
        }
    }

    private ImportId insert(SiteId site, UserId user, String name, Path file, Path csv, ImportOptions options) {
        ImportJobEntity job = ImportJobEntity.create(site);
        job.userId = user.value();
        job.state = ImportState.QUEUED.name();
        job.phase = ImportPhase.AUTHORS.name();
        job.sourceName = name;
        job.spoolFile = file.toString();
        job.csvFile = csv == null ? null : csv.toString();
        job.options = JobJson.options(options);
        job.counts = JobJson.counts(Counts.empty());
        job.authors = JobJson.authors(List.of());
        job.problems = JobJson.problems(Problems.empty(config.maxProblems()));
        job.activeSiteId = site.value();
        job.createdAt = clock.now();
        jobs.persist(job);
        jobs.flush();
        return ImportId.of(job.id);
    }

    @Override
    public Optional<ImportStatus> status(ImportId id) {
        Objects.requireNonNull(id, "id");
        return visible(id).map(JpaWxrImports::status);
    }

    @Override
    public List<ImportStatus> list(SiteId site, int limit) {
        Objects.requireNonNull(site, "site");
        if (limit < 1 || limit > MAX_LIST) {
            throw ImportException.invalidOption("The limit must be between 1 and " + MAX_LIST + ".");
        }
        if (!capabilities.canForSite(identities.getIdentity(), site, ImportRun.IMPORT, Optional.empty())) {
            throw ImportException.forbidden();
        }
        return jobs.inOwnTransaction(() -> jobs.ofSite(site, limit)).stream()
                .map(JpaWxrImports::status)
                .toList();
    }

    @Override
    public ImportStatus cancel(ImportId id) {
        Objects.requireNonNull(id, "id");
        ImportJobEntity job = visible(id).orElseThrow(ImportException::notFound);
        boolean ended = jobs.inOwnTransaction(() -> {
            if (jobs.cancelUnstarted(id, clock.now())) {
                return true;
            }
            jobs.requestCancel(id);
            return false;
        });
        if (ended) {
            spool.delete(job.spoolFile);
            spool.delete(job.csvFile);
        }
        return visible(id).map(JpaWxrImports::status).orElseThrow(ImportException::notFound);
    }

    /** The job when the current identity has {@code import} on its site. */
    private Optional<ImportJobEntity> visible(ImportId id) {
        SecurityIdentity identity = identities.getIdentity();
        return jobs.inOwnTransaction(() -> jobs.byId(id))
                .filter(job -> capabilities.canForSite(identity, job.site(), ImportRun.IMPORT, Optional.empty()));
    }

    static ImportStatus status(ImportJobEntity job) {
        Problems problems = JobJson.problems(job.problems, Integer.MAX_VALUE);
        Counts counts = JobJson.counts(job.counts);
        return new ImportStatus(
                ImportId.of(job.id),
                job.site(),
                Optional.ofNullable(job.userId).map(UserId::of),
                ImportState.valueOf(job.state),
                ImportPhase.valueOf(job.phase),
                job.position,
                job.total,
                counts.counts(),
                counts.skipped(),
                problems.list(),
                job.cancelRequested,
                JobJson.authors(job.authors),
                job.createdAt,
                Optional.ofNullable(job.finishedAt));
    }

    /** At most 255 characters, as the column holds, without splitting a surrogate pair. */
    private static String shorten(String name) {
        if (name.length() <= 255) {
            return name;
        }
        int end = Character.isHighSurrogate(name.charAt(254)) ? 254 : 255;
        return name.substring(0, end);
    }

    private static boolean mentions(Throwable failure, String text) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains(text)) {
                return true;
            }
            for (Throwable suppressed : cause.getSuppressed()) {
                if (mentions(suppressed, text)) {
                    return true;
                }
            }
        }
        return false;
    }
}
