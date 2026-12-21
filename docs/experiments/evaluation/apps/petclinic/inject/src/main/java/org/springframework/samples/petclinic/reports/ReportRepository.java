package org.springframework.samples.petclinic.reports;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Queries of the injected "reports" feature; each defect id is in docs/experiments/evaluation/ground-truth. */
public interface ReportRepository extends JpaRepository<ReportVisit, Integer> {

	// P-I1 parent: the 50 newest visits
	List<ReportVisit> findTop50ByOrderByIdDesc();

	// P-I1 child, called once per visit (N+1)
	@Query(value = "select p.name from pets p where p.id = ?1", nativeQuery = true)
	String petName(Integer petId);

	// P-I2 parent: a page of owners
	@Query(value = "select o.id from owners o order by o.id limit ?1 offset ?2", nativeQuery = true)
	List<Integer> ownerIds(int limit, int offset);

	// P-I2 child, called once per owner (N+1)
	@Query(value = "select count(*) from pets p where p.owner_id = ?1", nativeQuery = true)
	long petCount(Integer ownerId);

	// P-I3: selective filter on an unindexed column
	@Query(value = "select o.id, o.first_name, o.last_name from owners o where o.telephone = ?1", nativeQuery = true)
	List<Object[]> ownersByTelephone(String telephone);

	// P-C1 (control, not a defect): the filter keeps almost every row; an index cannot help
	@Query(value = "select count(*) from visits v where v.visit_date >= ?1", nativeQuery = true)
	long visitsSince(LocalDate from);

	// P-I5: the same query without parameters, called three times by one request
	@Query(value = "select t.id, t.name from types t order by t.name", nativeQuery = true)
	List<Object[]> petTypes();

	// P-I8: Page<> on a large table, so every page also counts all visits
	Page<ReportVisit> findAllByOrderByIdAsc(Pageable pageable);

	// P-I9: unbounded list
	List<ReportVisit> findByDateAfterOrderByDateAsc(LocalDate from);

	// P-I11: contains search with a leading wildcard
	@Query(value = "select o.id, o.last_name from owners o where o.last_name like '%' || ?1 || '%'", nativeQuery = true)
	List<Object[]> ownersContaining(String part);

	// P-I12: function on the indexed column (not sargable)
	@Query(value = "select o.id, o.last_name from owners o where lower(o.last_name) = lower(?1)", nativeQuery = true)
	List<Object[]> ownersByLowerName(String lastName);

}
