package br.com.oficina.executionservice.messaging.adapter.in.sqs;

import br.com.oficina.executionservice.messaging.adapter.out.aws.QueueUrlResolver;
import br.com.oficina.executionservice.messaging.adapter.out.tracing.MicrometerMessageTracing;
import br.com.oficina.executionservice.messaging.application.CommandDispatcher;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.MessageCatalog;
import br.com.oficina.executionservice.messaging.domain.UnreadableMessageException;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.observability.BusinessMetrics;
import br.com.oficina.executionservice.shared.observability.CorrelationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Consome a fila FIFO {@code execution-commands} com long polling, numa thread própria. A mensagem só é apagada depois
 * que o {@link CommandDispatcher} confirma a transação no DynamoDB; se falhar, ela volta após o visibility timeout e, depois de
 * {@code maxReceiveCount} recebimentos, vai para a DLQ (configurada no Terraform). Mensagens ilegíveis também ficam
 * na fila, para chegarem à DLQ e poderem ser analisadas.
 * <p>
 * Ordem por saga: se uma mensagem falha, as seguintes do mesmo {@code MessageGroupId} no lote são puladas, para não
 * serem processadas na frente dela.
 */
@Component
@ConditionalOnProperty(prefix = "app.messaging", name = "enabled", havingValue = "true")
public class ExecutionCommandSqsListener implements SmartLifecycle {
    private static final Logger LOG = LoggerFactory.getLogger(ExecutionCommandSqsListener.class);
    private static final String UNKNOWN_TYPE = "desconhecido";

    private final SqsClient sqs;
    private final QueueUrlResolver queueUrls;
    private final CommandDispatcher dispatcher;
    private final MicrometerMessageTracing tracing;
    private final BusinessMetrics metrics;
    private final MessagingProperties properties;

    private volatile boolean running;
    private Thread worker;

    public ExecutionCommandSqsListener(SqsClient sqs, QueueUrlResolver queueUrls, CommandDispatcher dispatcher,
                                MicrometerMessageTracing tracing, BusinessMetrics metrics,
                                MessagingProperties properties) {
        this.sqs = sqs;
        this.queueUrls = queueUrls;
        this.dispatcher = dispatcher;
        this.tracing = tracing;
        this.metrics = metrics;
        this.properties = properties;
    }

    @Override
    public synchronized void start() {
        running = true;
        worker = Thread.ofPlatform().name("execution-command-listener").daemon(true).start(this::loop);
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // a thread do consumidor não pode morrer por um erro
    private void loop() {
        while (running) {
            try {
                pollOnce();
            } catch (RuntimeException e) {
                if (!running) {
                    break;
                }
                LOG.error("Falha ao consultar a fila de comandos; nova tentativa em {} ms",
                        properties.commands().errorBackoffMs(), e);
                pause(properties.commands().errorBackoffMs());
            }
        }
    }

    /** Um ciclo de long polling; devolve quantas mensagens foram apagadas da fila. */
    int pollOnce() {
        var queueUrl = queueUrls.urlOf(Destination.EXECUTION_COMMANDS);
        var response = sqs.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .waitTimeSeconds(properties.commands().waitTimeSeconds())
                .maxNumberOfMessages(properties.commands().maxMessages())
                .messageSystemAttributeNames(MessageSystemAttributeName.MESSAGE_GROUP_ID)
                .messageAttributeNames("All")
                .build());

        Set<String> blockedGroups = new HashSet<>();
        var deleted = 0;
        for (var message : response.messages()) {
            var group = message.attributes().get(MessageSystemAttributeName.MESSAGE_GROUP_ID);
            if (group != null && blockedGroups.contains(group)) {
                continue;
            }
            if (handle(message)) {
                sqs.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build());
                deleted++;
            } else if (group != null) {
                blockedGroups.add(group);
            }
        }
        return deleted;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // erro do handler: a mensagem volta para a fila
    private boolean handle(Message message) {
        // O atributo vem de fora: só nomes do catálogo viram tag de métrica e texto de log (cardinalidade e CRLF).
        var type = attribute(message, "type").filter(t -> MessageCatalog.commandClass(t).isPresent()).orElse(UNKNOWN_TYPE);
        var traceparent = attribute(message, "traceparent").orElse(null);
        attribute(message, "correlationId").filter(CorrelationId::isValid)
                .ifPresent(id -> MDC.put(CorrelationId.MDC_KEY, id));
        try {
            return tracing.inConsumerSpan(traceparent, "saga.command " + type, () -> {
                var result = dispatcher.dispatch(message.body());
                metrics.recordCommandReceived(type, result.outcome().name().toLowerCase(Locale.ROOT));
                LOG.info("Comando da saga {}: type={} sagaId={} messageId={}", result.outcome(), type,
                        result.metadata().sagaId(), result.metadata().messageId());
                return true;
            });
        } catch (UnreadableMessageException e) {
            metrics.recordCommandReceived(type, "unreadable");
            LOG.error("Mensagem ilegível na fila de comandos (sqsMessageId={}); fica para a DLQ: {}",
                    message.messageId(), e.getMessage());
            return false;
        } catch (RuntimeException e) {
            metrics.recordCommandReceived(type, "error");
            LOG.error("Erro ao processar comando {} (sqsMessageId={}); volta para a fila", type,
                    message.messageId(), e);
            return false;
        } finally {
            MDC.remove(CorrelationId.MDC_KEY);
        }
    }

    private static Optional<String> attribute(Message message, String name) {
        return Optional.ofNullable(message.messageAttributes().get(name)).map(MessageAttributeValue::stringValue);
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
