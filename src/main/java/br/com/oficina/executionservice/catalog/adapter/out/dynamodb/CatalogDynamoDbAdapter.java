package br.com.oficina.executionservice.catalog.adapter.out.dynamodb;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.application.port.out.StockConflictException;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.dynamodb.ProvisionedTable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Catálogo e estoque na tabela {@code <prefixo>-catalog}. */
@Component
public class CatalogDynamoDbAdapter implements CatalogRepositoryPort, ProvisionedTable {
    public static final String TABLE_SUFFIX = "catalog";
    private static final Logger LOG = LoggerFactory.getLogger(CatalogDynamoDbAdapter.class);
    private static final TableSchema<CatalogItemRecord> SCHEMA = TableSchema.fromBean(CatalogItemRecord.class);
    private static final String TYPE_ALIAS = "#type";

    private final DynamoDbClient client;
    private final DynamoDbTable<CatalogItemRecord> table;
    private final Clock clock;

    public CatalogDynamoDbAdapter(DynamoDbClient client, DynamoDbEnhancedClient enhanced, DynamoDbProperties properties,
                                  Clock clock) {
        this.client = client;
        this.table = enhanced.table(properties.tableName(TABLE_SUFFIX), SCHEMA);
        this.clock = clock;
    }

    @Override
    public CatalogItem save(CatalogItem item) {
        table.putItem(CatalogItemRecord.from(item));
        return item;
    }

    @Override
    public Optional<CatalogItem> findById(String id) {
        return Optional.ofNullable(table.getItem(Key.builder().partitionValue(id).build()))
                .map(CatalogItemRecord::toDomain);
    }

    @Override
    public List<CatalogItem> findByType(CatalogItemType type) {
        var filter = Expression.builder()
                .expression(TYPE_ALIAS + " = :type")
                .putExpressionName(TYPE_ALIAS, "type")
                .putExpressionValue(":type", AttributeValue.fromS(type.name()))
                .build();
        return table.scan(ScanEnhancedRequest.builder().filterExpression(filter).build())
                .items().stream()
                .map(CatalogItemRecord::toDomain)
                .toList();
    }

    @Override
    public boolean isEmpty() {
        return table.scan(ScanEnhancedRequest.builder().limit(1).build()).items().stream().findAny().isEmpty();
    }

    /**
     * {@code SET stock = stock + :delta} com a condição {@code stock >= :required} (o quanto sai do estoque), numa única
     * escrita: duas requisições simultâneas pela última unidade nunca deixam o estoque negativo.
     */
    @Override
    public CatalogItem adjustStock(String partId, int delta) {
        var request = UpdateItemRequest.builder()
                .tableName(table.tableName())
                .key(Map.of("id", AttributeValue.fromS(partId)))
                .updateExpression("SET stock = stock + :delta, updatedAt = :now")
                .conditionExpression("attribute_exists(id) AND " + TYPE_ALIAS + " = :part AND stock >= :required")
                .expressionAttributeNames(Map.of(TYPE_ALIAS, "type"))
                .expressionAttributeValues(Map.of(
                        ":delta", AttributeValue.fromN(Integer.toString(delta)),
                        ":now", AttributeValue.fromS(clock.instant().toString()),
                        ":part", AttributeValue.fromS(CatalogItemType.PART.name()),
                        ":required", AttributeValue.fromN(Integer.toString(Math.max(0, -delta)))))
                .returnValues(ReturnValue.ALL_NEW)
                .build();
        try {
            return SCHEMA.mapToItem(client.updateItem(request).attributes()).toDomain();
        } catch (ConditionalCheckFailedException rejected) {
            throw new StockConflictException("Ajuste de " + delta + " recusado para " + partId);
        }
    }

    @Override
    public void createIfMissing() {
        try {
            client.createTable(CreateTableRequest.builder()
                    .tableName(table.tableName())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .attributeDefinitions(AttributeDefinition.builder()
                            .attributeName("id").attributeType(ScalarAttributeType.S).build())
                    .keySchema(KeySchemaElement.builder().attributeName("id").keyType(KeyType.HASH).build())
                    .build());
            client.waiter().waitUntilTableExists(b -> b.tableName(table.tableName()));
        } catch (ResourceInUseException alreadyExists) {
            LOG.debug("Tabela {} já existe", table.tableName());
        }
    }
}
