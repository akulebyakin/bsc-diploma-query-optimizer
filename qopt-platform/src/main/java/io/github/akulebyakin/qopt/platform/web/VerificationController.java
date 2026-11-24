package io.github.akulebyakin.qopt.platform.web;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.akulebyakin.qopt.platform.security.PlatformUser;
import io.github.akulebyakin.qopt.platform.verification.VerificationAlreadyActiveException;
import io.github.akulebyakin.qopt.platform.verification.VerificationService;
import io.github.akulebyakin.qopt.platform.verification.VerificationService.Action;

import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Verification pages of issue #61 (UX specification 5.7-5.10): SCR-07 Verify suggestion, SCR-08 progress, SCR-09
 * result and the tech lead's decision, SCR-10 Suggestions and SCR-11 Verifications. Every action is checked here
 * again (section 3.3): starting needs Developer, Tech lead or DBA; deciding needs Tech lead.
 */
@Controller
@ServerPages
class VerificationController {

    static final int MIN_RUNS = 10;
    static final int MAX_RUNS = 50;
    static final int MAX_REASON = 500;
    static final int MIN_REJECT_REASON = 10;
    /** Neutral zone and variation limit of the verdict rule (ADR 0006, VerdictConfig defaults). */
    static final double NEUTRAL_LOWER = 0.95;
    static final double NEUTRAL_UPPER = 1.05;
    static final double CV_LIMIT = 0.10;
    private static final Set<String> DETAILS = Set.of("runs", "plans", "conditions", "meaning");

    private final VerificationService verifications;
    private final MessageSource messages;
    private final Labels labels;

    VerificationController(VerificationService verifications, MessageSource messages, Labels labels) {
        this.verifications = verifications;
        this.messages = messages;
        this.labels = labels;
    }

    private String msg(String id, Object... args) {
        return messages.getMessage("msg." + id, args, Locale.ENGLISH);
    }

    static boolean isTechLead(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_TECH_LEAD".equals(a.getAuthority()));
    }

    private static long userId(Authentication auth) {
        return auth.getPrincipal() instanceof PlatformUser u ? u.id() : 0;
    }

    private static void current(long projectId, HttpSession session) {
        session.setAttribute(ShellFactory.CURRENT_PROJECT, projectId);
    }

    // ------------------------------------------------------------------ SCR-07 Verify suggestion

