package br.com.oficina.executionservice.messaging.adapter.out.aws;

import br.com.oficina.executionservice.messaging.application.port.out.MessageTransportPort;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Envio para a fila FIFO de respostas do OS Service. {@code MessageGroupId} = sagaId; {@code MessageDeduplicationId} =
 * messageId, para o SQS descartar reenvios do relay em até 5 minutos. Atributos {@code type}, {@code correlationId} e
 * {@code traceparent} para filtrar e rastrear sem abrir o corpo.
 */
@Component
@ConditionalOnProperty(prefix = "app.messaging", name = "enabled", havingValue = "true")
public class SqsMessageTransport implements MessageTransportPort {
    private static final String STRING = "String";

    private final SqsClient sqs;
    private final QueueUrlResolver queueUrls;

    public SqsMessageTransport(SqsClient sqs, QueueUrlResolver queueUrls) {
        this.sqs = sqs;
        this.queueUrls = queueUrls;
    }

    @Override
    public void send(OutboxMessage message) {
        Map<String, MessageAttributeValue> attributes = new LinkedHashMap<>();
        attributes.put("type", text(message.getMessageType()));
        if (StringUtils.hasText(message.getCorrelationId())) {
            attributes.put("correlationId", text(message.getCorrelationId()));
        }
        if (StringUtils.hasText(message.getTraceparent())) {
            attributes.put("traceparent", text(message.getTraceparent()));
        }
        sqs.sendMessage(SendMessageRequest.builder()
                .queueUrl(queueUrls.urlOf(message.getDestination()))
                .messageBody(message.getBody())
                .messageGroupId(message.getGroupId())
                .messageDeduplicationId(message.getMessageId().toString())
                .messageAttributes(attributes)
                .build());
    }

    private static MessageAttributeValue text(String value) {
        return MessageAttributeValue.builder().dataType(STRING).stringValue(value).build();
    }
}
