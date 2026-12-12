package br.com.oficina.executionservice.messaging.application.port.out;

import java.util.Optional;

/** Contexto de trace atual em formato W3C ({@code traceparent}), guardado no outbox para ligar HTTP → fila. */
public interface TraceContextPort {
    Optional<String> currentTraceparent();
}
