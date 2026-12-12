package br.com.oficina.executionservice.messaging.application.port.out;

import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;

import java.util.UUID;

/** Responde ao orquestrador: a resposta entra no outbox da unidade de trabalho e só sai depois do commit. */
public interface ReplyPublisher {

    /**
     * @param origin comando que originou a resposta: o {@code sagaId} e o {@code correlationId} são copiados dele
     * @return o {@code messageId} da resposta
     */
    UUID reply(MessageMetadata origin, ReplyPayload reply, UnitOfWork unitOfWork);
}
