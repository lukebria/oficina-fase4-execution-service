package br.com.oficina.executionservice.messaging.domain.contract;

import java.time.Instant;

/** Resposta do Execution: serviço concluído. */
public record ExecucaoFinalizada(Long osId, Instant finishedAt) implements ReplyPayload {
}
