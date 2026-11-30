package io.github.akulebyakin.qopt.api.problem.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code full_scan_evidence}: the scanned table and the planner estimates of one full-scan detection. Evidence of
 * the worker, never edited, so mapped read-only (ADR 0016).
 */
@Entity
@Immutable
@Table(name = "full_scan_evidence")
public class FullScanEvidenceEntity {

    @EmbeddedId
    private ProblemDetectionId id;

    @Column(name = "table_schema", nullable = false, length = 63)
    private String tableSchema;

    @Column(name = "table_name", nullable = false, length = 63)
    private String tableName;

    @Column(name = "table_rows", nullable = false)
    private double tableRows;

    @Column(name = "plan_rows", nullable = false)
    private double planRows;

    @Column(name = "scan_filter")
    private String scanFilter;

    /** Why the analysis proposed no index (V21); null when it proposed one or for detections before V21. */
    @Column(name = "no_suggestion_reason")
    private String noSuggestionReason;

    protected FullScanEvidenceEntity() {
        // for JPA
    }

    public ProblemDetectionId getId() {
        return id;
    }

    public String getTableSchema() {
        return tableSchema;
    }

    public String getTableName() {
        return tableName;
    }

    /** Planner estimate of the rows in the table. */
    public double getTableRows() {
        return tableRows;
    }

    /** Planner estimate of the rows the scan returns. */
    public double getPlanRows() {
        return planRows;
    }

    /** Filter of the scan node, if any. */
    public String getScanFilter() {
        return scanFilter;
    }

    public String getNoSuggestionReason() {
        return noSuggestionReason;
    }
}
