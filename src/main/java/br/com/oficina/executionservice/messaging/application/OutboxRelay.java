package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.out.MessageTransportPort;
import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.observability.BusinessMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Envia as respostas pendentes do outbox, uma por saga e na ordem em que foram gravadas. Entrega pelo menos uma vez:
 * o DynamoDB não tem trava por linha, então duas réplicas podem enviar a mesma mensagem; o SQS descarta a cópia pelo
 * {@code MessageDeduplicationId} e o OS Service, pela idempotência do consumo.
 */
@Service
@ConditionalOnProperty(prefix = "app.messaging", name = "enabled", havingValue = "true")
public class OutboxRelay {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepositoryPort outbox;
    private final MessageTransportPort transport;
    private final MessagingProperties properties;
    private final BusinessMetrics metrics;
    private final Clock clock;

    public OutboxRelay(OutboxRepositoryPort outbox, MessageTransportPort transport, MessagingProperties properties,
                       BusinessMetrics metrics, Clock clock) {
        this.outbox = outbox;
        this.transport = transport;
        this.properties = properties;
        this.metrics = metrics;
        this.clock = clock;
    }

    /** Um ciclo do relay; devolve quantas mensagens foram enviadas. */
    public int relayBatch() {
        var sent = 0;
        for (var message : outbox.nextBatch(clock.instant(), properties.outbox().batchSize())) {
            if (relay(message)) {
                sent++;
            }
            outbox.update(message);
        }
        return sent;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // qualquer falha do SDK vira nova tentativa
    private boolean relay(OutboxMessage message) {
        try {
            transport.send(message);
            message.markSent(clock.instant());
            metrics.recordOutboxSent(message.getMessageType());
            return true;
        } catch (RuntimeException e) {
            message.registerFailure(e.getClass().getSimpleName() + ": " + e.getMessage(), clock.instant(),
                    properties.outbox().maxAttempts());
            var gaveUp = message.getStatus() == OutboxStatus.FAILED;
            metrics.recordOutboxFailure(message.getMessageType(), gaveUp);
            if (gaveUp) {
                LOG.error("Outbox: resposta {} ({}) desistida após {} tentativas: {}", message.getMessageId(),
                        message.getMessageType(), message.getAttempts(), message.getLastError());
            } else {
                LOG.warn("Outbox: falha ao enviar {} ({}), tentativa {}; nova tentativa em {}", message.getMessageId(),
                        message.getMessageType(), message.getAttempts(), message.getNextAttemptAt());
            }
            return false;
        }
    }
}
