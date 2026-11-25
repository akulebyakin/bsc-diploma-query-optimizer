package io.github.akulebyakin.qopt.platform.analysis;

import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisService;
import io.github.akulebyakin.qopt.worker.analysis.Problem;
import io.github.akulebyakin.qopt.worker.analysis.Recommendation;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Admin JSON API for analysis, problems (US5.1 data) and recommendations. */
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
class AnalysisController {

    private static final Set<String> TYPES = Set.of(Problem.N_PLUS_ONE, Problem.FULL_SCAN);
    private static final Set<String> KINDS = Set.of(Recommendation.CREATE_INDEX, Recommendation.N_PLUS_ONE_FIX);

    private final AnalysisService service;
    private final AnalysisRepository repository;

    AnalysisController(AnalysisService service, AnalysisRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    /** Runs the analysis synchronously and answers its summary. */
    @PostMapping("/analysis")
    AnalysisRun analyze(@PathVariable long projectId) {
        return service.analyze(projectId).orElseThrow(AnalysisController::notFound);
    }

    /** Summary of the latest analysis. */
    @GetMapping("/analysis")
    AnalysisRun latest(@PathVariable long projectId) {
        requireProject(projectId);
        return repository.latestRun(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no analysis yet"));
    }

    @GetMapping("/problems")
    List<Problem> problems(@PathVariable long projectId,
                           @RequestParam(required = false) String endpoint,
                           @RequestParam(required = false) String type,
                           @RequestParam(required = false) String status) {
        requireProject(projectId);
        return repository.problems(projectId, endpoint, upper(type, TYPES, "type"),
                upper(status, Set.of(Problem.OPEN, Problem.NOT_DETECTED), "status"));
    }

    @GetMapping("/recommendations")
    List<Recommendation> recommendations(@PathVariable long projectId,
                                         @RequestParam(required = false) Long problemId,
                                         @RequestParam(required = false) String kind,
                                         @RequestParam(required = false) String status) {
        requireProject(projectId);
        return repository.recommendations(projectId, problemId, upper(kind, KINDS, "kind"),
                upper(status, Set.of(Recommendation.UNVERIFIED), "status"));
    }

    private void requireProject(long projectId) {
        if (!repository.projectExists(projectId)) {
            throw notFound();
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown project");
    }

    private static String upper(String value, Set<String> allowed, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String upper = value.toUpperCase(Locale.ROOT);
        if (!allowed.contains(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown " + name);
        }
        return upper;
    }
}
