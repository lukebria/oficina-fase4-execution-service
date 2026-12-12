package br.com.oficina.executionservice.messaging.domain.contract;

import java.util.List;

/** Resposta do Execution: diagnóstico pronto, com os itens (serviços e peças) já precificados. */
public record DiagnosticoConcluido(Long osId, String diagnosis, List<BudgetItem> items) implements ReplyPayload {
    public DiagnosticoConcluido {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
