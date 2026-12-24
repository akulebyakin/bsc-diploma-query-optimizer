package io.github.akulebyakin.qopt.api.agent.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.agent.persistence.AgentKeyEntity;
import io.github.akulebyakin.qopt.api.agent.persistence.AgentKeyRepository;
import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.error.FieldErrorCode;
import io.github.akulebyakin.qopt.api.error.ProblemFactory;
import io.github.akulebyakin.qopt.api.project.service.ProjectAccess;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.reference.PlatformRole;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Personal agent keys (ADR 0063): a signed-in user creates, lists and revokes keys of the own account; the MCP endpoint
 * accepts a key with {@link #authenticate}. A key reads one project and lives {@link #LIFETIME}; its owner's roles are
 * and project access are read again at every request, so a removed role or membership or a deactivated account takes
 * effect at once.
 */
@Service
public class AgentKeyService {

    /** Lifetime of a key. */
    public static final Duration LIFETIME = Duration.ofDays(90);
    /** {@code last_used_at} is written at most this often per key. */
    static final Duration USE_RESOLUTION = Duration.ofMinutes(1);

    private static final Logger log = LoggerFactory.getLogger(AgentKeyService.class);

    private final AgentKeyRepository keys;
    private final ProjectAccess access;
    private final CurrentUser currentUser;
    private final Clock clock;

    public AgentKeyService(AgentKeyRepository keys, ProjectAccess access, CurrentUser currentUser, Clock clock) {
        this.keys = keys;
        this.access = access;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The signed-in user's keys, newest first (operation {@code listAgentKeys}). */
    @Transactional(readOnly = true)
    public List<AgentKeyView> list() {
        long userId = userId();
        Instant now = clock.instant();
        return keys.findWithProjectNames(userId).stream()
                .map(row -> view((AgentKeyEntity) row[0], (String) row[1], now)).toList();
    }

    /**
     * Creates a key of the signed-in user for one project and returns it once (operation {@code createAgentKey}).
     *
     * @throws ApiException {@code VALIDATION_FAILED} on {@code projectId} for an unknown project and
     *                      for one the user may not open (ADR 0073)
     */
    @Transactional
    public NewAgentKey create(String name, long projectId, AgentScope scope) {
        long userId = userId();
        String projectName = keys.projectName(projectId).filter(found -> access.mayOpen(projectId)).orElseThrow(() -> new ApiException(
                ErrorCode.VALIDATION_FAILED, null, Map.of(ProblemFactory.FIELD_ERRORS,
                List.of(new ProblemFactory.FieldErrorItem("projectId", FieldErrorCode.OUT_OF_RANGE)))));
        String key = AgentKeys.generate();
        Instant now = clock.instant();
        AgentKeyEntity entity = keys.saveAndFlush(new AgentKeyEntity(userId, projectId, name.strip(), scope.name(),
                AgentKeys.sha256(key), AgentKeys.hint(key), now, now.plus(LIFETIME)));
        log.info("Agent key {} created: user={} project={} scope={}", entity.getId(), userId, projectId, scope);
        return new NewAgentKey(view(entity, projectName, now), key);
    }

    /**
     * Revokes a key of the signed-in user (operation {@code revokeAgentKey}); revoking twice changes nothing.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown key or a key of another user
     */
    @Transactional
    public AgentKeyView revoke(long keyId) {
        long userId = userId();
        AgentKeyEntity entity = keys.findByIdAndUserId(keyId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "agent key " + keyId + " not found"));
        Instant now = clock.instant();
        entity.revoke(now);
        keys.flush();
        log.info("Agent key {} revoked by user {}", keyId, userId);
        return view(entity, keys.projectName(entity.getProjectId()).orElse(""), now);
    }

    /**
     * The caller of a key: empty for an unknown, revoked or expired key, and for an owner without an active account or
     * without any role or without access to the project. Records the use at most once a minute.
     */
    @Transactional
    public Optional<AgentPrincipal> authenticate(String key) {
        if (!AgentKeys.looksLikeKey(key)) {
            return Optional.empty();
        }
        Optional<AgentKeyEntity> found = keys.findByKeySha256(AgentKeys.sha256(key));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AgentKeyEntity entity = found.get();
        Instant now = clock.instant();
        if (entity.getRevokedAt() != null || !now.isBefore(entity.getExpiresAt())) {
            log.info("Agent key {} refused: {}", entity.getId(), entity.getRevokedAt() != null ? "revoked" : "expired");
            return Optional.empty();
        }
        List<PlatformRole> roles = keys.activeRoles(entity.getUserId());
        if (roles.isEmpty()) {
            log.info("Agent key {} refused: owner {} is deactivated or has no role", entity.getId(),
                    entity.getUserId());
            return Optional.empty();
        }
        if (!access.mayOpen(entity.getProjectId(), entity.getUserId(), roles.contains(PlatformRole.ADMINISTRATOR))) {
            log.info("Agent key {} refused: owner {} may not open project {}", entity.getId(), entity.getUserId(),
                    entity.getProjectId());
            return Optional.empty();
        }
        if (entity.getLastUsedAt() == null || entity.getLastUsedAt().plus(USE_RESOLUTION).isBefore(now)) {
            entity.markUsed(now);
        }
        return Optional.of(new AgentPrincipal(entity.getId(), entity.getUserId(), entity.getProjectId(),
                AgentScope.valueOf(entity.getScope()), EnumSet.copyOf(roles)));
    }

    private long userId() {
        return currentUser.id().orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "not signed in"));
    }

    static AgentKeyView view(AgentKeyEntity e, String projectName, Instant now) {
        AgentKeyView.Status status = e.getRevokedAt() != null ? AgentKeyView.Status.REVOKED
                : now.isBefore(e.getExpiresAt()) ? AgentKeyView.Status.ACTIVE : AgentKeyView.Status.EXPIRED;
        return new AgentKeyView(e.getId(), e.getName(), e.getProjectId(), projectName, AgentScope.valueOf(e.getScope()),
                e.getKeyHint(), e.getCreatedAt(), e.getExpiresAt(), e.getLastUsedAt(), e.getRevokedAt(), status);
    }
}
