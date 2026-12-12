package br.com.oficina.executionservice.messaging.domain.contract;

/** Comando ao Execution: reserva as peças e executa o serviço do orçamento pago. */
public record ExecutarServico(Long osId, String budgetId) implements CommandPayload {
}
