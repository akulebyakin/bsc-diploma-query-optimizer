package io.github.akulebyakin.qopt.api.project.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import io.github.akulebyakin.qopt.api.project.service.Connection;
import io.github.akulebyakin.qopt.api.project.service.NewAccessKey;
import io.github.akulebyakin.qopt.api.project.service.ProjectMemberView;
import io.github.akulebyakin.qopt.api.project.service.ProjectView;
import io.github.akulebyakin.qopt.api.project.web.dto.ConnectionStatus;
import io.github.akulebyakin.qopt.api.project.web.dto.ProjectMember;
import io.github.akulebyakin.qopt.api.project.web.dto.ProjectSummary;
import io.github.akulebyakin.qopt.api.project.web.dto.RegisteredProject;

/** Maps service records of the project feature to the contract's DTOs (hand-written, ADR 0021). Times in UTC. */
final class ProjectMapper {

    private ProjectMapper() {
    }

    static ProjectSummary toSummary(ProjectView project) {
        return new ProjectSummary(project.id(), project.name(), project.queriesLast24h(), project.openProblems(),
                utc(project.registeredAt()), project.hasSnapshot(), project.connection().name(),
                utc(project.lastDataAt()), project.canManage());
    }

    static List<ProjectSummary> toSummaries(List<ProjectView> projects) {
        return projects.stream().map(ProjectMapper::toSummary).toList();
    }

    static RegisteredProject toRegistered(NewAccessKey key) {
        return new RegisteredProject(toSummary(key.project()), key.accessKey(), key.settings());
    }

    static ConnectionStatus toStatus(Connection connection) {
        return new ConnectionStatus(connection.state().name(), utc(connection.waitingSince()),
                utc(connection.firstQueryAt()), connection.queries(), connection.endpoints(), connection.tokenHint(),
                utc(connection.tokenCreatedAt()), utc(connection.lastSeenAt()), utc(connection.lastDataAt()),
                connection.rejectedRequests(), connection.replacedKeyHint());
    }

    static ProjectMember toMember(ProjectMemberView member) {
        return new ProjectMember(member.userId(), member.displayName(), member.email(), member.owner(),
                utc(member.addedAt()));
    }

    static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
