package io.github.raeperd.realworld.reports;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Injected defects for the evaluation (docs/experiments/evaluation); ids match the ground-truth file. */
@RestController
class ReportController {

    private final ReportRepository reports;
    private final ArticleViewRepository views;

    ReportController(ReportRepository reports, ArticleViewRepository views) {
        this.reports = reports;
        this.views = views;
    }

    @GetMapping("/reports/favorite-counts") // R-I1
    public Map<Long, Long> favoriteCounts() {
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Long id : reports.newestArticleIds()) {
            counts.put(id, reports.favoriteCount(id));
        }
        return counts;
    }

    @GetMapping("/reports/tag-cloud") // R-I2
    public Map<String, Integer> tagCloud() {
        Map<String, Integer> d = new LinkedHashMap<>();
        d.put("sidebar", reports.allTagValues().size());
        d.put("cloud", reports.allTagValues().size());
        d.put("footer", reports.allTagValues().size());
        return d;
    }

    @PostMapping("/reports/comments/import") // R-I3
    @Transactional
    public int importComments(@RequestParam long articleId, @RequestParam long authorId,
                              @RequestParam(defaultValue = "20") int n) {
        for (int i = 0; i < n; i++) {
            reports.save(new ReportComment(authorId, articleId, "imported comment " + i));
        }
        return n;
    }

    @PostMapping("/reports/views/import") // R-I4
    @Transactional
    public int importViews(@RequestParam long articleId, @RequestParam(defaultValue = "20") int n) {
        for (int i = 0; i < n; i++) {
            views.save(new ArticleView(articleId, "import"));
        }
        return n;
    }

    @GetMapping("/reports/comments-since") // R-I5
    public int commentsSince(@RequestParam String since) {
        return reports.commentsSince(Instant.parse(since)).size();
    }

    @GetMapping("/reports/articles-on") // R-I6
    public int articlesOn(@RequestParam String day) {
        Instant from = Instant.parse(day + "T00:00:00Z");
        return reports.articlesCreatedBetween(from, from.plus(1, ChronoUnit.DAYS)).size();
    }

    @GetMapping("/reports/articles-containing") // R-I8
    public int articlesContaining(@RequestParam String part) {
        return reports.articlesWithTitleContaining(part).size();
    }

    @GetMapping("/reports/users-by-email") // R-I9
    public int usersByEmail(@RequestParam String email) {
        return reports.usersByEmailIgnoringCase(email).size();
    }

    @GetMapping("/reports/comments") // R-I10
    public int commentsPage(@RequestParam(defaultValue = "0") int page) {
        return reports.findAllByOrderByIdAsc(PageRequest.of(page, 20)).getNumberOfElements();
    }

    @GetMapping("/reports/articles-since-count") // R-C1 (control)
    public long articlesSinceCount(@RequestParam String since) {
        return reports.articlesSince(Instant.parse(since));
    }
}
