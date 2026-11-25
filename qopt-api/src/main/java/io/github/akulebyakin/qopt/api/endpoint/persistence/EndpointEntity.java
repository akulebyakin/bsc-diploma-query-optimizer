package io.github.akulebyakin.qopt.api.endpoint.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Table {@code endpoint}: HTTP method and route of the requests the collector saw, e.g. {@code GET /owners/{id}}.
 * Written by {@code qopt-ingest}; read-only here.
 */
@Entity
@Immutable
@Table(name = "endpoint")
public class EndpointEntity {

    @Id
    private Long id;

    @Column(name = "project_id", nullable = false)
    private long projectId;

    @Column(name = "name", nullable = false, length = 500)
    private String name;

    protected EndpointEntity() {
        // for JPA
    }

    public Long getId() {
        return id;
    }

    public long getProjectId() {
        return projectId;
    }

    public String getName() {
        return name;
    }
}
