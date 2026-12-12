package br.com.oficina.executionservice.messaging.domain.contract;

import java.time.Instant;

/** Resposta do Execution: o mecânico pegou a OS da fila e começou o diagnóstico (adicionado ao v1 no plano 04.4). */
public record DiagnosticoIniciado(Long osId, Instant startedAt) implements ReplyPayload {
}
