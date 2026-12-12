package br.com.oficina.executionservice.messaging.adapter;

import br.com.oficina.executionservice.messaging.adapter.out.dynamodb.OutboxDynamoDbAdapter;
import br.com.oficina.executionservice.messaging.adapter.out.dynamodb.OutboxRecord;
import br.com.oficina.executionservice.messaging.adapter.out.dynamodb.ProcessedMessageDynamoDbAdapter;
import br.com.oficina.executionservice.messaging.adapter.out.dynamodb.ProcessedMessageRecord;
import br.com.oficina.executionservice.messaging.application.port.out.ProcessedMessagePort;
import br.com.oficina.executionservice.messaging.domain.Destination;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbIndex;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.enhanced.dynamodb.model.PutItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mapeamento, expressões e criação das tabelas da mensageria com o SDK simulado (roda sem Docker). O comportamento real
 * fica no MessagingDynamoDbIntegrationTest, no DynamoDB Local.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class MessagingDynamoDbAdaptersTest {
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final TableSchema<OutboxRecord> OUTBOX_SCHEMA = TableSchema.fromBean(OutboxRecord.class);

    private final DynamoDbClient client = mock(DynamoDbClient.class);
    private final DynamoDbEnhancedClient enhanced = mock(DynamoDbEnhancedClient.class);
    private final DynamoDbTable outboxTable = mock(DynamoDbTable.class);
    private final DynamoDbTable processedTable = mock(DynamoDbTable.class);
    private final DynamoDbIndex statusIndex = mock(DynamoDbIndex.class);
    private final MessagingProperties messaging = new MessagingProperties(true, "homolog", "us-east-1", null,
            new MessagingProperties.Outbox(1000, 25, 10), new MessagingProperties.Commands(20, 10, 5000),
            new MessagingProperties.Retention(7, 14));
    private OutboxDynamoDbAdapter outbox;
    private ProcessedMessageDynamoDbAdapter processed;

    @BeforeEach
    void setUp() {
        when(enhanced.table(eq("p-outbox"), any(TableSchema.class))).thenReturn(outboxTable);
        when(enhanced.table(eq("p-processed-messages"), any(TableSchema.class))).thenReturn(processedTable);
        when(outboxTable.tableName()).thenReturn("p-outbox");
        when(processedTable.tableName()).thenReturn("p-processed-messages");
        when(outboxTable.index(anyString())).thenReturn(statusIndex);
        var dynamo = new DynamoDbProperties("us-east-1", null, "p", false);
        outbox = new OutboxDynamoDbAdapter(client, enhanced, dynamo, messaging);
        processed = new ProcessedMessageDynamoDbAdapter(client, enhanced, dynamo, messaging, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static OutboxMessage message(UUID sagaId, Instant createdAt) {
        return OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "ExecucaoIniciada", sagaId,
                sagaId.toString(), "corr", "00-tp-01", "{\"osId\":42}", createdAt);
    }

    private static OutboxRecord recordOf(OutboxMessage message) {
        return OUTBOX_SCHEMA.mapToItem(OUTBOX_SCHEMA.itemToMap(toRecord(message), true));
    }

    private static OutboxRecord toRecord(OutboxMessage message) {
        var r = new OutboxRecord();
        r.setMessageId(message.getMessageId().toString());
        r.setStatus(message.getStatus().name());
        r.setCreatedAt(br.com.oficina.executionservice.shared.dynamodb.DynamoDbTimes.sortable(message.getCreatedAt()));
        r.setDestination(message.getDestination().name());
        r.setMessageType(message.getMessageType());
        r.setSagaId(message.getSagaId().toString());
        r.setGroupId(message.getGroupId());
        r.setCorrelationId(message.getCorrelationId());
        r.setTraceparent(message.getTraceparent());
        r.setBody(message.getBody());
        r.setAttempts(message.getAttempts());
        r.setNextAttemptAt(br.com.oficina.executionservice.shared.dynamodb.DynamoDbTimes.sortable(message.getNextAttemptAt()));
        return r;
    }

    @Test
    void addShouldPutConditionallyInsideTheTransaction() {
        var work = new DynamoDbUnitOfWork(client);
        var message = message(UUID.randomUUID(), NOW);

        outbox.add(message, work);
        work.commit();

        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        var put = request.getValue().transactItems().getFirst().put();
        assertThat(put.tableName()).isEqualTo("p-outbox");
        assertThat(put.conditionExpression()).isEqualTo("attribute_not_exists(messageId)");
        assertThat(put.item().get("status").s()).isEqualTo("PENDING");
        assertThat(put.item().get("createdAt").s()).isEqualTo("2026-12-12T10:00:00.000000000Z");
        assertThat(put.item().get("groupId").s()).isEqualTo(message.getGroupId());
        assertThat(put.item()).doesNotContainKey("expiresAt");
    }

    @Test
    void nextBatchShouldPickOldestDuePerGroup() {
        var sagaA = UUID.randomUUID();
        var sagaB = UUID.randomUUID();
        var sagaC = UUID.randomUUID();
        var a1 = message(sagaA, NOW.minusSeconds(30));
        var a2 = message(sagaA, NOW.minusSeconds(20));
        var b1 = message(sagaB, NOW.minusSeconds(10));
        b1.registerFailure("erro", NOW, 10); // em backoff: o grupo B espera
        var c1 = message(sagaC, NOW.minusSeconds(5));
        SdkIterable<Page<OutboxRecord>> pages = () -> List.of(
                Page.create(List.of(recordOf(a1), recordOf(a2), recordOf(b1), recordOf(c1)))).iterator();
        when(statusIndex.query(any(QueryEnhancedRequest.class))).thenReturn(pages);

        var batch = outbox.nextBatch(NOW, 10);

        assertThat(batch).extracting(OutboxMessage::getMessageId).containsExactly(a1.getMessageId(), c1.getMessageId());
        assertThat(batch.getFirst().getCorrelationId()).isEqualTo("corr");
        assertThat(batch.getFirst().getCreatedAt()).isEqualTo(a1.getCreatedAt());
        var query = ArgumentCaptor.forClass(QueryEnhancedRequest.class);
        verify(statusIndex).query(query.capture());
        assertThat(query.getValue().scanIndexForward()).isTrue();
    }

    @Test
    void nextBatchShouldStopAtTheLimit() {
        var first = message(UUID.randomUUID(), NOW.minusSeconds(2));
        var second = message(UUID.randomUUID(), NOW.minusSeconds(1));
        SdkIterable<Page<OutboxRecord>> pages = () -> List.of(Page.create(List.of(recordOf(first), recordOf(second)))).iterator();
        when(statusIndex.query(any(QueryEnhancedRequest.class))).thenReturn(pages);

        assertThat(outbox.nextBatch(NOW, 1)).extracting(OutboxMessage::getMessageId).containsExactly(first.getMessageId());
    }

    @Test
    void updateShouldSetTtlWhenSentAndTolerateAnotherReplica() {
        var message = message(UUID.randomUUID(), NOW);
        message.markSent(NOW);

        outbox.update(message);

        var request = ArgumentCaptor.forClass(PutItemEnhancedRequest.class);
        verify(outboxTable).putItem(request.capture());
        var item = (OutboxRecord) request.getValue().item();
        assertThat(item.getStatus()).isEqualTo(OutboxStatus.SENT.name());
        assertThat(item.getExpiresAt()).isEqualTo(NOW.plusSeconds(7L * 24 * 3600).getEpochSecond());
        assertThat(item.getSentAt()).isNotNull();
        assertThat(request.getValue().conditionExpression().expression()).isEqualTo("#status = :pending");

        var failing = message(UUID.randomUUID(), NOW);
        failing.registerFailure("erro", NOW, 10);
        doThrow(ConditionalCheckFailedException.builder().message("já enviada").build())
                .when(outboxTable).putItem(any(PutItemEnhancedRequest.class));
        outbox.update(failing);
        verify(outboxTable, times(2)).putItem(any(PutItemEnhancedRequest.class));
    }

    @Test
    void processedShouldCheckAndRegisterWithTtl() {
        var messageId = UUID.randomUUID();
        when(processedTable.getItem(any(Key.class))).thenReturn(new ProcessedMessageRecord(), (Object) null);

        assertThat(processed.exists(messageId)).isTrue();
        assertThat(processed.exists(messageId)).isFalse();

        var work = new DynamoDbUnitOfWork(client);
        processed.register(new MessageMetadata(messageId, "ExecutarServico", UUID.randomUUID(), "c", NOW), work);
        work.commit();
        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        var put = request.getValue().transactItems().getFirst().put();
        assertThat(put.tableName()).isEqualTo("p-processed-messages");
        assertThat(put.conditionExpression()).isEqualTo("attribute_not_exists(messageId)");
        assertThat(put.item().get("messageType").s()).isEqualTo("ExecutarServico");
        assertThat(put.item().get("expiresAt").n()).isEqualTo(Long.toString(NOW.plusSeconds(14L * 24 * 3600).getEpochSecond()));
        assertThat(ProcessedMessagePort.LABEL).isEqualTo("processed-message");
    }

    @Test
    void createIfMissingShouldCreateTablesWithIndexAndTolerateExisting() {
        var waiter = mock(DynamoDbWaiter.class);
        when(client.waiter()).thenReturn(waiter);

        outbox.createIfMissing();
        processed.createIfMissing();

        var requests = ArgumentCaptor.forClass(CreateTableRequest.class);
        verify(client, times(2)).createTable(requests.capture());
        var outboxTableRequest = requests.getAllValues().getFirst();
        assertThat(outboxTableRequest.tableName()).isEqualTo("p-outbox");
        assertThat(outboxTableRequest.globalSecondaryIndexes()).singleElement()
                .satisfies(index -> assertThat(index.indexName()).isEqualTo("status-createdAt"));
        assertThat(requests.getAllValues().get(1).tableName()).isEqualTo("p-processed-messages");
        verify(waiter, times(2)).waitUntilTableExists(any(Consumer.class));

        when(client.createTable(any(CreateTableRequest.class))).thenThrow(ResourceInUseException.builder().message("existe").build());
        outbox.createIfMissing();
        processed.createIfMissing();
        verify(waiter, times(2)).waitUntilTableExists(any(Consumer.class));
    }
}
