package io.github.akulebyakin.qopt.ingest.key;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import io.github.akulebyakin.qopt.ingest.contact.CollectorContactRepository;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

class ProjectKeyServiceTest {

    private static final String KEY = "k".repeat(43);

    private final ProjectKeyRepository repository = mock(ProjectKeyRepository.class);
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private final CollectorContactRepository contacts = mock(CollectorContactRepository.class);
    private final ProjectKeyService service = new ProjectKeyService(repository, contacts,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void knownKeyGivesItsProjectByDigest() {
        when(repository.findProjectId(ProjectKeys.digestHex(KEY))).thenReturn(7L);
        assertThat(service.authenticate(KEY)).hasValue(7);
    }

    @Test
    void unknownKeyGivesNothing() {
        when(repository.findProjectId(ProjectKeys.digestHex(KEY))).thenReturn(null);
        assertThat(service.authenticate(KEY)).isEmpty();
    }

    @Test
    void unknownKeyIsCountedAsAPossiblyReplacedKey() {
        when(repository.findProjectId(ProjectKeys.digestHex(KEY))).thenReturn(null);
        service.authenticate(KEY);
        verify(contacts).rejected(ProjectKeys.digestHex(KEY), NOW);
    }

    @Test
    void failedCountingStillRefusesQuietly() {
        when(repository.findProjectId(ProjectKeys.digestHex(KEY))).thenReturn(null);
        when(contacts.rejected(ProjectKeys.digestHex(KEY), NOW)).thenThrow(new QueryTimeoutException("x"));
        assertThat(service.authenticate(KEY)).isEmpty();
    }

    @Test
    void knownKeyIsNotCounted() {
        when(repository.findProjectId(ProjectKeys.digestHex(KEY))).thenReturn(7L);
        service.authenticate(KEY);
        verifyNoInteractions(contacts);
    }

    @Test
    void malformedKeyIsRefusedWithoutLookup() {
        assertThat(service.authenticate("short")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();
        verifyNoInteractions(repository, contacts);
    }
}
