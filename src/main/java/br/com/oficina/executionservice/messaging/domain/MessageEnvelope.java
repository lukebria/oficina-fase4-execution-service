package br.com.oficina.executionservice.messaging.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Corpo JSON de toda mensagem trocada entre os serviços (contrato v1, {@code docs/contracts/README.md}). Na leitura,
 * {@code payload} chega como mapa genérico e é convertido no record do tipo pelo catálogo.
 */
public record MessageEnvelope(
        UUID messageId,
        String type,
        Integer version,
        UUID sagaId,
        String correlationId,
        Instant occurredAt,
        String source,
        Object payload
) {
}
