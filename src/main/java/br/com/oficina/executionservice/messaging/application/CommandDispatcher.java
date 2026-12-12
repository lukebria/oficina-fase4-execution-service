package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.in.CommandHandler;
import br.com.oficina.executionservice.messaging.application.port.out.ProcessedMessagePort;
import br.com.oficina.executionservice.messaging.domain.MessageCatalog;
import br.com.oficina.executionservice.messaging.domain.MessageEnvelope;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.UnreadableMessageException;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Interpreta um comando da fila e o entrega ao {@link CommandHandler} uma única vez por {@code messageId}: o registro
 * de mensagem processada (condicional) e o efeito do handler são confirmados no mesmo {@code TransactWriteItems}.
 */
@Service
public class CommandDispatcher {

    /** Desfecho; em ambos os casos a mensagem pode ser apagada da fila. */
    public enum Outcome { PROCESSED, DUPLICATE }

    public record Result(Outcome outcome, MessageMetadata metadata) {
    }

    private final ProcessedMessagePort processedMessages;
    private final CommandHandler handler;
    private final UnitOfWorkFactory unitOfWork;
    private final JsonMapper jsonMapper;

    public CommandDispatcher(ProcessedMessagePort processedMessages, CommandHandler handler,
                             UnitOfWorkFactory unitOfWork, JsonMapper jsonMapper) {
        this.processedMessages = processedMessages;
        this.handler = handler;
        this.unitOfWork = unitOfWork;
        // Leitor tolerante (regra do contrato) e BigDecimal para não perder precisão em valores.
        this.jsonMapper = jsonMapper.rebuild()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .build();
    }

    /**
     * @throws UnreadableMessageException se o corpo não for um envelope válido de um comando conhecido
     */
    public Result dispatch(String body) {
        var envelope = parse(body);
        var commandClass = MessageCatalog.commandClass(envelope.type())
                .orElseThrow(() -> new UnreadableMessageException("Tipo de comando desconhecido: " + envelope.type()));
        if (envelope.messageId() == null || envelope.sagaId() == null || envelope.payload() == null) {
            throw new UnreadableMessageException("Envelope sem messageId, sagaId ou payload (" + envelope.type() + ")");
        }
        var command = convert(envelope.payload(), commandClass);
        if (command.osId() == null) {
            throw new UnreadableMessageException("Comando sem osId (" + envelope.type() + ")");
        }
        var metadata = new MessageMetadata(envelope.messageId(), envelope.type(), envelope.sagaId(),
                envelope.correlationId(), envelope.occurredAt());

        // Atalho para a repetição comum; a garantia de verdade é a condição na transação (duas réplicas ao mesmo tempo)
        if (processedMessages.exists(metadata.messageId())) {
            return new Result(Outcome.DUPLICATE, metadata);
        }
        var work = unitOfWork.begin();
        processedMessages.register(metadata, work);
        handler.handle(metadata, command, work);
        try {
            work.commit();
        } catch (WriteConflictException conflict) {
            if (conflict.failed(ProcessedMessagePort.LABEL)) {
                return new Result(Outcome.DUPLICATE, metadata);
            }
            return retryAfterConflict(metadata, command, conflict);
        }
        return new Result(Outcome.PROCESSED, metadata);
    }

    private Result retryAfterConflict(MessageMetadata metadata, CommandPayload command, WriteConflictException conflict) {
        var retry = unitOfWork.begin();
        processedMessages.register(metadata, retry);
        handler.onConflict(metadata, command, conflict, retry);
        try {
            retry.commit();
        } catch (WriteConflictException again) {
            if (again.failed(ProcessedMessagePort.LABEL)) {
                return new Result(Outcome.DUPLICATE, metadata);
            }
            throw again;
        }
        return new Result(Outcome.PROCESSED, metadata);
    }

    private MessageEnvelope parse(String body) {
        try {
            return jsonMapper.readValue(body, MessageEnvelope.class);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new UnreadableMessageException("Corpo da mensagem não é um envelope JSON válido", e);
        }
    }

    private CommandPayload convert(Object payload, Class<? extends CommandPayload> commandClass) {
        try {
            return jsonMapper.convertValue(payload, commandClass);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new UnreadableMessageException("Payload inválido para " + commandClass.getSimpleName(), e);
        }
    }
}
