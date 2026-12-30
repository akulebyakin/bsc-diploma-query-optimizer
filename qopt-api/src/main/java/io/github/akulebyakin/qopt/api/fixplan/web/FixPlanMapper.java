package io.github.akulebyakin.qopt.api.fixplan.web;

import io.github.akulebyakin.qopt.api.fixplan.service.FixPlanView;
import io.github.akulebyakin.qopt.api.fixplan.service.LiveCheck;
import io.github.akulebyakin.qopt.api.fixplan.service.PullRequestView;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.EndpointLoad;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.FixPlan;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.MergedPullRequest;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.PlannedFix;
import io.github.akulebyakin.qopt.api.fixplan.web.dto.PullRequest;
import io.github.akulebyakin.qopt.api.suggestion.web.SuggestionMapper;

/** Maps the fix plan to the contract's DTOs (hand-written, ADR 0021). */
final class FixPlanMapper {

    private FixPlanMapper() {
    }

    static FixPlan toPlan(FixPlanView view) {
        return new FixPlan(view.fixes().stream().map(FixPlanMapper::toFix).toList(), view.instructions(),
                view.repository(), view.applicationUrl(), toPullRequest(view.pullRequest()));
    }

    private static PullRequest toPullRequest(PullRequestView p) {
        return p == null ? null : new PullRequest(p.status(), p.failure(), p.checks(), p.number(), p.url(), p.startedAt(),
                p.startedBy(), p.fixIds());
    }

    private static PlannedFix toFix(io.github.akulebyakin.qopt.api.fixplan.service.PlannedFix fix) {
        return new PlannedFix(fix.id(), fix.problemId(), fix.problemTitle(), fix.title(),
                fix.suggestion() == null ? null : SuggestionMapper.toSummary(fix.suggestion().summary()), fix.step(),
                fix.change(), fix.endpoint(), fix.placeInCode(),
                fix.suggestion() == null ? null : fix.suggestion().runningVerificationId(), fix.addedAt(),
                fix.codeChangedAt(), fix.codeChangedBy(), fix.restartedAt(), fix.mergedPull() == null ? null
                        : new MergedPullRequest(fix.mergedPull().number(), fix.mergedPull().url()), fix.fixedAt(), fix.lostAt(),
                toLoad(fix.live().before()), toLoad(fix.live().after()), toLoad(fix.now()), fix.live().result(),
                fix.live().seen(), fix.live().needed(), fix.live().measure());
    }

    private static EndpointLoad toLoad(LiveCheck.Load load) {
        return load == null ? null : new EndpointLoad(load.requests(), load.queriesPerRequest(),
                load.problemQueriesPerRequest(), load.problemQueryMs(), load.heldMedianMs(), load.heldMaxMs());
    }
}
