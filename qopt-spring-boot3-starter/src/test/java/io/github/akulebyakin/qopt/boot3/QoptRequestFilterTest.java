package io.github.akulebyakin.qopt.boot3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.akulebyakin.qopt.collector.Collector;
import io.github.akulebyakin.qopt.collector.CollectorConfig;
import io.github.akulebyakin.qopt.collector.RequestContext;
import io.github.akulebyakin.qopt.collector.Sampler;
import io.github.akulebyakin.qopt.protocol.TrafficSource;
import jakarta.servlet.FilterChain;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Requests reported by the filter: finished, failed, asynchronous, event streams, collection off. */
class QoptRequestFilterTest {

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private final Collector collector = Collector.start(
            CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "app", List.of()), sent::add);
    private final QoptRequestFilter filter = new QoptRequestFilter(Sampler.ALWAYS, () -> collector);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/vets");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private static FilterChain route(FilterChain then) {
        return (req, res) -> {
            RequestContext.setRoutePattern("/vets");
            then.doFilter(req, res);
        };
    }

    private List<JsonNode> reported() throws Exception {
        collector.close();
        List<JsonNode> requests = new ArrayList<>();
        for (String batch : sent) {
            new ObjectMapper().readTree(batch).get("requests").forEach(requests::add);
        }
        return requests;
    }

    @Test
    void reportsAFinishedRequest() throws Exception {
        filter.doFilter(request, response, route((req, res) -> { }));

        assertThat(reported()).singleElement().satisfies(r -> {
            assertThat(r.get("endpoint").asText()).isEqualTo("GET /vets");
            assertThat(r.get("durationNanos").asLong()).isPositive();
        });
    }

    @Test
    void leavesOutRequestsBySampleRateAndBySampler() throws Exception {
        try (Collector none = Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "app",
                List.of()).withRequestSampleRate(0), sent::add)) {
            new QoptRequestFilter(Sampler.ALWAYS, () -> none).doFilter(request, response, route((req, res) -> { }));
        }
        new QoptRequestFilter((method, uri) -> false, () -> collector)
                .doFilter(request, response, route((req, res) -> { }));

        assertThat(reported()).isEmpty();
    }

    @Test
    void reportsAFailedRequestAndPassesTheExceptionOn() throws Exception {
        assertThatThrownBy(() -> filter.doFilter(request, response, route((req, res) -> {
            throw new IllegalStateException("application error");
        }))).isInstanceOf(IllegalStateException.class).hasMessage("application error");

        assertThat(RequestContext.isActive()).isFalse();
        assertThat(reported()).hasSize(1);
    }

    @Test
    void reportsAnAsynchronousRequestOnceWhenItCompletes() throws Exception {
        request.setAsyncSupported(true);
        filter.doFilter(request, response, route((req, res) -> req.startAsync()));
        assertThat(RequestContext.isActive()).isFalse();
        assertThat(collector.stats().queued() + collector.stats().sentEvents()).isZero();
        Thread.sleep(20);

        ((MockAsyncContext) request.getAsyncContext()).complete();

        assertThat(reported()).singleElement()
                .satisfies(r -> assertThat(r.get("durationNanos").asLong()).isGreaterThan(20_000_000L));
    }

    @Test
    void doesNotReportAnEventStream() throws Exception {
        filter.doFilter(request, response, route((req, res) -> res.setContentType("text/event-stream;charset=UTF-8")));

        assertThat(reported()).isEmpty();
    }

    @Test
    void doesNothingWhileCollectionIsOff() throws Exception {
        new QoptRequestFilter(Sampler.ALWAYS, () -> null).doFilter(request, response, route((req, res) -> { }));

        assertThat(RequestContext.isActive()).isFalse();
        assertThat(reported()).isEmpty();
    }

    @Test
    void theSourceIsAProperty() {
        QoptProperties properties = new QoptProperties();
        assertThat(properties.getSource()).as("found out at start").isNull();
        properties.setSource(TrafficSource.APPLICATION);
        assertThat(properties.getSource()).isEqualTo(TrafficSource.APPLICATION);
    }

    @Test
    void saysHowTheRequestEndedUnlessSwitchedOff() throws Exception {
        try (Collector silent = Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "app",
                List.of()).withOutcomes(false, false), sent::add)) {
            new QoptRequestFilter(Sampler.ALWAYS, () -> silent)
                    .doFilter(request, response, route((req, res) -> { }));
        }
        try (Collector asked = Collector.start(CollectorConfig.of(URI.create("http://127.0.0.1:9"), "t", "app",
                List.of()).withOutcomes(true, false), sent::add)) {
            QoptRequestFilter outcomes = new QoptRequestFilter(Sampler.ALWAYS, () -> asked);
            for (int status : new int[] {200, 404, 503}) {
                MockHttpServletResponse answer = new MockHttpServletResponse();
                outcomes.doFilter(request, answer, route((req, res) -> answer.setStatus(status)));
            }
            // the container sends 500 only after the filters
            assertThatThrownBy(() -> outcomes.doFilter(request, new MockHttpServletResponse(), route((req, res) -> {
                throw new IllegalStateException("application error");
            }))).isInstanceOf(IllegalStateException.class);
            request.setAsyncSupported(true);
            MockHttpServletResponse answer = new MockHttpServletResponse();
            outcomes.doFilter(request, answer, route((req, res) -> req.startAsync()));
            answer.setStatus(502);
            ((MockAsyncContext) request.getAsyncContext()).complete();
        }

        List<JsonNode> requests = reported();
        assertThat(requests.stream().filter(r -> !r.has("outcome"))).hasSize(1);
        assertThat(requests.stream().filter(r -> r.has("outcome")).map(r -> r.get("outcome").toString()))
                .containsExactly("{\"failed\":false,\"httpStatus\":200}", "{\"failed\":false,\"httpStatus\":404}",
                        "{\"failed\":true,\"httpStatus\":503}", "{\"failed\":true,\"httpStatus\":500}",
                        "{\"failed\":true,\"httpStatus\":502}");
    }
}
