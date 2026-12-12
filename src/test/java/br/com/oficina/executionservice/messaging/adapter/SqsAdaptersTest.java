package br.com.oficina.executionservice.messaging.adapter;

import br.com.oficina.executionservice.messaging.adapter.out.aws.QueueUrlResolver;
import br.com.oficina.executionservice.messaging.adapter.out.aws.SqsMessageTransport;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SqsAdaptersTest {
    private final SqsClient sqs = mock(SqsClient.class);
    private final MessagingProperties properties = new MessagingProperties(true, "prod", "us-east-1", null,
            new MessagingProperties.Outbox(1000, 25, 10), new MessagingProperties.Commands(20, 10, 5000),
            new MessagingProperties.Retention(7, 14));

    @Test
    void resolverShouldBuildFifoNameWithEnvironmentAndCacheTheUrl() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(GetQueueUrlResponse.builder().queueUrl("https://q").build());
        var resolver = new QueueUrlResolver(sqs, properties);

        assertThat(resolver.urlOf(Destination.OS_SAGA_REPLIES)).isEqualTo("https://q");
        assertThat(resolver.urlOf(Destination.OS_SAGA_REPLIES)).isEqualTo("https://q");

        var request = ArgumentCaptor.forClass(GetQueueUrlRequest.class);
        verify(sqs, times(1)).getQueueUrl(request.capture());
        assertThat(request.getValue().queueName()).isEqualTo("oficina-fase4-os-saga-replies-prod.fifo");
        assertThat(QueueUrlResolver.queueName(Destination.EXECUTION_COMMANDS, "homolog"))
                .isEqualTo("oficina-fase4-execution-commands-homolog.fifo");
    }

    @Test
    void transportShouldSendFifoMessageWithAttributes() {
        var resolver = mock(QueueUrlResolver.class);
        when(resolver.urlOf(Destination.OS_SAGA_REPLIES)).thenReturn("https://replies");
        var sagaId = UUID.randomUUID();
        var message = OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "ExecucaoIniciada", sagaId,
                sagaId.toString(), "corr-1", "00-abc-def-01", "{}", Instant.now());

        new SqsMessageTransport(sqs, resolver).send(message);

        var request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo("https://replies");
        assertThat(request.getValue().messageGroupId()).isEqualTo(sagaId.toString());
        assertThat(request.getValue().messageDeduplicationId()).isEqualTo(message.getMessageId().toString());
        assertThat(request.getValue().messageAttributes()).containsKeys("type", "correlationId", "traceparent");
    }

    @Test
    void transportShouldSkipEmptyOptionalAttributes() {
        var resolver = mock(QueueUrlResolver.class);
        when(resolver.urlOf(Destination.OS_SAGA_REPLIES)).thenReturn("https://replies");
        var message = OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "ReservaLiberada",
                UUID.randomUUID(), "g", null, null, "{}", Instant.now());

        new SqsMessageTransport(sqs, resolver).send(message);

        var request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(request.capture());
        assertThat(request.getValue().messageAttributes()).containsOnlyKeys("type");
    }
}
