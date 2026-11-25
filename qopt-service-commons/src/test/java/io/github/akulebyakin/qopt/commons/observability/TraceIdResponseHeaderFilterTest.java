package io.github.akulebyakin.qopt.commons.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdResponseHeaderFilterTest {

    @Test
    void writesTheTraceIdOfTheCurrentSpan() throws Exception {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("tracer", TraceReferencesTest.tracerWithTraceId("7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new TraceIdResponseHeaderFilter(beans.getBeanProvider(io.micrometer.tracing.Tracer.class))
                .doFilter(new MockHttpServletRequest("GET", "/api/v1/roles"), response, chain);

        assertThat(response.getHeader(TraceReferences.TRACE_ID_HEADER)).isEqualTo("7f3a21c9e0b14d2f8a6c5b4e3d2f1a0b");
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void noHeaderWithoutATracer() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new TraceIdResponseHeaderFilter(new StaticListableBeanFactory().getBeanProvider(io.micrometer.tracing.Tracer.class))
                .doFilter(new MockHttpServletRequest("GET", "/api/v1/roles"), response, chain);

        assertThat(response.getHeader(TraceReferences.TRACE_ID_HEADER)).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }
}
