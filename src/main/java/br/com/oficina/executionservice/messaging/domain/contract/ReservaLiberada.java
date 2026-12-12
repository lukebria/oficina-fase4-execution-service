package br.com.oficina.executionservice.messaging.domain.contract;

/** Resposta do Execution: confirma a compensação {@link LiberarReserva}. */
public record ReservaLiberada(Long osId) implements ReplyPayload {
}
