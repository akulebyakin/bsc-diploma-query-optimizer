package io.github.akulebyakin.qopt.api.endpoint.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Read access to {@code endpoint}. */
public interface EndpointRepository extends JpaRepository<EndpointEntity, Long> {

    /** Names of the project's endpoints in alphabetical order, one statement (unique index on project and name). */
    @Query("select e.name from EndpointEntity e where e.projectId = :projectId order by e.name")
    List<String> findNames(@Param("projectId") long projectId);
}
