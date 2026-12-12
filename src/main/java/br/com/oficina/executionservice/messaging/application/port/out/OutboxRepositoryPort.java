package br.com.oficina.executionservice.messaging.application.port.out;

import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;

import java.time.Instant;
import java.util.List;

public interface OutboxRepositoryPort {

    /** Acrescenta a mensagem pendente à unidade de trabalho de quem a gerou. */
    void add(OutboxMessage message, UnitOfWork unitOfWork);

    /**
     * Próximas mensagens a enviar: no máximo uma por grupo FIFO (a mais antiga ainda pendente) e só se já for a hora
     * da tentativa, para que a ordem por saga se mantenha mesmo com backoff.
     */
    List<OutboxMessage> nextBatch(Instant now, int limit);

    /** Grava o resultado do envio (enviada, nova tentativa agendada ou desistida). */
    void update(OutboxMessage message);
}
