package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.quarkword.persistence.runtime.QuarkWordJsonJdbcType;
import org.quarkword.persistence.runtime.SiteScopedEntity;

/** An object an import of a source created or matched: see {@link ImportMap}. */
@Entity
@Table(name = "qw_import_map")
@Filter(name = SiteScopedEntity.FILTER)
public class ImportMapEntity extends SiteScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "source", nullable = false, updatable = false)
    public String source;

    @Column(name = "source_hash", nullable = false, updatable = false)
    public String sourceHash;

    @Column(name = "kind", nullable = false, updatable = false)
    public String kind;

    @Column(name = "old_key", nullable = false, updatable = false)
    public String oldKey;

    @Column(name = "new_id", nullable = false)
    public long newId;

    @Column(name = "job_id")
    public Long jobId;

    @Column(name = "created", nullable = false)
    public boolean created;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "data")
    public JsonNode data;

    @JdbcTypeCode(SqlTypes.JSON)
    @JdbcType(QuarkWordJsonJdbcType.class)
    @Column(name = "pending")
    public JsonNode pending;
}
