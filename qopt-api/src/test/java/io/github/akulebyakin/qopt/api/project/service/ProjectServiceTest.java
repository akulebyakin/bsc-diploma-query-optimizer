package io.github.akulebyakin.qopt.api.project.service;

import static io.github.akulebyakin.qopt.api.testsupport.Entities.entity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.messaging.EventPublisher;
import io.github.akulebyakin.qopt.api.project.persistence.ConnectionFacts;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectEntity;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectOverview;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectPart;
import io.github.akulebyakin.qopt.api.project.persistence.ProjectRepository;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;
import io.github.akulebyakin.qopt.commons.events.QoptEvent;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

class ProjectServiceTest {

    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    final ProjectRepository repository = mock(ProjectRepository.class);
    final CurrentUser currentUser = mock(CurrentUser.class);
    final EventPublisher events = mock(EventPublisher.class);
    final ProjectService service = new ProjectService(repository, new ProjectAccess(repository, currentUser), currentUser, events,
            new ProjectProperties(" https://qopt.example.org "), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void registrationStoresDigestHintAndCreatorAndReturnsTheKeyWithSettings() {
        when(currentUser.id()).thenReturn(Optional.of(7L));
        ProjectEntity saved = entity(ProjectEntity.class, "id", 3L, "name", "Shop", "createdAt", NOW);
        when(repository.newProject(eq("Shop"), any(), anyString(), eq(NOW), eq(7L))).thenReturn(saved);

        NewAccessKey key = service.register("  Shop ");

        ArgumentCaptor<byte[]> digest = ArgumentCaptor.forClass(byte[].class);
        ArgumentCaptor<String> hint = ArgumentCaptor.forClass(String.class);
        verify(repository).newProject(eq("Shop"), digest.capture(), hint.capture(), eq(NOW), eq(7L));
        assertThat(digest.getValue()).isEqualTo(ProjectKeys.sha256(key.accessKey()));
        assertThat(hint.getValue()).isEqualTo(ProjectKeys.hint(key.accessKey()));
        assertThat(key.project()).isEqualTo(new ProjectView(3L, "Shop", NOW, 0, 0, false, ConnectionState.WAITING, null, true));
        assertThat(key.settings()).containsExactly("qopt.enabled=true", "qopt.token=" + key.accessKey(),
                "qopt.collector-url=https://qopt.example.org", "qopt.app-packages=<base package of your application>");
        assertThat(key.toString()).doesNotContain(key.accessKey());
    }

    @Test
    void aTakenNameIsAConflictWithTheName() {
        when(repository.existsByNameIgnoringCase("Shop")).thenReturn(true);

        assertThatThrownBy(() -> service.register("Shop"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.PROJECT_NAME_TAKEN);
                    assertThat(e.properties()).containsEntry("projectName", "Shop");
                });
        verify(repository, never()).newProject(anyString(), any(), anyString(), any(), any());
    }

