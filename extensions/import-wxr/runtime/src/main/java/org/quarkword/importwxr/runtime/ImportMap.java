package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.persistence.runtime.TenantIds;

/**
 * The objects imports created or matched, per site and source (the export's base site URL), so that importing the
 * same source again skips what is already there. A row is written in the same transaction as its object: a batch that
 * rolls back leaves neither. Call it inside a scope bound to the site.
 */
@ApplicationScoped
public class ImportMap implements PanacheRepositoryBase<ImportMapEntity, Long> {

    /** What a row maps. */
    public enum Kind {
        /** An author; the old key is the login. */
        AUTHOR("author"),
        /** A term; the old key is {@code <taxonomy>:<old term id>}, or {@code <taxonomy>:slug:<slug>} without an id. */
        TERM("term"),
        /** A post of any type; the old key is the old post id. */
        POST("post");

        private final String value;

        Kind(String value) {
            this.value = value;
        }

        /** The stored value. */
        public String value() {
            return value;
        }
    }

    /** The row of {@code oldKey}, when this source already mapped it on the site. */
    public Optional<ImportMapEntity> find(SiteId site, String source, Kind kind, String oldKey) {
        return find(
                        "siteId = ?1 and sourceHash = ?2 and kind = ?3 and oldKey = ?4",
                        TenantIds.param(site),
                        hash(source),
                        kind.value(),
                        oldKey)
                .firstResultOptional();
    }

    /**
     * Records that {@code oldKey} of {@code source} is {@code newId} on the site, and writes the row at once (a second
     * row for the same key fails here, inside the caller's transaction).
     *
     * @param created whether the import created the object (false when it matched an existing one)
     * @param data facts later steps need, or null
     * @param pending fix-ups still to do, or null
     */
    public ImportMapEntity record(
            SiteId site,
            String source,
            Kind kind,
            String oldKey,
            long newId,
            ImportId job,
            boolean created,
            JsonNode data,
            JsonNode pending) {
        Objects.requireNonNull(site, "site");
        ImportMapEntity row = new ImportMapEntity();
        row.source = Objects.requireNonNull(source, "source");
        row.sourceHash = hash(source);
        row.kind = kind.value();
        row.oldKey = Objects.requireNonNull(oldKey, "oldKey");
        row.newId = newId;
        row.jobId = job == null ? null : job.value();
        row.created = created;
        row.data = data;
        row.pending = pending;
        persist(row);
        flush();
        return row;
    }

    /** Every row of {@code kind} this source mapped on the site, in the order they were written. */
    public List<ImportMapEntity> list(SiteId site, String source, Kind kind) {
        return list(
                "siteId = ?1 and sourceHash = ?2 and kind = ?3 order by id",
                TenantIds.param(site),
                hash(source),
                kind.value());
    }

    /** The rows of {@code kind} the job wrote last on the site, newest first, at most {@code limit}. */
    public List<ImportMapEntity> recent(SiteId site, ImportId job, Kind kind, int limit) {
        return find(
                        "siteId = ?1 and jobId = ?2 and kind = ?3 order by id desc",
                        TenantIds.param(site),
                        job.value(),
                        kind.value())
                .page(0, Math.max(1, limit))
                .list();
    }

    /**
     * Points a row at another object: for a row whose object is gone, such as an author whose user was deleted. The
     * change is written at once.
     */
    public void repoint(ImportMapEntity row, long newId, ImportId job, boolean created, JsonNode data) {
        Objects.requireNonNull(row, "row");
        row.newId = newId;
        row.jobId = job == null ? null : job.value();
        row.created = created;
        row.data = data;
        flush();
    }

    /** The SHA-256 of {@code source}'s UTF-8 bytes in lower-case hex, as the unique key holds it. */
    public static String hash(String source) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
