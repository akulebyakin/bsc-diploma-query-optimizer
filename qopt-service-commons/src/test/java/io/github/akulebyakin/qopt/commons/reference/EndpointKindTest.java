package io.github.akulebyakin.qopt.commons.reference;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The same names as {@code DatabaseRulesIT.endpointKindIsComputedFromTheName}. */
class EndpointKindTest {

    @ParameterizedTest
    @CsvSource({"GET /owners,HTTP,request", "[unmatched],HTTP,request", "ACTIVITY OrderWorkflow/Ship,ACTIVITY,run",
        "JOB InvoiceJob.send,JOB,run", "KAFKA A.b,LISTENER,run", "RABBIT A.b,LISTENER,run", "JMS A.b,LISTENER,run",
        "ASYNC A.b,ASYNC,run", "OTHER ReportThread.run,OTHER,run", "OTHER /owners,HTTP,request",
        "OTHER [unmatched],HTTP,request"})
    void theFirstWordTellsTheKind(String name, EndpointKind kind, String unit) {
        assertThat(EndpointKind.of(name)).isEqualTo(kind);
        assertThat(EndpointKind.unitOf(name)).isEqualTo(unit);
    }

    @Test
    void noNameIsARequest() {
        assertThat(EndpointKind.of(null)).isEqualTo(EndpointKind.HTTP);
    }
}
