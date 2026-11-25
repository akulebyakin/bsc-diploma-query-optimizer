package io.github.akulebyakin.qopt.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import io.github.akulebyakin.qopt.commons.error.ErrorCode;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

class ProblemFactoryTest {

    @Test
    void referenceIsTheShortTraceIdWhenATraceIsInScope() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        Tracer tracer = mock(Tracer.class);
        Span span = mock(Span.class);
        TraceContext context = mock(TraceContext.class);
        when(tracer.currentSpan()).thenReturn(span);
        when(span.context()).thenReturn(context);
        when(context.traceId()).thenReturn("7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b");
        beans.addBean("tracer", tracer);

        ProblemDetail problem = new ProblemFactory(beans.getBeanProvider(Tracer.class)).create(ErrorCode.NOT_FOUND, null);

        assertThat(problem.getProperties()).containsEntry("reference", "7F3A-21C9").containsEntry("code", "NOT_FOUND");
    }

    @Test
    void randomReferenceWithoutATrace() {
        ProblemFactory factory = new ProblemFactory(new StaticListableBeanFactory().getBeanProvider(Tracer.class));

        assertThat(factory.reference()).matches("[0-9A-F]{4}-[0-9A-F]{4}");
        assertThat(ProblemFactory.randomReference()).matches("[0-9A-F]{4}-[0-9A-F]{4}");
    }

    @Test
    void validationFailedWithoutFieldsHasNoFieldErrorsMember() {
        ProblemFactory factory = new ProblemFactory(new StaticListableBeanFactory().getBeanProvider(Tracer.class));

        assertThat(factory.validationFailed(List.of()).getProperties()).doesNotContainKey("fieldErrors");
        assertThat(factory.validationFailed(List.of(new ProblemFactory.FieldErrorItem("name", FieldErrorCode.REQUIRED)))
                .getProperties()).containsKey("fieldErrors");
    }

    @Test
    void decorateKeepsAnExistingTitleAndHandlesUnknownStatuses() {
        ProblemFactory factory = new ProblemFactory(new StaticListableBeanFactory().getBeanProvider(Tracer.class));
        ProblemDetail titled = ProblemDetail.forStatus(404);
        titled.setTitle("Own title");
        ProblemDetail unknown = ProblemDetail.forStatus(HttpStatusCode.valueOf(599));

        assertThat(factory.decorate(titled, ErrorCode.NOT_FOUND).getTitle()).isEqualTo("Own title");
        assertThat(factory.decorate(unknown, ErrorCode.INTERNAL).getTitle()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"401, UNAUTHENTICATED", "403, FORBIDDEN", "404, NOT_FOUND", "405, METHOD_NOT_ALLOWED",
            "406, NOT_ACCEPTABLE", "415, UNSUPPORTED_MEDIA_TYPE", "400, MALFORMED_REQUEST", "409, VALIDATION_FAILED",
            "500, INTERNAL", "503, INTERNAL"})
    void codeForSpringStatuses(int status, ErrorCode code) {
        assertThat(ProblemFactory.codeForStatus(status)).isEqualTo(code);
    }

    @Test
    void apiExceptionNeedsACodeAndCopiesItsProperties() {
        ApiException ex = new ApiException(ErrorCode.DECISION_CONFLICT, "decided", Map.of("decidedBy", "T. L."));

        assertThat(ex.code()).isEqualTo(ErrorCode.DECISION_CONFLICT);
        assertThat(ex.getMessage()).isEqualTo("decided");
        assertThat(ex.properties()).containsEntry("decidedBy", "T. L.");
        assertThat(new ApiException(ErrorCode.NOT_FOUND, null).properties()).isEmpty();
        assertThatThrownBy(() -> new ApiException(null, "x")).isInstanceOf(IllegalArgumentException.class);
    }
}
