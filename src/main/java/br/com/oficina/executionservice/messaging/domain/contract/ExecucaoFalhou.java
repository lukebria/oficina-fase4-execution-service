package br.com.oficina.executionservice.messaging.domain.contract;

/** Resposta do Execution: falta de estoque ou erro na execução (dispara compensação). */
public record ExecucaoFalhou(Long osId, ExecutionFailureReason reason, String detail) implements ReplyPayload {
}
