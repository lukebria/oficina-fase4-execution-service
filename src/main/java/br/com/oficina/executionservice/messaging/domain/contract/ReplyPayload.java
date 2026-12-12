package br.com.oficina.executionservice.messaging.domain.contract;

/**
 * Respostas que o Execution envia ao orquestrador (fila {@code os-saga-replies} do OS Service). O nome do tipo na
 * mensagem é o nome simples do record (contrato v1).
 */
public sealed interface ReplyPayload permits
        DiagnosticoIniciado,
        DiagnosticoConcluido,
        DiagnosticoCancelado,
        ExecucaoIniciada,
        ExecucaoFinalizada,
        ExecucaoFalhou,
        ReservaLiberada {
}
