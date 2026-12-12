package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.application.port.out.TraceContextPort;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.MessageCatalog;
import br.com.oficina.executionservice.messaging.domain.MessageEnvelope;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import br.com.oficina.executionservice.shared.observability.CorrelationId;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/**
 * Transactional outbox: monta o envelope da resposta (copiando {@code sagaId} e {@code correlationId} do comando) e o
 * acrescenta à unidade de trabalho de quem chamou. O envio fica com o {@link OutboxRelay}.
 */
@Service
public class OutboxWriter implements ReplyPublisher {
    private final OutboxRepositoryPort outbox;
    private final TraceContextPort traceContext;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxWriter(OutboxRepositoryPort outbox, TraceContextPort traceContext, JsonMapper jsonMapper, Clock clock) {
        this.outbox = outbox;
        this.traceContext = traceContext;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Override
    public UUID reply(MessageMetadata origin, ReplyPayload reply, UnitOfWork unitOfWork) {
        var sagaId = Objects.requireNonNull(origin.sagaId(), "sagaId é obrigatório nas respostas da saga");
        var correlationId = CorrelationId.isValid(origin.correlationId()) ? origin.correlationId() : CorrelationId.currentOrNew();
        var now = clock.instant();
        var messageId = UUID.randomUUID();
        var type = MessageCatalog.typeName(reply);
        var envelope = new MessageEnvelope(messageId, type, MessageCatalog.CONTRACT_VERSION, sagaId, correlationId, now,
                MessageCatalog.SOURCE, reply);
        var body = jsonMapper.writeValueAsString(envelope);
        var traceparent = traceContext.currentTraceparent().orElse(null);
        outbox.add(OutboxMessage.pending(messageId, Destination.OS_SAGA_REPLIES, type, sagaId, sagaId.toString(),
                correlationId, traceparent, body, now), unitOfWork);
        return messageId;
    }
}
