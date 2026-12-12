package br.com.oficina.executionservice.messaging.domain.contract;

import java.math.BigDecimal;

/** Item do diagnóstico/orçamento. {@code referenceId} é o id do serviço ou da peça no catálogo do Execution. */
public record BudgetItem(ItemType type, String referenceId, String description, Integer quantity, BigDecimal unitPrice) {
}
