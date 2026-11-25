package io.github.akulebyakin.qopt.commons.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TraceReferencesTest {

    @ParameterizedTest
    @CsvSource({
            "7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b, 7F3A-21C9",
            "0123456789abcdef0123456789abcdef, 0123-4567",
            "ABCDEF01, ABCD-EF01"})
    void shortReferenceIsTheFirstEightDigitsInUpperCase(String traceId, String expected) {
        assertThat(TraceReferences.shortReference(traceId)).contains(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"7f3a21c", "zzzz21c9e0b14d2f", "7f3a-21c9e0b14d2f"})
    void shortReferenceIsEmptyForMissingOrMalformedTraceIds(String traceId) {
        assertThat(TraceReferences.shortReference(traceId)).isEmpty();
    }

    @Test
    void noTracerMeansNoTraceId() {
        assertThat(TraceReferences.currentTraceId(null)).isEmpty();
    }

    @Test
    void noSpanInScopeMeansNoTraceId() {
        Tracer tracer = mock(Tracer.class);
        assertThat(TraceReferences.currentTraceId(tracer)).isEmpty();
    }

    @Test
    void traceIdOfTheCurrentSpan() {
        assertThat(TraceReferences.currentTraceId(tracerWithTraceId("7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b")))
                .contains("7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void blankTraceIdIsIgnored(String traceId) {
        assertThat(TraceReferences.currentTraceId(tracerWithTraceId(traceId))).isEmpty();
    }

    static Tracer tracerWithTraceId(String traceId) {
        Tracer tracer = mock(Tracer.class);
        Span span = mock(Span.class);
        TraceContext context = mock(TraceContext.class);
        when(tracer.currentSpan()).thenReturn(span);
        when(span.context()).thenReturn(context);
        when(context.traceId()).thenReturn(traceId);
        return tracer;
    }
}
