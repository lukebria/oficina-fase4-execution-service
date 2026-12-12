package br.com.oficina.executionservice.shared.observability;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {
    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    private String run(String header, MockHttpServletResponse response) throws Exception {
        var request = new MockHttpServletRequest();
        if (header != null) {
            request.addHeader(CorrelationId.HEADER, header);
        }
        var seen = new AtomicReference<String>();
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seen.set(MDC.get(CorrelationId.MDC_KEY));
            }
        });
        return seen.get();
    }

    @Test
    void shouldReuseValidHeaderAndClearMdcAfterwards() throws Exception {
        var response = new MockHttpServletResponse();

        assertThat(run("abc-123", response)).isEqualTo("abc-123");
        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo("abc-123");
        assertThat(MDC.get(CorrelationId.MDC_KEY)).isNull();
    }

    @Test
    void shouldGenerateIdWhenHeaderIsMissingOrInvalid() throws Exception {
        var response = new MockHttpServletResponse();

        var generated = run("inválido\nquebra de linha", response);

        assertThat(generated).isNotBlank().doesNotContain("\n");
        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo(generated);
        assertThat(run(null, new MockHttpServletResponse())).isNotBlank();
    }

    @Test
    void currentShouldIgnoreInvalidMdcValues() {
        MDC.put(CorrelationId.MDC_KEY, "com espaço");
        try {
            assertThat(CorrelationId.current()).isEmpty();
            assertThat(CorrelationId.currentOrNew()).isNotEqualTo("com espaço");
        } finally {
            MDC.remove(CorrelationId.MDC_KEY);
        }
        assertThat(CorrelationId.isValid("x".repeat(65))).isFalse();
    }
}
