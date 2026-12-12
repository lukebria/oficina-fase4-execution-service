package br.com.oficina.executionservice.messaging.adapter.out.dynamodb;

import br.com.oficina.executionservice.messaging.application.port.out.OutboxRepositoryPort;
import br.com.oficina.executionservice.messaging.domain.OutboxMessage;
import br.com.oficina.executionservice.messaging.domain.OutboxStatus;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.config.MessagingProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbTimes;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import br.com.oficina.executionservice.shared.dynamodb.ProvisionedTable;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.PutItemEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.Projection;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Outbox na tabela {@code <prefixo>-outbox}, com o índice {@code status-createdAt} para o relay. */
@Component
public class OutboxDynamoDbAdapter implements OutboxRepositoryPort, ProvisionedTable {
    static final String TABLE_SUFFIX = "outbox";
    /** Quantas pendentes ler por ciclo para escolher uma por grupo (o lote enviado é menor ou igual ao limite). */
    static final int SCAN_FACTOR = 4;
    private static final Logger LOG = LoggerFactory.getLogger(OutboxDynamoDbAdapter.class);
    private static final TableSchema<OutboxRecord> SCHEMA = TableSchema.fromBean(OutboxRecord.class);
    private static final String MESSAGE_ID = "messageId";
    private static final String STATUS = "status";
    private static final String CREATED_AT = "createdAt";

    private final DynamoDbClient client;
    private final DynamoDbTable<OutboxRecord> table;
    private final Duration sentRetention;

    public OutboxDynamoDbAdapter(DynamoDbClient client, DynamoDbEnhancedClient enhanced, DynamoDbProperties dynamoDb,
                                 MessagingProperties messaging) {
        this.client = client;
        this.table = enhanced.table(dynamoDb.tableName(TABLE_SUFFIX), SCHEMA);
        this.sentRetention = Duration.ofDays(messaging.retention().sentOutboxDays());
    }

    @Override
    public void add(OutboxMessage message, UnitOfWork unitOfWork) {
        var put = Put.builder()
                .tableName(table.tableName())
                .item(SCHEMA.itemToMap(OutboxRecord.from(message, null), true))
                .conditionExpression("attribute_not_exists(" + MESSAGE_ID + ")")
                .build();
        DynamoDbUnitOfWork.of(unitOfWork).add("outbox:" + message.getMessageId(), TransactWriteItem.builder().put(put).build());
    }

    @Override
    public List<OutboxMessage> nextBatch(Instant now, int limit) {
        var pending = table.index(OutboxRecord.STATUS_INDEX).query(QueryEnhancedRequest.builder()
                .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(OutboxStatus.PENDING.name()).build()))
                .scanIndexForward(true)
                .limit(limit * SCAN_FACTOR)
                .build());
        var seenGroups = new HashSet<String>();
        var batch = new ArrayList<OutboxMessage>();
        var candidates = pending.stream().flatMap(page -> page.items().stream()).limit((long) limit * SCAN_FACTOR).toList();
        for (var item : candidates) {
            // Só a mais antiga de cada grupo: se ela ainda não pode sair (backoff), o grupo inteiro espera
            if (seenGroups.add(item.getGroupId()) && item.dueAt(now)) {
                batch.add(item.toDomain());
                if (batch.size() == limit) {
                    break;
                }
            }
        }
        return batch;
    }

    /** Grava o resultado só se a mensagem ainda estiver pendente (outra réplica pode ter enviado antes). */
    @Override
    public void update(OutboxMessage message) {
        var expiresAt = message.getStatus() == OutboxStatus.SENT && message.getSentAt() != null
                ? DynamoDbTimes.epochSeconds(message.getSentAt().plus(sentRetention))
                : null;
        try {
            table.putItem(PutItemEnhancedRequest.builder(OutboxRecord.class)
                    .item(OutboxRecord.from(message, expiresAt))
                    .conditionExpression(Expression.builder()
                            .expression("#status = :pending")
                            .putExpressionName("#status", STATUS)
                            .putExpressionValue(":pending", AttributeValue.fromS(OutboxStatus.PENDING.name()))
                            .build())
                    .build());
        } catch (ConditionalCheckFailedException alreadyHandled) {
            LOG.debug("Outbox: {} já tinha sido tratada por outra réplica", message.getMessageId());
        }
    }

    @Override
    public void createIfMissing() {
        try {
            client.createTable(CreateTableRequest.builder()
                    .tableName(table.tableName())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .attributeDefinitions(attribute(MESSAGE_ID), attribute(STATUS), attribute(CREATED_AT))
                    .keySchema(KeySchemaElement.builder().attributeName(MESSAGE_ID).keyType(KeyType.HASH).build())
                    .globalSecondaryIndexes(GlobalSecondaryIndex.builder()
                            .indexName(OutboxRecord.STATUS_INDEX)
                            .keySchema(KeySchemaElement.builder().attributeName(STATUS).keyType(KeyType.HASH).build(),
                                    KeySchemaElement.builder().attributeName(CREATED_AT).keyType(KeyType.RANGE).build())
                            .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                            .build())
                    .build());
            client.waiter().waitUntilTableExists(b -> b.tableName(table.tableName()));
        } catch (ResourceInUseException alreadyExists) {
            LOG.debug("Tabela {} já existe", table.tableName());
        }
    }

    private static AttributeDefinition attribute(String name) {
        return AttributeDefinition.builder().attributeName(name).attributeType(ScalarAttributeType.S).build();
    }
}
