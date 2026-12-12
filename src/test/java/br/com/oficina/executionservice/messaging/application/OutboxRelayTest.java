package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.out.MessageTransportPort;
import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.observability.BusinessMetrics;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayTest {
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private final OutboxRepositoryPort outbox = mock(OutboxRepositoryPort.class);
    private final MessageTransportPort transport = mock(MessageTransportPort.class);
    private final BusinessMetrics metrics = mock(BusinessMetrics.class);
    private final MessagingProperties properties = new MessagingProperties(true, "homolog", "us-east-1", null,
            new MessagingProperties.Outbox(1000, 50, 2), new MessagingProperties.Commands(20, 10, 5000),
            new MessagingProperties.Retention(7, 14));
    private final OutboxRelay relay = new OutboxRelay(outbox, transport, properties, metrics,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static OutboxMessage message(String type) {
        return OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, type, UUID.randomUUID(),
                "g-" + type, "c", null, "{}", NOW);
    }

    @Test
    void shouldSendBatchAndMarkMessagesAsSent() {
        var first = message("GerarOrcamento");
        var second = message("CancelarOrcamento");
        when(outbox.nextBatch(NOW, 50)).thenReturn(List.of(first, second));

        assertThat(relay.relayBatch()).isEqualTo(2);

        assertThat(first.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(second.getStatus()).isEqualTo(OutboxStatus.SENT);
        verify(transport).send(first);
        verify(outbox).update(first);
        verify(outbox).update(second);
        verify(metrics).recordOutboxSent("GerarOrcamento");
    }

    @Test
    void failedSendShouldBeRetriedAndOthersStillSent() {
        var failing = message("GerarOrcamento");
        var ok = message("CancelarOrcamento");
        when(outbox.nextBatch(any(), eq(50))).thenReturn(List.of(failing, ok));
        doThrow(new IllegalStateException("SQS fora")).when(transport).send(failing);

        assertThat(relay.relayBatch()).isEqualTo(1);

        assertThat(failing.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(failing.getAttempts()).isEqualTo(1);
        assertThat(failing.getLastError()).contains("SQS fora");
        assertThat(failing.getNextAttemptAt()).isAfter(NOW);
        assertThat(ok.getStatus()).isEqualTo(OutboxStatus.SENT);
        verify(outbox).update(failing);
        verify(metrics).recordOutboxFailure("GerarOrcamento", false);
    }

    @Test
    void shouldGiveUpAfterMaxAttempts() {
        var failing = message("GerarOrcamento");
        failing.registerFailure("antes", NOW, 2);
        when(outbox.nextBatch(any(), eq(50))).thenReturn(List.of(failing));
        doThrow(new IllegalStateException("SQS fora")).when(transport).send(failing);

        assertThat(relay.relayBatch()).isZero();

        assertThat(failing.getStatus()).isEqualTo(OutboxStatus.FAILED);
        verify(metrics).recordOutboxFailure("GerarOrcamento", true);
    }
}
