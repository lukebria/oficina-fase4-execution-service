package br.com.oficina.executionservice.messaging.adapter.out.tracing;

import br.com.oficina.executionservice.messaging.application.port.out.TraceContextPort;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Propagação do trace W3C pelas mensagens (plano 09): na gravação do outbox, o {@code traceparent} do span atual;
 * no consumo, um span CONSUMER filho do {@code traceparent} recebido. Sem tracer configurado (testes), vira no-op.
 */
@Component
public class MicrometerMessageTracing implements TraceContextPort {
    static final String TRACEPARENT = "traceparent";

    private final ObjectProvider<Tracer> tracerProvider;
    private final ObjectProvider<Propagator> propagatorProvider;

    public MicrometerMessageTracing(ObjectProvider<Tracer> tracerProvider, ObjectProvider<Propagator> propagatorProvider) {
        this.tracerProvider = tracerProvider;
        this.propagatorProvider = propagatorProvider;
    }

    @Override
    public Optional<String> currentTraceparent() {
        var tracer = tracerProvider.getIfAvailable();
        var propagator = propagatorProvider.getIfAvailable();
        if (tracer == null || propagator == null) {
            return Optional.empty();
        }
        var span = tracer.currentSpan();
        if (span == null) {
            return Optional.empty();
        }
        Map<String, String> carrier = new HashMap<>();
        propagator.inject(span.context(), carrier, Map::put);
        return Optional.ofNullable(carrier.get(TRACEPARENT));
    }

    /** Executa {@code work} dentro de um span CONSUMER ligado ao {@code traceparent} da mensagem (se houver). */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // marca o erro no span e relança
    public <T> T inConsumerSpan(String traceparent, String spanName, Supplier<T> work) {
        var tracer = tracerProvider.getIfAvailable();
        var propagator = propagatorProvider.getIfAvailable();
        if (tracer == null || propagator == null) {
            return work.get();
        }
        Span span = traceparent == null
                ? tracer.nextSpan().name(spanName).start()
                : propagator.extract(Map.of(TRACEPARENT, traceparent), Map::get)
                        .name(spanName).kind(Span.Kind.CONSUMER).start();
        try (var ignored = tracer.withSpan(span)) {
            return work.get();
        } catch (RuntimeException e) {
            span.error(e);
            throw e;
        } finally {
            span.end();
        }
    }
}
