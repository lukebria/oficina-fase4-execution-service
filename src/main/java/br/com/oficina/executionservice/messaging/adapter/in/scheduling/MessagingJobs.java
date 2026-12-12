package br.com.oficina.executionservice.messaging.adapter.in.scheduling;

import br.com.oficina.executionservice.messaging.application.OutboxRelay;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Relay do outbox agendado (só com {@code app.messaging.enabled=true}). A limpeza é o TTL do DynamoDB. */
@Component
@ConditionalOnProperty(prefix = "app.messaging", name = "enabled", havingValue = "true")
class MessagingJobs {
    private final OutboxRelay relay;

    MessagingJobs(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${app.messaging.outbox.poll-interval-ms:1000}")
    void relayOutbox() {
        relay.relayBatch();
    }
}
