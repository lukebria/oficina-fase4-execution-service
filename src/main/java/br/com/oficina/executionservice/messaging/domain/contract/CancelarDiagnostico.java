package br.com.oficina.executionservice.messaging.domain.contract;

/** Compensação no Execution: descarta o diagnóstico da OS. */
public record CancelarDiagnostico(Long osId, String reason) implements CommandPayload {
}
