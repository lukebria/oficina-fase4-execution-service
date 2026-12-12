package br.com.oficina.executionservice.messaging.application.port.in;

import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;

/**
 * Trata um comando do orquestrador acrescentando as escritas (mudanças de estado e respostas) na unidade de trabalho.
 * Quem confirma é o dispatcher, junto com o registro de mensagem processada: tudo ou nada.
 */
public interface CommandHandler {

    void handle(MessageMetadata metadata, CommandPayload command, UnitOfWork unitOfWork);

    /**
     * Uma escrita condicional do {@link #handle} foi recusada (ex.: estoque insuficiente na reserva). O handler pode
     * gravar outro desfecho numa unidade de trabalho nova (ex.: responder {@code ExecucaoFalhou}); por padrão, relança
     * e a mensagem volta para a fila.
     */
    default void onConflict(MessageMetadata metadata, CommandPayload command, WriteConflictException conflict,
                            UnitOfWork retry) {
        throw conflict;
    }
}
