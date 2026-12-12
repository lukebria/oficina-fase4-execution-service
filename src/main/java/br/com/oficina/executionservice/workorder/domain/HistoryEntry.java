package br.com.oficina.executionservice.workorder.domain;

import java.time.Instant;

/** Linha do tempo da OS no Execution: o que aconteceu, quando e quem fez (mecânico, admin ou o orquestrador). */
public record HistoryEntry(Instant at, String event, String actor, String detail) {
    public static final String ORCHESTRATOR = "orquestrador";
}
