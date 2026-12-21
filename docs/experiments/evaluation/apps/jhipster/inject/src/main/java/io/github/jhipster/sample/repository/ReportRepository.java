package io.github.jhipster.sample.repository;

import io.github.jhipster.sample.domain.BankAccount;
import io.github.jhipster.sample.domain.Operation;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Queries of the injected "reports" feature; defect ids are in docs/experiments/evaluation/ground-truth. */
public interface ReportRepository extends JpaRepository<Operation, Long> {
    // J-I1 parent
    @Query(value = "select o.id, o.bank_account_id from operation o order by o.id desc limit 20", nativeQuery = true)
    List<Object[]> newestOperations();

    // J-I1 child, once per operation
    @Query(value = "select b.name from bank_account b where b.id = ?1", nativeQuery = true)
    String accountName(Long bankAccountId);

    // J-I2: parameterless, three times per request
    @Query(value = "select l.id, l.label from label l order by l.label", nativeQuery = true)
    List<Object[]> labels();

    // J-I5: unbounded
    @Query(value = "select o.id, o.amount from operation o where o.date > ?1 order by o.date", nativeQuery = true)
    List<Object[]> operationsSince(Instant since);

    // J-I6: selective filter on an unindexed column
    @Query(value = "select o.id, o.amount from operation o where o.description = ?1", nativeQuery = true)
    List<Object[]> operationsByDescription(String description);

    // J-I8: leading wildcard
    @Query(value = "select b.id, b.name from bank_account b where b.name like '%' || ?1 || '%'", nativeQuery = true)
    List<Object[]> accountsContaining(String part);

    // J-I9: function on the column
    @Query(value = "select o.id, o.amount from operation o where lower(o.description) = lower(?1)", nativeQuery = true)
    List<Object[]> operationsByDescriptionIgnoringCase(String description);

    // J-C1 (control)
    @Query(value = "select count(*) from operation o where o.date >= ?1", nativeQuery = true)
    long operationsSinceCount(Instant since);

    // J-I10: Page<> over all bank accounts
    @Query(value = "select b from BankAccount b order by b.id", countQuery = "select count(b) from BankAccount b")
    Page<BankAccount> accountPage(Pageable pageable);
}
