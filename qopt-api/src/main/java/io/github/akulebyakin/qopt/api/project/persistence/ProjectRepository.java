package io.github.akulebyakin.qopt.api.project.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access to {@code project}; the list figures come from {@link ProjectReads}. */
public interface ProjectRepository extends JpaRepository<ProjectEntity, Long>, ProjectReads {

    /** True when a project has this name in any letter case (the unique index is on {@code lower(name)}). */
    @Query("select count(p) > 0 from ProjectEntity p where lower(p.name) = lower(:name)")
    boolean existsByNameIgnoringCase(@Param("name") String name);
}
