package br.com.oficina.executionservice.messaging.domain.contract;

/** Resposta do Execution: confirma a compensação {@link CancelarDiagnostico}. */
public record DiagnosticoCancelado(Long osId) implements ReplyPayload {
}