    private VerificationService.Suggestion suggestion(long projectId, long recommendationId) {
        return verifications.suggestion(projectId, recommendationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void verifyForm(long projectId, VerificationService.Suggestion s, String runs, Long snapshotId,
                            Map<String, String> errors, String banner, Authentication auth, Model model) {
        List<VerificationService.Snapshot> snapshots = verifications.snapshots(projectId);
        long requests = verifications.workloadRequests(projectId, s.id());
        model.addAttribute("projectId", projectId);
        model.addAttribute("s", s);
        model.addAttribute("snapshots", snapshots);
        model.addAttribute("requests", requests);
        model.addAttribute("runs", runs);
        model.addAttribute("snapshotId", snapshotId != null ? snapshotId
                : snapshots.isEmpty() ? null : snapshots.getFirst().id());
        model.addAttribute("errors", errors);
        model.addAttribute("minRuns", MIN_RUNS);
        model.addAttribute("maxRuns", MAX_RUNS);
        boolean canVerify = ProblemsController.canVerify(auth);
        String block = !canVerify ? msg("ERR-08") : snapshots.isEmpty() ? msg("ERR-05")
                : s.changesData() ? msg("I-06") : null;
        model.addAttribute("blocked", block);
        model.addAttribute("blockedTone", s.changesData() && canVerify && !snapshots.isEmpty() ? "info" : "error");
        model.addAttribute("banner", banner);
        model.addAttribute("problemUrl", "/projects/" + projectId + "/problems/" + s.problemId());
    }

    @GetMapping("/projects/{projectId}/suggestions/{recommendationId}/verify")
    String verifyPage(@PathVariable long projectId, @PathVariable long recommendationId,
                      @RequestParam(required = false) Integer runs, HttpSession session, Authentication auth,
                      Model model) {
        current(projectId, session);
        VerificationService.Suggestion s = suggestion(projectId, recommendationId);
        int prefilled = runs != null && runs >= MIN_RUNS && runs <= MAX_RUNS ? runs : MIN_RUNS;
        verifyForm(projectId, s, String.valueOf(prefilled), null, Map.of(), null, auth, model);
        return "verify";
    }

    @PostMapping("/projects/{projectId}/suggestions/{recommendationId}/verify")
    String start(@PathVariable long projectId, @PathVariable long recommendationId,
                 @RequestParam(required = false) String runs, @RequestParam(required = false) Long snapshotId,
                 Authentication auth, HttpServletResponse response, Model model) {
        if (!ProblemsController.canVerify(auth)) {
            throw new AccessDeniedException("starting a verification needs Developer, Tech lead or DBA");
        }
        VerificationService.Suggestion s = suggestion(projectId, recommendationId);
        Map<String, String> errors = new LinkedHashMap<>();
        Integer n = null;
        if (runs == null || runs.isBlank()) {
            errors.put("runs", msg("V-07"));
        } else {
            try {
                n = Integer.valueOf(runs.strip());
            } catch (NumberFormatException e) {
                n = null;
            }
            if (n == null || n < MIN_RUNS || n > MAX_RUNS) {
                errors.put("runs", msg("V-08"));
            }
        }
        List<VerificationService.Snapshot> snapshots = verifications.snapshots(projectId);
        if (snapshots.isEmpty()) {
            errors.put("form", msg("ERR-05"));
        } else if (snapshotId == null || snapshots.stream().noneMatch(x -> x.id() == snapshotId)) {
            errors.put("snapshot", msg("V-09"));
        }
        if (verifications.workloadRequests(projectId, recommendationId) == 0) {
            errors.put("workload", msg("ERR-07"));
        }
        if (s.changesData()) {
            errors.put("form", msg("I-06"));
        }
        if (errors.isEmpty()) {
            try {
                long id = verifications.start(projectId, recommendationId, snapshotId, n, userId(auth));
                return "redirect:/projects/" + projectId + "/verifications/" + id;
            } catch (VerificationAlreadyActiveException e) {
                response.setStatus(HttpStatus.CONFLICT.value());
                verifyForm(projectId, s, runs, snapshotId, errors, msg("ERR-06"), auth, model);
                verifications.latestVerification(projectId, recommendationId)
                        .ifPresent(id -> model.addAttribute("activeId", id));
                return "verify";
            }
        }
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        verifyForm(projectId, s, runs, snapshotId, errors, errors.get("form"), auth, model);
        return "verify";
    }

    // ------------------------------------------------------------------ SCR-08 progress and SCR-09 result

    @GetMapping("/projects/{projectId}/verifications/{verificationId}")
    String verification(@PathVariable long projectId, @PathVariable long verificationId,
                        @RequestParam(required = false) String open,
                        @RequestParam(required = false) String finished,
                        HttpServletRequest request, HttpServletResponse response, HttpSession session,
                        Authentication auth, Model model) {
        VerificationService.Verification v = verifications.verification(projectId, verificationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String url = "/projects/" + projectId + "/verifications/" + verificationId;
        boolean poll = "progress".equals(request.getHeader("HX-Target"));
        if (poll && "DONE".equals(v.status())) {
            // the result replaces the progress page; the result page announces the verdict once
            response.setHeader("HX-Redirect", url + "?finished=1");
        }
        if (!poll) {
            current(projectId, session);
        }
        model.addAttribute("projectId", projectId);
        model.addAttribute("v", v);
        model.addAttribute("url", url);
        model.addAttribute("problemUrl", "/projects/" + projectId + "/problems/" + v.suggestion().problemId());
        model.addAttribute("verifyUrl", "/projects/" + projectId + "/suggestions/" + v.suggestion().id() + "/verify");
        model.addAttribute("canVerify", ProblemsController.canVerify(auth));
        if (!"DONE".equals(v.status())) {
            return poll ? "verification-progress :: progress" : "verification-progress";
        }
        Set<String> opened = open == null ? Set.of() : Arrays.stream(open.split(","))
                .filter(DETAILS::contains).collect(Collectors.toSet());
        model.addAttribute("opened", opened);
        model.addAttribute("finished", finished != null);
        model.addAttribute("history", verifications.history(v.suggestion().id()));
        model.addAttribute("techLead", isTechLead(auth));
        model.addAttribute("cvLimit", CV_LIMIT);
        model.addAttribute("neutralLower", NEUTRAL_LOWER);
        model.addAttribute("neutralUpper", NEUTRAL_UPPER);
        if (v.verdict() != null) {
            model.addAttribute("runChart", Charts.runs(v.runs(), v.metrics()));
            model.addAttribute("certainty", Charts.certainty(v.verdict(), NEUTRAL_LOWER, NEUTRAL_UPPER));
            model.addAttribute("sentence", labels.verdictSentence(v.verdict().code(), v.verdict().baselineCv(),
                    CV_LIMIT));
        }
        model.addAttribute("pageTitle", "Verification result");
        return "verification-result";
    }

    // ------------------------------------------------------------------ SCR-09 decision

    @PostMapping("/projects/{projectId}/suggestions/{recommendationId}/decision")
    String decide(@PathVariable long projectId, @PathVariable long recommendationId,
                  @RequestParam String action, @RequestParam String expectedStatus,
                  @RequestParam(required = false) String reason, @RequestParam long verificationId,
                  Authentication auth, RedirectAttributes flash) {
        if (!isTechLead(auth)) {
            throw new AccessDeniedException("decisions need the Tech lead role");
        }
        Action a;
        try {
            a = Action.valueOf(action.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String back = "redirect:/projects/" + projectId + "/verifications/" + verificationId;
        String text = reason == null ? "" : reason.strip();
        String error = null;
        if (text.length() > MAX_REASON) {
            error = msg("V-11", text.length());
        } else if (a == Action.REJECT && text.length() < MIN_REJECT_REASON) {
            error = msg("V-10");
        }
        if (error != null) {
            flash.addFlashAttribute("dialog", a.name().toLowerCase(Locale.ROOT));
            flash.addFlashAttribute("dialogError", error);
            flash.addFlashAttribute("reason", reason);
            return back;
        }
        try {
            verifications.decide(new VerificationService.Decision(projectId, recommendationId, a, expectedStatus,
                    text.isEmpty() ? null : text, userId(auth)));
            if (a == Action.ACCEPT) {
                flash.addFlashAttribute("toast", msg("S-04"));
            } else if (a == Action.REJECT) {
                flash.addFlashAttribute("toast", msg("S-05"));
            }
        } catch (VerificationService.DecisionNotAllowedException e) {
            flash.addFlashAttribute("decisionError", a == Action.ACCEPT ? msg("I-08") : e.getMessage());
        } catch (VerificationService.DecisionConflictException e) {
            String status = labels.recommendationStatus(e.currentStatus() == null ? "" : e.currentStatus()).label()
                    .toLowerCase(Locale.ROOT);
            flash.addFlashAttribute("decisionError", msg("ERR-09", status,
                    e.changedBy() == null ? "another user" : e.changedBy(), labels.date(e.changedAt())));
        }
        return back;
    }

    // ------------------------------------------------------------------ SCR-10 and SCR-11

    private static String allowed(String value, Set<String> allowed) {
        return value != null && allowed.contains(value) ? value : null;
    }

    @GetMapping("/projects/{projectId}/suggestions")
    String suggestions(@PathVariable long projectId, @RequestParam(required = false) String status,
                       @RequestParam(required = false) String kind, @RequestParam(required = false) String verdict,
                       HttpSession session, Model model) {
        current(projectId, session);
        String st = allowed(status, Set.of("UNVERIFIED", "VERIFIED", "ACCEPTED", "REJECTED"));
        String k = allowed(kind, Set.of("CREATE_INDEX", "N_PLUS_ONE_FIX", "QUERY_REWRITE"));
        String vd = allowed(verdict, Set.of("IMPROVES", "NEUTRAL", "DEGRADES", "INCONCLUSIVE"));
        model.addAttribute("projectId", projectId);
        model.addAttribute("status", st);
        model.addAttribute("kind", k);
        model.addAttribute("verdict", vd);
        model.addAttribute("filtered", st != null || k != null || vd != null);
        model.addAttribute("rows", verifications.suggestions(projectId, st, k, vd));
        return "suggestions";
    }

    @GetMapping("/projects/{projectId}/verifications")
    String verificationList(@PathVariable long projectId, HttpSession session, Model model) {
        current(projectId, session);
        model.addAttribute("projectId", projectId);
        model.addAttribute("rows", verifications.verifications(projectId));
        return "verifications";
    }
}
