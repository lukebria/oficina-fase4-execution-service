package br.com.oficina.executionservice.messaging.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Resposta gravada no outbox na mesma transação da mudança de estado e enviada depois pelo relay. {@code groupId} é o
 * {@code MessageGroupId} da fila FIFO de respostas (o {@code sagaId}). A chave no DynamoDB é o {@code messageId}.
 */
public class OutboxMessage {
    private static final int MAX_ERROR_LENGTH = 2000;
    private static final Duration FIRST_RETRY_DELAY = Duration.ofSeconds(2);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);
    private static final int MAX_BACKOFF_EXPONENT = 20;

    private final UUID messageId;
    private final Destination destination;
    private final String messageType;
    private final UUID sagaId;
    private final String groupId;
    private final String correlationId;
    private final String traceparent;
    private final String body;
    private final Instant createdAt;
    private OutboxStatus status;
    private int attempts;
    private Instant nextAttemptAt;
    private String lastError;
    private Instant sentAt;

    @SuppressWarnings("java:S107") // reidratação a partir da persistência: um parâmetro por coluna
    public OutboxMessage(UUID messageId, Destination destination, String messageType, UUID sagaId,
                         String groupId, String correlationId, String traceparent, String body, OutboxStatus status,
                         int attempts, Instant nextAttemptAt, String lastError, Instant createdAt, Instant sentAt) {
        this.messageId = messageId;
        this.destination = destination;
        this.messageType = messageType;
        this.sagaId = sagaId;
        this.groupId = groupId;
        this.correlationId = correlationId;
        this.traceparent = traceparent;
        this.body = body;
        this.status = status;
        this.attempts = attempts;
        this.nextAttemptAt = nextAttemptAt;
        this.lastError = lastError;
        this.createdAt = createdAt;
        this.sentAt = sentAt;
    }

    /** Nova mensagem pendente, pronta para o próximo ciclo do relay. */
    @SuppressWarnings("java:S107")
    public static OutboxMessage pending(UUID messageId, Destination destination, String messageType, UUID sagaId,
                                        String groupId, String correlationId, String traceparent, String body,
                                        Instant now) {
        return new OutboxMessage(messageId, destination, messageType, sagaId, groupId, correlationId,
                traceparent, body, OutboxStatus.PENDING, 0, now, null, now, null);
    }

    /** Marca como enviada; {@code lastError} fica como histórico da última falha, se houve. */
    public void markSent(Instant now) {
        status = OutboxStatus.SENT;
        sentAt = now;
        attempts++;
    }

    /**
     * Registra uma falha de envio: agenda nova tentativa com backoff exponencial (2s, 4s, 8s... até 5 min) ou, ao
     * atingir {@code maxAttempts}, desiste e marca como {@link OutboxStatus#FAILED}.
     */
    public void registerFailure(String error, Instant now, int maxAttempts) {
        attempts++;
        lastError = truncate(error);
        if (attempts >= maxAttempts) {
            status = OutboxStatus.FAILED;
            return;
        }
        nextAttemptAt = now.plus(backoff(attempts));
    }

    static Duration backoff(int attempts) {
        var exponent = Math.min(attempts - 1, MAX_BACKOFF_EXPONENT);
        var delay = FIRST_RETRY_DELAY.multipliedBy(1L << exponent);
        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }

    private static String truncate(String error) {
        if (error == null || error.length() <= MAX_ERROR_LENGTH) {
            return error;
        }
        return error.substring(0, MAX_ERROR_LENGTH);
    }

    public UUID getMessageId() { return messageId; }
    public Destination getDestination() { return destination; }
    public String getMessageType() { return messageType; }
    public UUID getSagaId() { return sagaId; }
    public String getGroupId() { return groupId; }
    public String getCorrelationId() { return correlationId; }
    public String getTraceparent() { return traceparent; }
    public String getBody() { return body; }
    public OutboxStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
}
