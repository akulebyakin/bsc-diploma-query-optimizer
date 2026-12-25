package io.github.akulebyakin.qopt.api.snapshot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import io.github.akulebyakin.qopt.api.error.ApiException;
import io.github.akulebyakin.qopt.api.project.service.ProjectService;
import io.github.akulebyakin.qopt.api.security.CurrentUser;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRepository;
import io.github.akulebyakin.qopt.api.snapshot.persistence.SnapshotRow;
import io.github.akulebyakin.qopt.api.testsupport.NoTransactions;
import io.github.akulebyakin.qopt.api.testsupport.SnapshotFolder;
import io.github.akulebyakin.qopt.commons.error.ErrorCode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.util.unit.DataSize;

class SnapshotServiceTest {

    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path folder;

    final SnapshotRepository repository = mock(SnapshotRepository.class);
    final ProjectService projects = mock(ProjectService.class);
    final CurrentUser currentUser = mock(CurrentUser.class);
    final UploadStore uploads = mock(UploadStore.class);
    final NoTransactions transactions = new NoTransactions();
    SnapshotService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new SnapshotService(repository, projects, currentUser, properties(folder.toString()), uploads,
                CLOCK, transactions);
        Files.write(folder.resolve("shop.dump"), SnapshotFolder.header("18.0"));
        when(currentUser.id()).thenReturn(Optional.of(5L));
    }

    @Test
    void aRegisteredFileIsReturnedAsTheListShowsIt() {
        SnapshotRow row = new SnapshotRow(9L, "shop.dump", "18.0", 100L, NOW, "D. B.", null);
        when(repository.register(eq(1L), eq("shop.dump"), anyString(), anyLong(), eq("18.0"), isNull(), eq(5L)))
                .thenReturn(9L);
        when(repository.findRow(9L)).thenReturn(Optional.of(row));

        assertThat(service.add(1L, "shop.dump"))
                .isEqualTo(new SnapshotView(9L, "shop.dump", "18.0", 100L, NOW, "D. B.", false));
        assertThat(transactions.commits()).isEqualTo(1);
    }

    @Test
    void aKnownDigestIsAConflictBeforeTheInsert() {
        when(repository.existsFile(eq(1L), anyString())).thenReturn(true);

        expect(() -> service.add(1L, "shop.dump"), ErrorCode.SNAPSHOT_EXISTS);
        verify(repository, never()).register(anyLong(), anyString(), anyString(), anyLong(), anyString(), any(), any());
        assertThat(transactions.rollbacks()).isEqualTo(1);
    }

    @Test
    void aConcurrentInsertOfTheSameFileIsAConflict() {
        when(repository.register(anyLong(), anyString(), anyString(), anyLong(), anyString(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("database_snapshot_file_uq"));

        expect(() -> service.add(1L, "shop.dump"), ErrorCode.SNAPSHOT_EXISTS);
    }

    @Test
    void anUnknownProjectIsCheckedFirst() {
        doThrow(new ApiException(ErrorCode.NOT_FOUND, "no project")).when(projects).requireExists(7L);

        expect(() -> service.add(7L, "missing.dump"), ErrorCode.NOT_FOUND);
        expect(() -> service.list(7L, true), ErrorCode.NOT_FOUND);
    }

    @Test
    void theListTellsWhetherAFolderIsConfigured() {
        when(repository.findRows(1L)).thenReturn(List.of(new SnapshotRow(2L, "a.dump", "16.1", 1L, NOW, null, null)));
        SnapshotService withoutFolder = new SnapshotService(repository, projects, currentUser,
                properties("  "), uploads, CLOCK, transactions);

        assertThat(service.list(1L, true).folderConfigured()).isTrue();
        assertThat(service.list(1L, true).items()).extracting(SnapshotView::registeredBy).containsNull();
        assertThat(withoutFolder.list(1L, true).folderConfigured()).isFalse();
        assertThat(properties(null).folder()).isEmpty();
    }

    @Test
    void theUploadedFileIsErasedOnlyAfterTheCopyIsMarkedDeleted() {
        when(repository.findRows(1L)).thenReturn(List.of(
                new SnapshotRow(2L, "a.dump", "16.1", 1L, NOW, null, "stored.dump"),
                new SnapshotRow(3L, "b.dump", "16.1", 1L, NOW, null, null)));

        expect(() -> service.delete(1L, 2L), ErrorCode.SNAPSHOT_IN_USE);
        verify(uploads, never()).deleteStored(anyString());

        when(repository.markDeleted(anyLong(), eq(NOW), any())).thenReturn(1);
        service.delete(1L, 3L);
        verify(uploads, never()).deleteStored(anyString());
        service.delete(1L, 2L);
        verify(uploads).deleteStored("stored.dump");
        expect(() -> service.delete(1L, 4L), ErrorCode.NOT_FOUND);
    }

    private static SnapshotProperties properties(String dir) {
        return new SnapshotProperties(dir, null, null, DataSize.ofGigabytes(2), DataSize.ofMegabytes(8),
                DataSize.ofGigabytes(5), Duration.ofHours(24));
    }

    private static void expect(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
