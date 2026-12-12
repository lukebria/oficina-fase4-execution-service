package br.com.oficina.executionservice.shared.observability;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Métricas de negócio e da mensageria (Micrometer → OTLP/New Relic quando o export estiver ligado). */
@Component
public class BusinessMetrics {
    private static final String TAG_TYPE = "type";

    private final MeterRegistry registry;

    public BusinessMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** Resposta entregue à fila do orquestrador. */
    public void recordOutboxSent(String messageType) {
        registry.counter("messaging.outbox.sent", TAG_TYPE, messageType).increment();
    }

    /** Falha de envio; {@code gaveUp=true} quando esgotou as tentativas (alerta no plano 09). */
    public void recordOutboxFailure(String messageType, boolean gaveUp) {
        registry.counter(gaveUp ? "messaging.outbox.failed" : "messaging.outbox.retry", TAG_TYPE, messageType).increment();
    }

    /** Comando consumido, com o desfecho (processed, duplicate, unreadable, error). */
    public void recordCommandReceived(String messageType, String outcome) {
        registry.counter("messaging.command.received", TAG_TYPE, messageType, "outcome", outcome).increment();
    }
}
