package io.github.akulebyakin.qopt.api.project.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.messaging.EventPublisher;
import io.github.akulebyakin.qopt.api.project.persistence.ConnectionFacts;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectOverview;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectRepository;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Projects (US7.1, SCR-02 to SCR-04), ported from {@code qopt-platform}'s {@code ProjectService}: list, registration
 * with a key shown once, connection status and key replacement. Who may open a project is {@link ProjectAccess}: the list
 * holds only the caller's projects, and the other operations are checked before the controller (ADR 0073). Log lines
 * carry ids only, never keys.
 */
@Service
@EnableConfigurationProperties(ProjectProperties.class)
public class ProjectService {

    /** Problem member of {@code PROJECT_NAME_TAKEN} (contract). */
    static final String PROJECT_NAME = "projectName";

    private static final Logger log = LoggerFactory.getLogger(ProjectService.class);

    private final ProjectRepository projects;
    private final ProjectAccess access;
    private final CurrentUser currentUser;
    private final EventPublisher events;
    private final ProjectProperties properties;
    private final Clock clock;

    public ProjectService(ProjectRepository projects, ProjectAccess access, CurrentUser currentUser,
            EventPublisher events, ProjectProperties properties, Clock clock) {
        this.projects = projects;
        this.access = access;
        this.currentUser = currentUser;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /** The projects the caller may open with their list figures (operation {@code listProjects}), one statement. */
    @Transactional(readOnly = true)
    public List<ProjectView> listProjects() {
        return projects.overview(access.userId(), currentUser.opensEveryProject()).stream().map(this::toView).toList();
    }

    /**
     * One project (operation {@code getProject}).
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id
     */
    @Transactional(readOnly = true)
    public ProjectView getProject(long projectId) {
        return projects.overviewOf(projectId, access.userId()).map(this::toView).orElseThrow(() -> notFound(projectId));
    }

    /**
     * Checks that a project exists, for the features that live inside a project (database copies, endpoints).
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id
     */
    @Transactional(readOnly = true)
    public void requireExists(long projectId) {
        if (!projects.existsById(projectId)) {
            throw notFound(projectId);
        }
    }

    /**
     * Registers a project of the caller, its owner, and returns the key once (operation {@code registerProject}).
     *
     * @param name 1 to 100 characters after stripping (validated by the request)
     * @throws ApiException {@code PROJECT_NAME_TAKEN} when the name is used in any letter case (ERR-03)
     */
    @Transactional
    public NewAccessKey register(String name) {
        String trimmed = name.strip();
        if (projects.existsByNameIgnoringCase(trimmed)) {
            throw nameTaken(trimmed);
        }
        String key = ProjectKeys.generate();
        ProjectEntity project;
        try {
            project = projects.newProject(trimmed, ProjectKeys.sha256(key), ProjectKeys.hint(key), clock.instant(),
                    currentUser.id().orElse(null));
        } catch (DataIntegrityViolationException e) {
            // registered at the same moment by someone else; a digest collision of 256 random bits is not expected
            throw nameTaken(trimmed);
        }
        log.info("Project {} registered", project.getId());
        ProjectView view = new ProjectView(project.getId(), project.getName(), project.getCreatedAt(), 0, 0, false,
                ConnectionState.WAITING, null, true);
        return new NewAccessKey(view, key, settings(key));
    }

    /**
     * Connection status (operation {@code getConnection}, polled by SCR-04).
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id
     */
    @Transactional(readOnly = true)
    public Connection connection(long projectId) {
        ConnectionFacts facts = projects.connection(projectId).orElseThrow(() -> notFound(projectId));
        ConnectionState state = ConnectionState.of(facts.lastSeenAt(), facts.lastDataAt(), facts.lastRejectedAt(),
                clock.instant());
        return new Connection(state, facts.tokenCreatedAt(), facts.firstQueryAt(), facts.queries(), facts.endpoints(),
                facts.tokenHint(), facts.tokenCreatedAt(), facts.lastSeenAt(), facts.lastDataAt(),
                state == ConnectionState.REJECTED ? facts.rejectedRequests() : 0, facts.replacedKeyHint());
    }

    /**
     * Replaces the key of a project (operation {@code createAccessKey}, C-02). The old key stops working at once: the
     * digest is replaced in this transaction and {@code ProjectKeyRotated} is published after the commit, so that
     * {@code qopt-ingest} evicts its cached digest.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown id, {@code FORBIDDEN} for a member who is neither the
     *                      owner nor an administrator
     */
    @Transactional
    public NewAccessKey createAccessKey(long projectId) {
        access.requireManager(projectId);
        ProjectEntity project = projects.findById(projectId).orElseThrow(() -> notFound(projectId));
        String key = ProjectKeys.generate();
        Instant now = clock.instant();
        projects.rememberReplacedKey(projectId, project.getTokenSha256(), project.getTokenHint());
        project.replaceKey(ProjectKeys.sha256(key), ProjectKeys.hint(key), now);
        projects.flush();
        events.publishAfterCommit(ProjectKeyRotated.of(now, projectId));
        log.info("Access key of project {} replaced", projectId);
        ProjectView view = projects.overviewOf(projectId, access.userId()).map(this::toView)
                .orElseThrow(() -> notFound(projectId));
        return new NewAccessKey(view, key, settings(key));
    }

    /** The four collector settings to paste into the application (SCR-03, UX specification). */
    List<String> settings(String key) {
        return List.of("qopt.enabled=true", "qopt.token=" + key, "qopt.collector-url=" + properties.collectorUrl(),
                "qopt.app-packages=<base package of your application>");
    }

    private ProjectView toView(ProjectOverview overview) {
        return new ProjectView(overview.id(), overview.name(), overview.registeredAt(), overview.queriesLast24h(),
                overview.openProblems(), overview.hasSnapshot(), ConnectionState.of(overview.lastSeenAt(),
                        overview.lastDataAt(), overview.lastRejectedAt(), clock.instant()), overview.lastDataAt(),
                overview.owned() || currentUser.isAdministrator());
    }

    private static ApiException notFound(long projectId) {
        return new ApiException(ErrorCode.NOT_FOUND, "no project " + projectId);
    }

    private static ApiException nameTaken(String name) {
        return new ApiException(ErrorCode.PROJECT_NAME_TAKEN, "project name already used",
                Map.of(PROJECT_NAME, name));
    }
}
