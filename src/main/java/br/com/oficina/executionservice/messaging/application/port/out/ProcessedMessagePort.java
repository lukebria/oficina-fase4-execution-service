package br.com.oficina.executionservice.messaging.application.port.out;

import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;

import java.util.UUID;

/** Idempotência do consumo: cada {@code messageId} é processado uma vez só. */
public interface ProcessedMessagePort {
    /** Rótulo da escrita na unidade de trabalho: se a condição falhar, a mensagem já tinha sido processada. */
    String LABEL = "processed-message";

    boolean exists(UUID messageId);

    /** Registro condicional (só se ainda não existir), confirmado junto com o efeito do comando. */
    void register(MessageMetadata metadata, UnitOfWork unitOfWork);
}
