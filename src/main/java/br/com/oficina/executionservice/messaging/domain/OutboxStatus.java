package br.com.oficina.executionservice.messaging.domain;

/** Situação de uma mensagem do outbox. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
