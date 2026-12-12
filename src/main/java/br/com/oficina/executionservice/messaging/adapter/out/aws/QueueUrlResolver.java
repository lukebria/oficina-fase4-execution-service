package br.com.oficina.executionservice.messaging.adapter.out.aws;

import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Descobre a URL das filas pelo nome ({@code GetQueueUrl}), sem depender do state do Terraform do OS Service. A URL
 * fica em cache depois da 1ª consulta.
 */
@Component
@ConditionalOnProperty(prefix = "app.messaging", name = "enabled", havingValue = "true")
public class QueueUrlResolver {
    private static final String NAME_FORMAT = "oficina-fase4-%s-%s.fifo";

    private final SqsClient sqs;
    private final MessagingProperties properties;
    private final Map<Destination, String> cache = new ConcurrentHashMap<>();

    public QueueUrlResolver(SqsClient sqs, MessagingProperties properties) {
        this.sqs = sqs;
        this.properties = properties;
    }

    public static String queueName(Destination destination, String env) {
        return NAME_FORMAT.formatted(destination.getNameSuffix(), env);
    }

    public String urlOf(Destination destination) {
        return cache.computeIfAbsent(destination, d -> sqs.getQueueUrl(GetQueueUrlRequest.builder()
                .queueName(queueName(d, properties.env()))
                .build()).queueUrl());
    }
}
