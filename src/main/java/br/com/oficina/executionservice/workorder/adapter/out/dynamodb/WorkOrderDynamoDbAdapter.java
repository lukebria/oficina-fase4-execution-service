package br.com.oficina.executionservice.workorder.adapter.out.dynamodb;

import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import br.com.oficina.executionservice.shared.dynamodb.ProvisionedTable;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** OS do Execution na tabela {@code <prefixo>-work-orders}, com lock otimista ({@code version}). */
@Component
public class WorkOrderDynamoDbAdapter implements WorkOrderRepositoryPort, ProvisionedTable {
    static final String TABLE_SUFFIX = "work-orders";
    private static final Logger LOG = LoggerFactory.getLogger(WorkOrderDynamoDbAdapter.class);
    private static final TableSchema<WorkOrderRecord> SCHEMA = TableSchema.fromBean(WorkOrderRecord.class);
    private static final String OS_ID = "osId";
    private static final String STATUS = "status";
    private static final String UPDATED_AT = "updatedAt";

    private final DynamoDbClient client;
    private final DynamoDbTable<WorkOrderRecord> table;

    public WorkOrderDynamoDbAdapter(DynamoDbClient client, DynamoDbEnhancedClient enhanced, DynamoDbProperties properties) {
        this.client = client;
        this.table = enhanced.table(properties.tableName(TABLE_SUFFIX), SCHEMA);
    }

    @Override
    public Optional<WorkOrder> findById(Long osId) {
        return Optional.ofNullable(table.getItem(Key.builder().partitionValue(osId).build())).map(WorkOrderRecord::toDomain);
    }

    @Override
    public List<WorkOrder> findByStatus(WorkOrderStatus status) {
        return table.index(WorkOrderRecord.STATUS_INDEX).query(QueryEnhancedRequest.builder()
                        .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(status.name()).build()))
                        .scanIndexForward(true)
                        .build())
                .stream().flatMap(page -> page.items().stream())
                .map(WorkOrderRecord::toDomain)
                .toList();
    }

    @Override
    public void create(WorkOrder order, UnitOfWork unitOfWork) {
        var item = SCHEMA.itemToMap(WorkOrderRecord.from(order, 1), true);
        var write = TransactWriteItem.builder().put(put -> put
                .tableName(table.tableName())
                .item(item)
                .conditionExpression("attribute_not_exists(" + OS_ID + ")")).build();
        DynamoDbUnitOfWork.of(unitOfWork).add(WorkOrderRepositoryPort.label(order.getOsId()), write);
    }

    @Override
    public void update(WorkOrder order, UnitOfWork unitOfWork) {
        var item = SCHEMA.itemToMap(WorkOrderRecord.from(order, order.getVersion() + 1), true);
        var write = TransactWriteItem.builder().put(put -> put
                .tableName(table.tableName())
                .item(item)
                .conditionExpression("version = :expected")
                .expressionAttributeValues(Map.of(":expected", AttributeValue.fromN(Long.toString(order.getVersion())))))
                .build();
        DynamoDbUnitOfWork.of(unitOfWork).add(WorkOrderRepositoryPort.label(order.getOsId()), write);
    }

    @Override
    public void createIfMissing() {
        try {
            client.createTable(CreateTableRequest.builder()
                    .tableName(table.tableName())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .attributeDefinitions(
                            AttributeDefinition.builder().attributeName(OS_ID).attributeType(ScalarAttributeType.N).build(),
                            AttributeDefinition.builder().attributeName(STATUS).attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder().attributeName(UPDATED_AT).attributeType(ScalarAttributeType.S).build())
                    .keySchema(KeySchemaElement.builder().attributeName(OS_ID).keyType(KeyType.HASH).build())
                    .globalSecondaryIndexes(GlobalSecondaryIndex.builder()
                            .indexName(WorkOrderRecord.STATUS_INDEX)
                            .keySchema(KeySchemaElement.builder().attributeName(STATUS).keyType(KeyType.HASH).build(),
                                    KeySchemaElement.builder().attributeName(UPDATED_AT).keyType(KeyType.RANGE).build())
                            .projection(projection -> projection.projectionType(ProjectionType.ALL))
                            .build())
                    .build());
            client.waiter().waitUntilTableExists(b -> b.tableName(table.tableName()));
        } catch (ResourceInUseException alreadyExists) {
            LOG.debug("Tabela {} já existe", table.tableName());
        }
    }
}
