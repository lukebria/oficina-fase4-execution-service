package br.com.oficina.executionservice.messaging.adapter.out.dynamodb;

import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbTimes;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey;

import java.time.Instant;
import java.util.UUID;

/**
 * Item da tabela {@code <prefixo>-outbox} (chave {@code messageId}). O índice {@code status-createdAt} lista as
 * pendentes em ordem de gravação; {@code expiresAt} é o TTL (o DynamoDB apaga as enviadas depois da retenção).
 */
@DynamoDbBean
public class OutboxRecord {
    static final String STATUS_INDEX = "status-createdAt";

    private String messageId;
    private String status;
    private String createdAt;
    private String destination;
    private String messageType;
    private String sagaId;
    private String groupId;
    private String correlationId;
    private String traceparent;
    private String body;
    private Integer attempts;
    private String nextAttemptAt;
    private String lastError;
    private String sentAt;
    private Long expiresAt;

    static OutboxRecord from(OutboxMessage message, Long expiresAt) {
        var r = new OutboxRecord();
        r.messageId = message.getMessageId().toString();
        r.status = message.getStatus().name();
        r.createdAt = DynamoDbTimes.sortable(message.getCreatedAt());
        r.destination = message.getDestination().name();
        r.messageType = message.getMessageType();
        if (message.getSagaId() != null) {
            r.sagaId = message.getSagaId().toString();
        }
        r.groupId = message.getGroupId();
        r.correlationId = message.getCorrelationId();
        r.traceparent = message.getTraceparent();
        r.body = message.getBody();
        r.attempts = message.getAttempts();
        r.nextAttemptAt = DynamoDbTimes.sortable(message.getNextAttemptAt());
        r.lastError = message.getLastError();
        if (message.getSentAt() != null) {
            r.sentAt = DynamoDbTimes.sortable(message.getSentAt());
        }
        r.expiresAt = expiresAt;
        return r;
    }

    OutboxMessage toDomain() {
        return new OutboxMessage(UUID.fromString(messageId), Destination.valueOf(destination), messageType,
                sagaId == null ? null : UUID.fromString(sagaId), groupId, correlationId, traceparent, body,
                OutboxStatus.valueOf(status), attempts == null ? 0 : attempts, DynamoDbTimes.parse(nextAttemptAt),
                lastError, DynamoDbTimes.parse(createdAt), DynamoDbTimes.parse(sentAt));
    }

    boolean dueAt(Instant now) {
        var next = DynamoDbTimes.parse(nextAttemptAt);
        return next == null || !next.isAfter(now);
    }

    @DynamoDbPartitionKey
    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = STATUS_INDEX)
    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    @DynamoDbSecondarySortKey(indexNames = STATUS_INDEX)
    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getMessageType() {
        return messageType;
    }

    public void setMessageType(String messageType) {
        this.messageType = messageType;
    }

    public String getSagaId() {
        return sagaId;
    }

    public void setSagaId(String sagaId) {
        this.sagaId = sagaId;
    }

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getTraceparent() {
        return traceparent;
    }

    public void setTraceparent(String traceparent) {
        this.traceparent = traceparent;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public Integer getAttempts() {
        return attempts;
    }

    public void setAttempts(Integer attempts) {
        this.attempts = attempts;
    }

    public String getNextAttemptAt() {
        return nextAttemptAt;
    }

    public void setNextAttemptAt(String nextAttemptAt) {
        this.nextAttemptAt = nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public String getSentAt() {
        return sentAt;
    }

    public void setSentAt(String sentAt) {
        this.sentAt = sentAt;
    }

    public Long getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Long expiresAt) {
        this.expiresAt = expiresAt;
    }
}
