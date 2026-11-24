package io.github.akulebyakin.qopt.platform.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.analysis.AnalysisRepository;
import io.github.akulebyakin.qopt.platform.analysis.AnalysisRun;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser.Filter;
import io.github.akulebyakin.qopt.platform.analysis.ProblemBrowser.Sort;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * SCR-05 Problems and SCR-06 Problem details (UX specification 5.5, 5.6; issue #60). Filters and sort are GET
 * parameters, so the address can be shared and Back works. htmx requests that target {@code #problem-workspace}
 * get only the table and the detail pane; everything else gets the full page.
 */
@Controller
@ServerPages
class ProblemsController {

    static final String WORKSPACE = "problem-workspace";
    private static final Map<String, Integer> PERIODS = Map.of("24h", 1, "7d", 7, "30d", 30);
    private static final Map<String, String> PERIOD_TEXT = Map.of("24h", "24 hours", "7d", "7 days", "30d", "30 days");
    private static final List<String> TYPES = List.of("N_PLUS_ONE", "FULL_SCAN");
    private static final List<String> STATUSES = List.of("OPEN", "NOT_DETECTED");
    private static final List<String> VERIFY_ROLES = List.of("ROLE_DEVELOPER", "ROLE_TECH_LEAD", "ROLE_DBA");
    private static final Logger log = LoggerFactory.getLogger(ProblemsController.class);

    /** Filter values as given in the address; {@code status} "all" means every status, null means the default Open. */
    public record Params(String endpoint, String type, String status, String period, String sort, Long selected) {

        public Filter filter() {
            String st = status == null ? "OPEN" : "all".equals(status) ? null : status;
            return new Filter(endpoint, type, st, PERIODS.get(period), "calls".equals(sort) ? Sort.CALLS : Sort.SHARE);
        }

        /** A filter the user set (the default status Open and the period do not count): empty means E-04. */
        public boolean narrowed() {
            return endpoint != null || type != null || status != null;
        }

        public boolean anyFilter() {
            return endpoint != null || type != null || status != null || !"24h".equals(period);
        }

        /** Address of the list with these values, changed by the given name/value pairs (null removes). */
        public String url(long projectId, Object... changes) {
            Map<String, Object> values = new java.util.LinkedHashMap<>();
            values.put("endpoint", endpoint);
            values.put("type", type);
            values.put("status", status);
            values.put("period", "24h".equals(period) ? null : period);
            values.put("sort", "share".equals(sort) ? null : sort);
            values.put("selected", selected);
            for (int i = 0; i < changes.length; i += 2) {
                values.put((String) changes[i], changes[i + 1]);
            }
            UriComponentsBuilder b = UriComponentsBuilder.fromPath("/projects/{p}/problems");
            values.forEach((k, v) -> {
                if (v != null) {
                    b.queryParam(k, v);
                }
            });
            return b.buildAndExpand(projectId).encode().toUriString();
        }
    }

    /** Everything SCR-06 shows, for the pane and the full page. */
    public record Detail(ProblemBrowser.Row row, ProblemBrowser.RequestStrip strip, int threshold,
                  List<ProblemBrowser.Suggestion> suggestions) {
    }

    private final ProblemBrowser problems;
    private final AnalysisRepository analysis;
    private final MessageSource messages;

    private final Labels labels;

    ProblemsController(ProblemBrowser problems, AnalysisRepository analysis, MessageSource messages, Labels labels) {
        this.labels = labels;
        this.problems = problems;
        this.analysis = analysis;
        this.messages = messages;
    }

    private String msg(String id, Object... args) {
        return messages.getMessage("msg." + id, args, Locale.ENGLISH);
    }

    private static String allowed(String value, List<String> allowed) {
        return value != null && allowed.contains(value) ? value : null;
    }

    private void requireProject(long projectId, HttpSession session) {
        if (!analysis.projectExists(projectId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        session.setAttribute(ShellFactory.CURRENT_PROJECT, projectId);
    }

    static boolean canVerify(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> VERIFY_ROLES.contains(a.getAuthority()));
    }

    @GetMapping("/projects/{projectId}/problems")
    String list(@PathVariable long projectId,
                @RequestParam(required = false) String endpoint,
                @RequestParam(required = false) String type,
                @RequestParam(required = false) String status,
                @RequestParam(required = false) String period,
                @RequestParam(required = false) String sort,
                @RequestParam(required = false) Long selected,
                HttpServletRequest request, HttpSession session, Authentication auth, Model model) {
        Params params = new Params(endpoint == null || endpoint.isBlank() ? null : endpoint,
                allowed(type, TYPES), "all".equals(status) ? "all" : allowed(status, STATUSES),
                period != null && PERIODS.containsKey(period) ? period : "24h", "calls".equals(sort) ? "calls" : "share", selected);
        model.addAttribute("projectId", projectId);
        model.addAttribute("params", params);
        model.addAttribute("subtitle", "Found in queries collected in the last " + PERIOD_TEXT.get(params.period()));
        model.addAttribute("canVerify", canVerify(auth));
        model.addAttribute("htmx", request.getHeader("HX-Request") != null);
        try {
            requireProject(projectId, session);
            List<ProblemBrowser.Row> rows = problems.list(projectId, params.filter());
            model.addAttribute("rows", rows);
            List<String> endpoints = new ArrayList<>(problems.endpoints(projectId));
            if (params.endpoint() != null && !endpoints.contains(params.endpoint())) {
                endpoints.addFirst(params.endpoint());
            }
            model.addAttribute("endpoints", endpoints);
            if (rows.isEmpty()) {
                String empty = !problems.hasStatements(projectId) ? "E-03"
                        : params.narrowed() ? "E-04" : "E-05";
                model.addAttribute("emptyId", empty);
                model.addAttribute("emptyMessage", msg(empty));
            }
            Optional<AnalysisRun> run = analysis.latestRun(projectId);
            model.addAttribute("noDatabaseCopy",
                    run.map(r -> AnalysisRun.SKIPPED.equals(r.fullScanStatus())).orElse(false));
            if (selected != null) {
                detail(projectId, selected, run).ifPresent(d -> model.addAttribute("detail", d));
            }
        } catch (DataAccessException e) {
            log.warn("Problems of project {} could not be loaded", projectId, e);
            model.addAttribute("loadError", msg("ERR-11"));
            model.addAttribute("endpoints", params.endpoint() == null ? List.of() : List.of(params.endpoint()));
        }
        if (WORKSPACE.equals(request.getHeader("HX-Target"))) {
            return "problems :: workspace";
        }
        return "problems";
    }

    @GetMapping("/projects/{projectId}/problems/{problemId}")
    String details(@PathVariable long projectId, @PathVariable long problemId,
                   @RequestParam(required = false) String back, HttpSession session, Authentication auth,
                   Model model) {
        requireProject(projectId, session);
        Detail detail = detail(projectId, problemId, analysis.latestRun(projectId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("projectId", projectId);
        model.addAttribute("detail", detail);
        model.addAttribute("pageTitle", labels.title(detail.row()));
        model.addAttribute("canVerify", canVerify(auth));
        // the breadcrumb returns to the list with its filters; only an address of this project's list is accepted
        String list = "/projects/" + projectId + "/problems";
        model.addAttribute("backUrl", back != null && (back.equals(list) || back.startsWith(list + "?")) ? back : list);
        return "problem";
    }

    private Optional<Detail> detail(long projectId, long problemId, Optional<AnalysisRun> run) {
        return problems.problem(projectId, problemId).map(row -> new Detail(row,
                row.nPlusOne() ? problems.requestStrip(projectId, problemId) : null,
                run.map(AnalysisRun::nPlusOneThreshold).orElse(0),
                problems.suggestions(projectId, problemId)));
    }
}
