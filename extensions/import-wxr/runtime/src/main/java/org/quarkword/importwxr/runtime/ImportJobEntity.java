package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.QuarkWordJsonJdbcType;
import org.quarkword.persistence.runtime.SiteScopedEntity;

/**
 * An import job. The entity is only inserted and read: every change of a stored job is a targeted statement of
 * {@link ImportJobs}, fenced by {@code version}, so that a worker that lost the job, a cancel and a heartbeat never
 * overwrite each other's columns.
 */
@Entity
@Table(name = "qw_import_job")
@Filter(name = SiteScopedEntity.FILTER)
@DynamicUpdate
public class ImportJobEntity extends SiteScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "user_id")
    public Long userId;

    @Column(name = "state", nullable = false)
    public String state;

    @Column(name = "phase", nullable = false)
    public String phase;

    @Column(name = "position", nullable = false)
    public long position;

    @Column(name = "total", nullable = false)
    public long total;

    @Column(name = "source_name", nullable = false)
    public String sourceName;

    @Column(name = "base_site_url", nullable = false)
    public String baseSiteUrl = "";

    @Column(name = "spool_file")
    public String spoolFile;

    @Column(name = "csv_file")
    public String csvFile;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "options", nullable = false)
    public JsonNode options;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "counts", nullable = false)
    public JsonNode counts;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "authors", nullable = false)
    public JsonNode authors;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "problems", nullable = false)
    public JsonNode problems;

    @Column(name = "cancel_requested", nullable = false)
    public boolean cancelRequested;

    @Column(name = "pending_storage_key")
    public String pendingStorageKey;

    @Column(name = "active_site_id")
    public Long activeSiteId;

    @Column(name = "heartbeat_at")
    public Instant heartbeatAt;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "finished_at")
    public Instant finishedAt;

    @Column(name = "version", nullable = false)
    public int version;

    /** A new job of {@code site}. */
    static ImportJobEntity create(SiteId site) {
        ImportJobEntity job = new ImportJobEntity();
        job.assignSite(site);
        return job;
    }
}
