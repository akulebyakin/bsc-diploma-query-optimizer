package io.github.akulebyakin.qopt.ingest.key;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class ProjectKeyServiceTest {

    private static final String KEY = "k".repeat(43);

    private final ProjectKeyRepository repository = mock(ProjectKeyRepository.class);
    private final ProjectKeyService service = new ProjectKeyService(repository);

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
    void malformedKeyIsRefusedWithoutLookup() {
        assertThat(service.authenticate("short")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();
        verifyNoInteractions(repository);
    }
}
