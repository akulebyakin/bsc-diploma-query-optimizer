package io.github.raeperd.realworld.reports;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Queries of the injected "reports" feature; defect ids are in docs/experiments/evaluation/ground-truth. */
public interface ReportRepository extends JpaRepository<ReportComment, Long> {

    // R-I1 parent
    @Query(value = "select a.id from articles a order by a.id desc limit 20", nativeQuery = true)
    List<Long> newestArticleIds();

    // R-I1 child, once per article
    @Query(value = "select count(*) from article_favorites f where f.article_id = ?1", nativeQuery = true)
    long favoriteCount(Long articleId);

    // R-I2: parameterless, called three times per request
    @Query(value = "select t.tag_value from tags t order by t.tag_value", nativeQuery = true)
    List<String> allTagValues();

    // R-I5: unbounded
    @Query(value = "select c.id, c.body from comments c where c.created_at > ?1 order by c.created_at", nativeQuery = true)
    List<Object[]> commentsSince(Instant since);

    // R-I6: selective filter on an unindexed column
    @Query(value = "select a.id, a.title from articles a where a.created_at >= ?1 and a.created_at < ?2", nativeQuery = true)
    List<Object[]> articlesCreatedBetween(Instant from, Instant to);

    // R-I8: contains search with a leading wildcard
    @Query(value = "select a.id, a.title from articles a where a.title like '%' || ?1 || '%'", nativeQuery = true)
    List<Object[]> articlesWithTitleContaining(String part);

    // R-I9: function on the column
    @Query(value = "select u.id, u.name from users u where lower(u.email) = lower(?1)", nativeQuery = true)
    List<Object[]> usersByEmailIgnoringCase(String email);

    // R-I10: Page<> on a large table
    Page<ReportComment> findAllByOrderByIdAsc(Pageable pageable);

    // R-C1 (control): keeps almost every row
    @Query(value = "select count(*) from articles a where a.created_at >= ?1", nativeQuery = true)
    long articlesSince(Instant since);
}