    @Test
    void aConcurrentRegistrationOfTheSameNameIsAConflictToo() {
        when(currentUser.id()).thenReturn(Optional.empty());
        when(repository.newProject(anyString(), any(), anyString(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("project_name_lower_uq"));

        assertThatThrownBy(() -> service.register("Shop"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.PROJECT_NAME_TAKEN));
    }

    @Test
    void aNewKeyIsPublishedAsProjectKeyRotatedAfterCommit() {
        ProjectEntity project = entity(ProjectEntity.class, "id", 5L, "name", "Shop",
                "tokenSha256", new byte[32], "tokenHint", "abcd", "tokenCreatedAt", NOW.minusSeconds(60));
        when(repository.findById(5L)).thenReturn(Optional.of(project));
        when(currentUser.id()).thenReturn(Optional.of(7L));
        when(repository.access(ProjectPart.PROJECT, 5L, 7L, false)).thenReturn(Optional.of(true));
        when(repository.overviewOf(5L, 7L)).thenReturn(Optional.of(new ProjectOverview(5L, "Shop", NOW, 12, 3, true, null, null, null, true)));

        NewAccessKey key = service.createAccessKey(5L);

        assertThat(project.getTokenSha256()).isEqualTo(ProjectKeys.sha256(key.accessKey()));
        assertThat(project.getTokenHint()).isEqualTo(ProjectKeys.hint(key.accessKey()));
        assertThat(project.getTokenCreatedAt()).isEqualTo(NOW);
        verify(repository).rememberReplacedKey(5L, new byte[32], "abcd");
        verify(repository).flush();
        ArgumentCaptor<QoptEvent> event = ArgumentCaptor.forClass(QoptEvent.class);
        verify(events).publishAfterCommit(event.capture());
        assertThat(event.getValue()).isInstanceOfSatisfying(ProjectKeyRotated.class, rotated -> {
            assertThat(rotated.projectId()).isEqualTo(5L);
            assertThat(rotated.occurredAt()).isEqualTo(NOW);
        });
        assertThat(key.project()).isEqualTo(new ProjectView(5L, "Shop", NOW, 12, 3, true, ConnectionState.WAITING, null, true));
    }

    @Test
    void aMemberWhoIsNotTheOwnerGetsNoNewKey() {
        when(currentUser.id()).thenReturn(Optional.of(8L));
        when(repository.access(ProjectPart.PROJECT, 5L, 8L, false)).thenReturn(Optional.of(false));

        assertThatThrownBy(() -> service.createAccessKey(5L)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        verify(repository, never()).findById(any());
    }

    @Test
    void unknownProjectsAreNotFound() {
        when(repository.findById(9L)).thenReturn(Optional.empty());
        when(repository.overviewOf(9L, -1L)).thenReturn(Optional.empty());
        when(repository.connection(9L)).thenReturn(Optional.empty());
        when(repository.existsById(9L)).thenReturn(false);

        for (Runnable call : List.<Runnable>of(() -> service.getProject(9L), () -> service.connection(9L),
                () -> service.createAccessKey(9L), () -> service.requireExists(9L))) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        verify(events, never()).publishAfterCommit(any());
    }

    @Test
    void theConnectionStateComesFromTheContactTimes() {
        Instant first = NOW.minusSeconds(3600);
        Instant last = NOW.minusSeconds(30);
        when(repository.connection(4L)).thenReturn(Optional.of(
                new ConnectionFacts("ab_-", NOW, first, 10, 2, last, last, null, 0, null)));
        when(repository.connection(6L)).thenReturn(Optional.of(
                new ConnectionFacts(null, NOW, null, 0, 0, null, null, null, 0, null)));
        when(repository.connection(7L)).thenReturn(Optional.of(
                new ConnectionFacts(null, NOW, first, 10, 2, first, first, NOW.minusSeconds(5), 3, "wxyz")));

        assertThat(service.connection(4L)).isEqualTo(
                new Connection(ConnectionState.LIVE, NOW, first, 10, 2, "ab_-", NOW, last, last, 0, null));
        assertThat(service.connection(6L).state()).isEqualTo(ConnectionState.WAITING);
        assertThat(service.connection(7L)).satisfies(c -> {
            assertThat(c.state()).isEqualTo(ConnectionState.REJECTED);
            assertThat(c.rejectedRequests()).isEqualTo(3);
            assertThat(c.replacedKeyHint()).isEqualTo("wxyz");
        });
    }

    @Test
    void listAndGetMapTheOverview() {
        Instant old = NOW.minusSeconds(3600);
        ProjectOverview row = new ProjectOverview(1L, "A", NOW, 4, 1, false, old, old, null, false);
        when(currentUser.id()).thenReturn(Optional.of(7L));
        when(repository.overview(7L, false)).thenReturn(List.of(row));
        when(repository.overviewOf(1L, 7L)).thenReturn(Optional.of(row));
        when(repository.existsById(1L)).thenReturn(true);

        assertThat(service.listProjects()).containsExactly(new ProjectView(1L, "A", NOW, 4, 1, false, ConnectionState.SILENT, old, false));
        assertThat(service.getProject(1L).name()).isEqualTo("A");
        service.requireExists(1L);
    }

    @Test
    void withoutACollectorUrlTheSettingsShowAPlaceholder() {
        ProjectService unconfigured = new ProjectService(repository, new ProjectAccess(repository, currentUser), currentUser, events, new ProjectProperties(""),
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(unconfigured.settings("k")).contains("qopt.collector-url=<platform address>");
    }
}
