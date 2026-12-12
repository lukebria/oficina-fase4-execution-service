package br.com.oficina.executionservice.messaging.adapter.in.sqs;

import br.com.oficina.executionservice.messaging.adapter.out.aws.QueueUrlResolver;
import br.com.oficina.executionservice.messaging.adapter.out.tracing.MicrometerMessageTracing;
import br.com.oficina.executionservice.messaging.application.CommandDispatcher;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.UnreadableMessageException;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.observability.BusinessMetrics;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExecutionCommandSqsListenerTest {
    private static final String QUEUE_URL = "https://sqs/replies";

    private final SqsClient sqs = mock(SqsClient.class);
    private final QueueUrlResolver queueUrls = mock(QueueUrlResolver.class);
    private final CommandDispatcher dispatcher = mock(CommandDispatcher.class);
    private final BusinessMetrics metrics = mock(BusinessMetrics.class);
    private ExecutionCommandSqsListener listener;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<Tracer> noTracer = mock(ObjectProvider.class);
        ObjectProvider<Propagator> noPropagator = mock(ObjectProvider.class);
        var tracing = new MicrometerMessageTracing(noTracer, noPropagator);
        var properties = new MessagingProperties(true, "homolog", "us-east-1", null,
                new MessagingProperties.Outbox(1000, 50, 10), new MessagingProperties.Commands(20, 10, 10),
                new MessagingProperties.Retention(7, 14));
        listener = new ExecutionCommandSqsListener(sqs, queueUrls, dispatcher, tracing, metrics, properties);
        when(queueUrls.urlOf(Destination.EXECUTION_COMMANDS)).thenReturn(QUEUE_URL);
    }

    private static Message message(String id, String group, String body) {
        return Message.builder()
                .messageId(id)
                .receiptHandle("rh-" + id)
                .body(body)
                .attributes(Map.of(MessageSystemAttributeName.MESSAGE_GROUP_ID, group))
                .messageAttributes(Map.of(
                        "type", MessageAttributeValue.builder().dataType("String").stringValue("LiberarReserva").build(),
                        "correlationId", MessageAttributeValue.builder().dataType("String").stringValue("corr-1").build()))
                .build();
    }

    private void receive(Message... messages) {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(messages).build());
    }

    private static CommandDispatcher.Result processed() {
        return new CommandDispatcher.Result(CommandDispatcher.Outcome.PROCESSED,
                new MessageMetadata(UUID.randomUUID(), "LiberarReserva", UUID.randomUUID(), "corr-1", Instant.now()));
    }

    @Test
    void shouldLongPollAndDeleteProcessedMessages() {
        receive(message("m1", "saga-a", "b1"), message("m2", "saga-b", "b2"));
        when(dispatcher.dispatch(anyString())).thenReturn(processed());

        assertThat(listener.pollOnce()).isEqualTo(2);

        var request = ArgumentCaptor.forClass(ReceiveMessageRequest.class);
        verify(sqs).receiveMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo(QUEUE_URL);
        assertThat(request.getValue().waitTimeSeconds()).isEqualTo(20);
        assertThat(request.getValue().maxNumberOfMessages()).isEqualTo(10);
        assertThat(request.getValue().messageSystemAttributeNames()).contains(MessageSystemAttributeName.MESSAGE_GROUP_ID);
        verify(metrics, times(2)).recordCommandReceived("LiberarReserva", "processed");
    }

    @Test
    void failureShouldKeepMessageAndSkipLaterMessagesOfSameSaga() {
        receive(message("m1", "saga-a", "falha"), message("m2", "saga-a", "depois"), message("m3", "saga-b", "ok"));
        when(dispatcher.dispatch("falha")).thenThrow(new IllegalStateException("erro no handler"));
        when(dispatcher.dispatch("ok")).thenReturn(processed());

        assertThat(listener.pollOnce()).isEqualTo(1);

        verify(dispatcher, never()).dispatch("depois");
        var deleted = ArgumentCaptor.forClass(DeleteMessageRequest.class);
        verify(sqs).deleteMessage(deleted.capture());
        assertThat(deleted.getValue().receiptHandle()).isEqualTo("rh-m3");
        verify(metrics).recordCommandReceived("LiberarReserva", "error");
    }

    @Test
    void unreadableMessageShouldStayForDlq() {
        receive(message("m1", "saga-a", "lixo"));
        when(dispatcher.dispatch("lixo")).thenThrow(new UnreadableMessageException("inválida"));

        assertThat(listener.pollOnce()).isZero();

        verify(sqs, never()).deleteMessage(any(DeleteMessageRequest.class));
        verify(metrics).recordCommandReceived("LiberarReserva", "unreadable");
    }

    @Test
    void unknownTypeAttributeShouldNotBecomeMetricTag() {
        var message = Message.builder().messageId("m1").receiptHandle("rh").body("b")
                .messageAttributes(Map.of("type",
                        MessageAttributeValue.builder().dataType("String").stringValue("Qualquer\nCoisa").build()))
                .build();
        receive(message);
        when(dispatcher.dispatch("b")).thenReturn(processed());

        assertThat(listener.pollOnce()).isEqualTo(1);

        verify(metrics).recordCommandReceived("desconhecido", "processed");
    }

    @Test
    void lifecycleShouldPollInBackgroundAndStop() {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenThrow(new IllegalStateException("fila inexistente"))
                .thenReturn(ReceiveMessageResponse.builder().build());

        listener.start();
        assertThat(listener.isRunning()).isTrue();
        verify(sqs, timeout(2000).atLeast(2)).receiveMessage(any(ReceiveMessageRequest.class));
        listener.stop();

        assertThat(listener.isRunning()).isFalse();
    }
}
