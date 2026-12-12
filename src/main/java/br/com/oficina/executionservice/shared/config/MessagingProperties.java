package br.com.oficina.executionservice.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Mensageria SQS FIFO (plano 06, passo 3). Com {@code enabled=false} (padrão) as respostas continuam indo para o outbox,
 * mas nenhum cliente SQS é criado e o relay e o listener não sobem: testes e execução local não precisam de AWS.
 */
@ConfigurationProperties(prefix = "app.messaging")
public record MessagingProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("homolog") String env,
        @DefaultValue("us-east-1") String region,
        String endpointOverride,
        @DefaultValue Outbox outbox,
        @DefaultValue Commands commands,
        @DefaultValue Retention retention
) {
    /** Relay do outbox: intervalo entre ciclos, tamanho do lote e tentativas antes de desistir. */
    public record Outbox(
            @DefaultValue("1000") long pollIntervalMs,
            @DefaultValue("25") int batchSize,
            @DefaultValue("10") int maxAttempts
    ) {
    }

    /** Long polling da fila de comandos. */
    public record Commands(
            @DefaultValue("20") int waitTimeSeconds,
            @DefaultValue("10") int maxMessages,
            @DefaultValue("5000") long errorBackoffMs
    ) {
    }

    /** TTL no DynamoDB: respostas enviadas e ids processados somem depois disso. */
    public record Retention(
            @DefaultValue("7") int sentOutboxDays,
            @DefaultValue("14") int processedMessageDays
    ) {
    }
}
