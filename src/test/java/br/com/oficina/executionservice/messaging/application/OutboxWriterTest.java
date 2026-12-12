package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.application.port.out.TraceContextPort;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoIniciado;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxWriterTest {
    private static final Instant NOW = Instant.parse("2026-12-12T14:20:00Z");
    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    private final OutboxRepositoryPort outbox = mock(OutboxRepositoryPort.class);
    private final TraceContextPort trace = mock(TraceContextPort.class);
    private final UnitOfWork work = mock(UnitOfWork.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final OutboxWriter writer = new OutboxWriter(outbox, trace, json, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void replyShouldCopySagaAndCorrelationFromCommand() {
        when(trace.currentTraceparent()).thenReturn(Optional.of(TRACEPARENT));
        var sagaId = UUID.randomUUID();
        var origin = new MessageMetadata(UUID.randomUUID(), "IniciarDiagnostico", sagaId, "corr-123", NOW);

        var messageId = writer.reply(origin, new DiagnosticoIniciado(42L, NOW), work);

        var saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outbox).add(saved.capture(), eq(work));
        var message = saved.getValue();
        assertThat(message.getMessageId()).isEqualTo(messageId);
        assertThat(message.getDestination()).isEqualTo(Destination.OS_SAGA_REPLIES);
        assertThat(message.getGroupId()).isEqualTo(sagaId.toString());
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getTraceparent()).isEqualTo(TRACEPARENT);
        var envelope = json.readTree(message.getBody());
        assertThat(envelope.get("type").asString()).isEqualTo("DiagnosticoIniciado");
        assertThat(envelope.get("sagaId").asString()).isEqualTo(sagaId.toString());
        assertThat(envelope.get("correlationId").asString()).isEqualTo("corr-123");
        assertThat(envelope.get("source").asString()).isEqualTo("oficina-fase4-execution-service");
        assertThat(envelope.get("version").asInt()).isEqualTo(1);
        assertThat(envelope.get("payload").get("osId").asLong()).isEqualTo(42L);
    }

    @Test
    void invalidCorrelationShouldBeReplacedAndMissingSagaRejected() {
        when(trace.currentTraceparent()).thenReturn(Optional.empty());
        var origin = new MessageMetadata(UUID.randomUUID(), "X", UUID.randomUUID(), "inválido\ncom quebra", NOW);

        writer.reply(origin, new DiagnosticoIniciado(1L, NOW), work);

        var saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outbox).add(saved.capture(), eq(work));
        assertThat(saved.getValue().getCorrelationId()).doesNotContain("\n").isNotBlank();
        assertThat(saved.getValue().getTraceparent()).isNull();

        var noSaga = new MessageMetadata(UUID.randomUUID(), "X", null, "c", NOW);
        var reply = new DiagnosticoIniciado(1L, NOW);
        assertThatThrownBy(() -> writer.reply(noSaga, reply, work)).isInstanceOf(NullPointerException.class);
    }
}
