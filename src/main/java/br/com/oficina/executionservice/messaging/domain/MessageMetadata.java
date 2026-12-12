package br.com.oficina.executionservice.messaging.domain;

import java.time.Instant;
import java.util.UUID;

/** Metadados de uma resposta recebida, repassados ao orquestrador junto com o payload. */
public record MessageMetadata(UUID messageId, String type, UUID sagaId, String correlationId, Instant occurredAt) {
}
