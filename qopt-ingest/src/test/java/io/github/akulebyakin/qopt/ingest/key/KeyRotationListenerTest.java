package io.github.akulebyakin.qopt.ingest.key;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import io.github.akulebyakin.qopt.commons.events.ProjectKeyRotated;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class KeyRotationListenerTest {

    @Test
    void rotationClearsTheKeyCache(CapturedOutput output) {
        ProjectKeyRepository keys = mock(ProjectKeyRepository.class);
        new KeyRotationListener(keys).keyRotated(ProjectKeyRotated.of(Instant.now(), 5));
        verify(keys).evictAll();
        assertThat(output.getAll()).contains("Key cache cleared: project=5");
    }
}
