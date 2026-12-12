package br.com.oficina.executionservice.messaging.domain.contract;

import java.time.Instant;

/** Resposta do Execution: peças reservadas e execução iniciada. */
public record ExecucaoIniciada(Long osId, Instant startedAt) implements ReplyPayload {
}
