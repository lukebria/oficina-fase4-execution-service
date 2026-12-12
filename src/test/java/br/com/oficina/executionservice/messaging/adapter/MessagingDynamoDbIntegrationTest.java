package br.com.oficina.executionservice.messaging.adapter;

import br.com.oficina.executionservice.messaging.application.CommandDispatcher;
import br.com.oficina.executionservice.messaging.application.port.in.CommandHandler;
import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.application.port.out.ProcessedMessagePort;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoIniciado;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import br.com.oficina.executionservice.support.DynamoDbLocalTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Mensageria de ponta a ponta no DynamoDB Local: comando → resposta no outbox, idempotência e regras do relay. */
@SpringBootTest
@ActiveProfiles("test")
class MessagingDynamoDbIntegrationTest extends DynamoDbLocalTest {
    private static final Instant FAR_FUTURE = Instant.parse("2100-01-01T00:00:00Z");

    @Autowired
    CommandDispatcher dispatcher;
    @Autowired
    OutboxRepositoryPort outbox;
    @Autowired
    ProcessedMessagePort processed;
    @Autowired
    UnitOfWorkFactory unitOfWork;

    /** Handler de teste: responde DiagnosticoIniciado a qualquer comando (o fluxo real entra no passo 4). */
    @TestConfiguration
    static class ReplyingHandler {
        @Bean
        @Primary
        CommandHandler replyingCommandHandler(ReplyPublisher replies) {
            return (metadata, command, work) -> replies.reply(metadata, new DiagnosticoIniciado(command.osId(), Instant.now()), work);
        }
    }

    private static String command(UUID messageId, UUID sagaId) throws IOException {
        var example = Files.readString(Path.of("docs", "contracts", "commands", "IniciarDiagnostico.json"));
        return example.replaceFirst("\"messageId\"\s*:\s*\"[^\"]+\"", "\"messageId\": \"" + messageId + "\"")
                .replaceFirst("\"sagaId\"\s*:\s*\"[^\"]+\"", "\"sagaId\": \"" + sagaId + "\"");
    }

    private long pendingOf(UUID sagaId) {
        return outbox.nextBatch(FAR_FUTURE, 100).stream().filter(m -> sagaId.toString().equals(m.getGroupId())).count();
    }

    @Test
    void commandShouldBeProcessedOnceAndProduceOneReply() throws IOException {
        var messageId = UUID.randomUUID();
        var sagaId = UUID.randomUUID();

        assertThat(dispatcher.dispatch(command(messageId, sagaId)).outcome()).isEqualTo(CommandDispatcher.Outcome.PROCESSED);
        assertThat(dispatcher.dispatch(command(messageId, sagaId)).outcome()).isEqualTo(CommandDispatcher.Outcome.DUPLICATE);

        assertThat(processed.exists(messageId)).isTrue();
        assertThat(pendingOf(sagaId)).isEqualTo(1);
    }

    @Test
    void processedConditionShouldCatchARaceThatPassedTheShortcut() throws IOException {
        var messageId = UUID.randomUUID();
        var sagaId = UUID.randomUUID();
        dispatcher.dispatch(command(messageId, sagaId));

        // segunda gravação do mesmo messageId, como se outra réplica tivesse passado pelo atalho ao mesmo tempo
        var work = unitOfWork.begin();
        processed.register(new br.com.oficina.executionservice.messaging.domain.MessageMetadata(messageId, "IniciarDiagnostico",
                sagaId, "c", Instant.now()), work);
        org.assertj.core.api.Assertions.assertThatThrownBy(work::commit)
                .isInstanceOfSatisfying(br.com.oficina.executionservice.shared.transaction.WriteConflictException.class,
                        conflict -> assertThat(conflict.failed(ProcessedMessagePort.LABEL)).isTrue());
        assertThat(pendingOf(sagaId)).isEqualTo(1);
    }

    @Test
    void relayShouldTakeOnlyTheOldestPendingOfEachSagaAndRespectBackoff() {
        var sagaId = UUID.randomUUID();
        var base = Instant.parse("2030-01-01T10:00:00Z");
        var first = OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "DiagnosticoIniciado", sagaId,
                sagaId.toString(), "c", null, "{\"n\":1}", base);
        var second = OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "DiagnosticoConcluido", sagaId,
                sagaId.toString(), "c", null, "{\"n\":2}", base.plusMillis(1));
        var work = unitOfWork.begin();
        outbox.add(second, work);
        outbox.add(first, work);
        work.commit();

        var batch = outbox.nextBatch(FAR_FUTURE, 100).stream().filter(m -> sagaId.equals(m.getSagaId())).toList();
        assertThat(batch).extracting(OutboxMessage::getMessageId).containsExactly(first.getMessageId());

        // a mais antiga falha e espera o backoff: a seguinte não pode passar na frente
        first.registerFailure("SQS fora do ar", base.plusSeconds(1), 10);
        outbox.update(first);
        assertThat(outbox.nextBatch(base.plusSeconds(1), 100).stream().filter(m -> sagaId.equals(m.getSagaId()))).isEmpty();

        // enviada: some das pendentes e a seguinte é liberada
        first.markSent(base.plusSeconds(5));
        outbox.update(first);
        var next = outbox.nextBatch(FAR_FUTURE, 100).stream().filter(m -> sagaId.equals(m.getSagaId())).toList();
        assertThat(next).extracting(OutboxMessage::getMessageId).containsExactly(second.getMessageId());
        assertThat(next.getFirst().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(next.getFirst().getBody()).isEqualTo("{\"n\":2}");

        // outra réplica tentando gravar de novo uma mensagem já enviada não volta o estado
        var stale = OutboxMessage.pending(first.getMessageId(), Destination.OS_SAGA_REPLIES, "DiagnosticoIniciado", sagaId,
                sagaId.toString(), "c", null, "{\"n\":1}", base);
        stale.registerFailure("atrasada", base, 10);
        outbox.update(stale);
        assertThat(outbox.nextBatch(FAR_FUTURE, 100).stream().filter(m -> sagaId.equals(m.getSagaId())))
                .extracting(OutboxMessage::getMessageId).containsExactly(second.getMessageId());
    }
}
