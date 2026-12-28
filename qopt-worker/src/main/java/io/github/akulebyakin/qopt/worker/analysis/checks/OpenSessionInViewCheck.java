package io.github.akulebyakin.qopt.worker.analysis.checks;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.reference.EndpointKind;
import io.github.akulebyakin.qopt.protocol.MappingReport;
import io.github.akulebyakin.qopt.protocol.MappingReport.Fetch;
import io.github.akulebyakin.qopt.worker.analysis.AnalysisRepository.FingerprintGroup;
import io.github.akulebyakin.qopt.worker.analysis.Problem.Fact;

/**
 * C17 {@code OPEN_SESSION_IN_VIEW} ({@code docs/checks/README.md}), found through the mapping report (ADR 0064)
 * instead of a collector change: Spring keeps the persistence context open while the view renders
 * ({@code OpenEntityManagerInViewInterceptor} registered, the Spring Boot default {@code spring.jpa.open-in-view=true}),
 * so lazy associations are loaded from templates and serializers, one statement at a time and outside any
 * transaction. One finding per application. A problem row needs a statement, so it is attached to the most expensive
 * SELECT of an HTTP endpoint; the interface and the report for agents do not show it, because the setting is not about
 * that query. Background work has no view, so an application without HTTP endpoints has no such finding.
 */
public final class OpenSessionInViewCheck implements MappingCheck {

    public static final String TYPE = "OPEN_SESSION_IN_VIEW";

    @Override
    public List<CheckFinding> check(MappingReport report, List<FingerprintGroup> groups,
                                    Map<String, Long> endpointTotals) {
        if (!report.openInView()) {
            return List.of();
        }
        // the setting keeps a session open for a request only, so background work is no evidence
        List<FingerprintGroup> http = groups.stream()
                .filter(g -> g.endpoint() != null && EndpointKind.of(g.endpoint()) == EndpointKind.HTTP).toList();
        return Mappings.costliest(http, g -> Mappings.read(g.sql())).map(g -> {
            long lazy = report.associations().stream().filter(a -> a.fetch() == Fetch.LAZY).count();
            long endpoints = http.stream().map(FingerprintGroup::endpoint).distinct().count();
            return List.of(new CheckFinding(TYPE, null, g.fingerprint(), g.sql(), g.calls(), g.durationNanos(), null,
                    g.location(), "spring.jpa.open-in-view", List.of(
                    Fact.of("setting", "Setting", "spring.jpa.open-in-view=true"),
                    Fact.of("evidence", "Seen as", "OpenEntityManagerInViewInterceptor is registered"),
                    Fact.of("lazy_associations", "Lazy associations that views can load", lazy),
                    Fact.of("endpoints", "HTTP endpoints traced", endpoints),
                    Fact.of("advice", "Fix", "Set spring.jpa.open-in-view=false and load what a view needs in the"
                            + " service, inside @Transactional: JOIN FETCH, @EntityGraph or a DTO projection."),
                    Fact.of("no_suggestion_reason", "Why no verified suggestion", Mappings.NO_SUGGESTION))));
        }).orElse(List.of());
    }
}
