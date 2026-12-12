package br.com.oficina.executionservice.messaging.domain.contract;

/** Compensação no Execution: devolve ao estoque as peças reservadas para a OS. */
public record LiberarReserva(Long osId, String reason) implements CommandPayload {
}
