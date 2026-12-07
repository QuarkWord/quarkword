package org.quarkword.importwxr.runtime;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.lib.wxr.WxrReadOptions;
import org.quarkword.lib.wxr.WxrReader;

/**
 * A running job as its steps see it: what to import and how, where the current phase stands, the counts, authors and
 * problems so far, and the way to write ({@link #batch}). It offers no way to write as anyone but the job's user. Owned by the worker's thread; not thread-safe.
 */
public final class ImportContext {

    /** Work of a batch or of an abort hook. */
    @FunctionalInterface
    public interface Work<T> {
        T run() throws Exception;
    }

    /** What runs a batch: the job's run. */
    interface Batches {
        <T> T batch(ImportContext context, long nextPosition, Work<T> work);

        boolean pendingStorageKey(ImportContext context, String key);

        <T> T outside(ImportContext context, Work<T> work);
    }

    private final Batches batches;

    private final ImportId id;

    private final SiteId site;

    private final UserId user;

    private final ImportOptions options;

    private final Path spoolFile;

    private Optional<Path> usersCsv;

    private final ImportConfig config;

    final int version;

    ImportPhase phase;

    long position;

    final Counts counts;

    final Problems problems;

    final List<AuthorOutcome> authors;

    private FirstPass firstPass;

    private final String pendingStorageKey;

    private final Instant createdAt;

    ImportContext(
            Batches batches,
            ImportId id,
            SiteId site,
            UserId user,
            int version,
            ImportOptions options,
            Path spoolFile,
            Optional<Path> usersCsv,
            ImportConfig config,
            ImportPhase phase,
            long position,
            Counts counts,
            Problems problems,
            List<AuthorOutcome> authors,
            String pendingStorageKey,
            Instant createdAt) {
        this.batches = batches;
        this.pendingStorageKey = pendingStorageKey;
        this.createdAt = createdAt;
        this.id = id;
        this.site = site;
        this.user = user;
        this.version = version;
        this.options = options;
        this.spoolFile = spoolFile;
        this.usersCsv = usersCsv;
        this.config = config;
        this.phase = phase;
        this.position = position;
        this.counts = counts;
        this.problems = problems;
        this.authors = new ArrayList<>(authors);
    }

    public ImportId id() {
        return id;
    }

    public SiteId site() {
        return site;
    }

    /** The user the job runs as. */
    public UserId user() {
        return user;
    }

    /** When the job was queued: nothing the job made is older. */
    public Instant createdAt() {
        return createdAt;
    }

    public ImportOptions options() {
        return options;
    }

    public ImportConfig config() {
        return config;
    }

    /** The phase running now. */
    public ImportPhase phase() {
        return phase;
    }

    /** Where the current phase stands: the position its last committed batch checkpointed, 0 at its start. */
    public long position() {
        return position;
    }

    /** The source of the job's map rows: the export's base site URL, or an empty string. */
    public String source() {
        return firstPass().baseSiteUrl();
    }

    /** The authors and terms of the export and its item count, read from the spooled file once per run. */
    public FirstPass firstPass() {
        if (firstPass == null) {
            firstPass = FirstPass.read(spoolFile, readOptions(), config.maxDefinitions());
        }
        return firstPass;
    }

    /** A new reader of the spooled export, with the configured limits; the caller closes it. */
    public WxrReader openReader() {
        try {
            return WxrReader.open(new BufferedInputStream(Files.newInputStream(spoolFile)), readOptions());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The options the job reads the export with: lenient, with the configured value limit; without gzip, which
     * WordPress's importer does not read either (a compressed file is refused as not WXR, and never inflated); with
     * bytes that are not UTF-8 kept, so that each object that holds them is sorted out as WordPress sorts it (see
     * {@link InvalidBytes}); and ending at a DOCTYPE inside the document, where WordPress's importer stops.
     */
    public WxrReadOptions readOptions() {
        return WxrReadOptions.LENIENT
                .withMaxCharsPerValue(config.maxValueChars())
                .withGzipAutoDetect(false)
                .withByteEscapes(true)
                .withDoctypeInDocumentEnds(true);
    }

    /** The spooled users CSV while the authors phase runs; empty without one and once that phase ended. */
    public Optional<Path> usersCsv() {
        return usersCsv;
    }

    void forgetUsersCsv() {
        usersCsv = Optional.empty();
    }

    /** What the job created, matched and skipped so far; batches add to it. */
    public Counts counts() {
        return counts;
    }

    /** The problems so far; batches add to them. */
    public Problems problems() {
        return problems;
    }

    /** What became of the authors so far. */
    public List<AuthorOutcome> authors() {
        return List.copyOf(authors);
    }

    /** Records what became of an author, replacing an earlier outcome of the same login. */
    public void author(AuthorOutcome outcome) {
        Objects.requireNonNull(outcome, "outcome");
        authors.removeIf(known -> known.login().equals(outcome.login()));
        authors.add(outcome);
    }

    /**
     * Runs one batch and checkpoints it, all in one transaction, and answers what the work answered. Before the work,
     * in that transaction, the job must still be this worker's, not cancelled, and its user must still exist and have
     * {@code import} on the site; otherwise nothing is written and {@link ImportStopped} is thrown. The work runs
     * bound to the site, as the job's user, with term counting deferred. Afterwards the checkpoint stores
     * {@code nextPosition}, the counts, authors and problems, a fresh heartbeat, and clears the pending storage key.
     * When the work throws, the transaction rolls back, the counts, authors and problems the work added are taken
     * back, and the exception is rethrown.
     */
    public <T> T batch(long nextPosition, Work<T> work) {
        Objects.requireNonNull(work, "work");
        return batches.batch(this, nextPosition, work);
    }

    /**
     * Checks what a batch checks before its work, in a transaction of its own, and writes the checkpoint again where
     * it stands: the job must still be this worker's, not cancelled, and its user must still exist and have
     * {@code import} on the site. For work a step does outside a batch, such as a call to the identity provider, which
     * no transaction can take back: call it right before.
     *
     * @throws ImportStopped when the job must stop
     */
    public void check() {
        batches.batch(this, position, () -> null);
    }

    /**
     * Runs work that takes long, such as a download, without a transaction and without a checkpoint: bound to the
     * site, as the job's user, after the checks a batch makes before its work (the job must still be this worker's,
     * not cancelled, and its user must still exist and have {@code import} on the site). The work opens the
     * transactions it needs itself. What it adds to the counts and problems is stored by the next batch's
     * checkpoint. When the work throws, the exception is rethrown.
     *
     * @throws ImportStopped when the job must stop; the work has not run
     */
    public <T> T outside(Work<T> work) {
        Objects.requireNonNull(work, "work");
        return batches.outside(this, work);
    }

    /**
     * The storage key a store of an earlier run of this job had chosen and not yet committed, as the job held it when
     * this run claimed it; empty when none was pending.
     */
    public Optional<String> pendingStorageKey() {
        return Optional.ofNullable(pendingStorageKey);
    }

    /**
     * Records {@code key} as the file a store is about to write, in a transaction of its own and fenced by this run's
     * claim, so that a crash before the batch commits leaves the name for the next run to clean up. Call it from
     * inside a batch, before any other write to the job; the batch's checkpoint clears it.
     *
     * @throws ImportStopped (lost) when another worker took the job over
     */
    public void pendingStorageKey(String key) {
        Objects.requireNonNull(key, "key");
        if (!batches.pendingStorageKey(this, key)) {
            throw new ImportStopped(ImportStopped.Reason.LOST);
        }
    }
}
