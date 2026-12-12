package br.com.oficina.executionservice.messaging.application.port.out;

import br.com.oficina.executionservice.messaging.domain.OutboxMessage;

/** Envio físico de uma mensagem do outbox para a fila FIFO de destino. */
public interface MessageTransportPort {
    void send(OutboxMessage message);
}
