package br.com.oficina.executionservice.messaging.adapter.out.tracing;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class MicrometerMessageTracingTest {
    private final Tracer tracer = mock(Tracer.class);
    private final Propagator propagator = mock(Propagator.class);

    private MicrometerMessageTracing tracing(Tracer t, Propagator p) {
        ObjectProvider<Tracer> tracerProvider = mock(ObjectProvider.class);
        ObjectProvider<Propagator> propagatorProvider = mock(ObjectProvider.class);
        when(tracerProvider.getIfAvailable()).thenReturn(t);
        when(propagatorProvider.getIfAvailable()).thenReturn(p);
        return new MicrometerMessageTracing(tracerProvider, propagatorProvider);
    }

    @Test
    void withoutTracerShouldBeNoOp() {
        var tracing = tracing(null, null);

        assertThat(tracing.currentTraceparent()).isEmpty();
        assertThat(tracing.inConsumerSpan("00-a-b-01", "span", () -> "ok")).isEqualTo("ok");
    }

    @Test
    void withoutCurrentSpanShouldReturnEmpty() {
        when(tracer.currentSpan()).thenReturn(null);

        assertThat(tracing(tracer, propagator).currentTraceparent()).isEmpty();
    }

    @Test
    void shouldInjectCurrentTraceparent() {
        var span = mock(Span.class);
        var context = mock(TraceContext.class);
        when(tracer.currentSpan()).thenReturn(span);
        when(span.context()).thenReturn(context);
        doAnswer(inv -> {
            Propagator.Setter<Map<String, String>> setter = inv.getArgument(2);
            setter.set(inv.getArgument(1), "traceparent", "00-trace-span-01");
            return null;
        }).when(propagator).inject(any(), any(), any());

        assertThat(tracing(tracer, propagator).currentTraceparent()).contains("00-trace-span-01");
    }

    @Test
    void shouldRunWorkInConsumerSpanChildOfTraceparent() {
        var builder = mock(Span.Builder.class);
        var span = mock(Span.class);
        when(propagator.extract(any(), any(Propagator.Getter.class))).thenReturn(builder);
        when(builder.name(anyString())).thenReturn(builder);
        when(builder.kind(Span.Kind.CONSUMER)).thenReturn(builder);
        when(builder.start()).thenReturn(span);
        var scope = mock(Tracer.SpanInScope.class);
        when(tracer.withSpan(span)).thenReturn(scope);

        assertThat(tracing(tracer, propagator).inConsumerSpan("00-a-b-01", "saga.reply X", () -> 7)).isEqualTo(7);
        verify(span).end();
    }

    @Test
    void shouldStartNewSpanWithoutTraceparentAndRecordErrors() {
        var span = mock(Span.class);
        when(tracer.nextSpan()).thenReturn(span);
        when(span.name(anyString())).thenReturn(span);
        when(span.start()).thenReturn(span);
        var scope = mock(Tracer.SpanInScope.class);
        when(tracer.withSpan(span)).thenReturn(scope);
        var tracing = tracing(tracer, propagator);
        var failure = new IllegalStateException("boom");

        assertThatThrownBy(() -> tracing.inConsumerSpan(null, "saga.reply X", () -> {
            throw failure;
        })).isSameAs(failure);
        verify(span).error(failure);
        verify(span).end();
    }
}
