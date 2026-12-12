package br.com.oficina.executionservice.messaging.adapter.out.dynamodb;

import br.com.oficina.executionservice.messaging.application.port.out.ProcessedMessagePort;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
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
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/** Mensagens já processadas na tabela {@code <prefixo>-processed-messages}, com TTL de {@code retention} dias. */
@Component
public class ProcessedMessageDynamoDbAdapter implements ProcessedMessagePort, ProvisionedTable {
    static final String TABLE_SUFFIX = "processed-messages";
    private static final Logger LOG = LoggerFactory.getLogger(ProcessedMessageDynamoDbAdapter.class);
    private static final TableSchema<ProcessedMessageRecord> SCHEMA = TableSchema.fromBean(ProcessedMessageRecord.class);
    private static final String MESSAGE_ID = "messageId";

    private final DynamoDbClient client;
    private final DynamoDbTable<ProcessedMessageRecord> table;
    private final Duration retention;
    private final Clock clock;

    public ProcessedMessageDynamoDbAdapter(DynamoDbClient client, DynamoDbEnhancedClient enhanced,
                                           DynamoDbProperties dynamoDb, MessagingProperties messaging, Clock clock) {
        this.client = client;
        this.table = enhanced.table(dynamoDb.tableName(TABLE_SUFFIX), SCHEMA);
        this.retention = Duration.ofDays(messaging.retention().processedMessageDays());
        this.clock = clock;
    }

    @Override
    public boolean exists(UUID messageId) {
        return table.getItem(Key.builder().partitionValue(messageId.toString()).build()) != null;
    }

    @Override
    public void register(MessageMetadata metadata, UnitOfWork unitOfWork) {
        var now = clock.instant();
        var item = new ProcessedMessageRecord();
        item.setMessageId(metadata.messageId().toString());
        item.setMessageType(metadata.type());
        item.setSagaId(metadata.sagaId() == null ? null : metadata.sagaId().toString());
        item.setProcessedAt(DynamoDbTimes.sortable(now));
        item.setExpiresAt(DynamoDbTimes.epochSeconds(now.plus(retention)));
        var put = Put.builder()
                .tableName(table.tableName())
                .item(SCHEMA.itemToMap(item, true))
                .conditionExpression("attribute_not_exists(" + MESSAGE_ID + ")")
                .build();
        DynamoDbUnitOfWork.of(unitOfWork).add(LABEL, TransactWriteItem.builder().put(put).build());
    }

    @Override
    public void createIfMissing() {
        try {
            client.createTable(CreateTableRequest.builder()
                    .tableName(table.tableName())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .attributeDefinitions(AttributeDefinition.builder()
                            .attributeName(MESSAGE_ID).attributeType(ScalarAttributeType.S).build())
                    .keySchema(KeySchemaElement.builder().attributeName(MESSAGE_ID).keyType(KeyType.HASH).build())
                    .build());
            client.waiter().waitUntilTableExists(b -> b.tableName(table.tableName()));
        } catch (ResourceInUseException alreadyExists) {
            LOG.debug("Tabela {} já existe", table.tableName());
        }
    }
}
