package br.com.oficina.executionservice.catalog.adapter;

import br.com.oficina.executionservice.catalog.adapter.out.dynamodb.CatalogDynamoDbAdapter;
import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.application.port.out.StockConflictException;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.PageIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mapeamento e expressões do adapter com o SDK simulado (roda sem Docker). O comportamento real da escrita condicional
 * é coberto pelo CatalogDynamoDbIntegrationTest, no DynamoDB Local.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
class CatalogDynamoDbAdapterTest {
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final TableSchema SCHEMA = TableSchema.fromBean(
            br.com.oficina.executionservice.catalog.adapter.out.dynamodb.CatalogItemRecord.class);

    private final DynamoDbClient client = mock(DynamoDbClient.class);
    private final DynamoDbEnhancedClient enhanced = mock(DynamoDbEnhancedClient.class);
    private final DynamoDbTable table = mock(DynamoDbTable.class);
    private CatalogDynamoDbAdapter adapter;

    @BeforeEach
    void setUp() {
        when(enhanced.table(eq("p-catalog"), any(TableSchema.class))).thenReturn(table);
        when(table.tableName()).thenReturn("p-catalog");
        adapter = new CatalogDynamoDbAdapter(client, enhanced, new DynamoDbProperties("us-east-1", null, "p", false),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static CatalogItem part(int stock) {
        return CatalogItem.newPart("part-vela", "Vela", "desc", new BigDecimal("12.50"), "VELA-1", stock, 2, NOW);
    }

    private Object roundTrip(CatalogItem item) {
        adapter.save(item);
        var captor = ArgumentCaptor.forClass(Object.class);
        verify(table).putItem(captor.capture());
        return captor.getValue();
    }

    @Test
    void saveAndFindShouldMapAllFields() {
        var stored = roundTrip(part(4));
        when(table.getItem(any(Key.class))).thenReturn(stored);

        var found = adapter.findById("part-vela").orElseThrow();

        assertThat(found.getType()).isEqualTo(CatalogItemType.PART);
        assertThat(found.getName()).isEqualTo("Vela");
        assertThat(found.getDescription()).isEqualTo("desc");
        assertThat(found.getUnitPrice()).isEqualByComparingTo("12.50");
        assertThat(found.getSku()).isEqualTo("VELA-1");
        assertThat(found.getStock()).isEqualTo(4);
        assertThat(found.getMinStock()).isEqualTo(2);
        assertThat(found.isActive()).isTrue();
        assertThat(found.getCreatedAt()).isEqualTo(NOW);
        assertThat(found.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void serviceShouldBeStoredWithoutStock() {
        var stored = roundTrip(CatalogItem.newService("svc-x", "Alinhamento", null, BigDecimal.TEN, 40, NOW));
        when(table.getItem(any(Key.class))).thenReturn(stored);

        var found = adapter.findById("svc-x").orElseThrow();

        assertThat(found.getEstimatedMinutes()).isEqualTo(40);
        assertThat(found.getStock()).isZero();
    }

    @Test
    void findByIdShouldBeEmptyWhenMissing() {
        assertThat(adapter.findById("part-nada")).isEmpty();
    }

    @Test
    void findByTypeAndIsEmptyShouldScan() {
        var stored = roundTrip(part(1));
        var pages = mock(PageIterable.class);
        SdkIterable items = () -> List.of(stored).iterator();
        when(pages.items()).thenReturn(items);
        when(table.scan(any(ScanEnhancedRequest.class))).thenReturn(pages);

        assertThat(adapter.findByType(CatalogItemType.PART)).extracting(CatalogItem::getId).containsExactly("part-vela");
        assertThat(adapter.isEmpty()).isFalse();

        var request = ArgumentCaptor.forClass(ScanEnhancedRequest.class);
        verify(table, times(2)).scan(request.capture());
        assertThat(request.getAllValues().get(0).filterExpression().expression()).isEqualTo("#type = :type");
        assertThat(request.getAllValues().get(1).limit()).isEqualTo(1);
    }

    @Test
    void adjustStockShouldUseConditionalUpdate() {
        var attributes = SCHEMA.itemToMap(roundTrip(part(1)), true);
        when(client.updateItem(any(UpdateItemRequest.class))).thenReturn(UpdateItemResponse.builder().attributes(attributes).build());

        var updated = adapter.adjustStock("part-vela", -3);

        assertThat(updated.getStock()).isEqualTo(1);
        var request = ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(request.capture());
        assertThat(request.getValue().tableName()).isEqualTo("p-catalog");
        assertThat(request.getValue().updateExpression()).isEqualTo("SET stock = stock + :delta, updatedAt = :now");
        assertThat(request.getValue().conditionExpression()).contains("stock >= :required").contains("#type = :part");
        assertThat(request.getValue().expressionAttributeValues().get(":required").n()).isEqualTo("3");
        assertThat(request.getValue().expressionAttributeValues().get(":delta").n()).isEqualTo("-3");
        assertThat(request.getValue().expressionAttributeValues().get(":now").s()).isEqualTo(NOW.toString());
    }

    @Test
    void replenishmentShouldRequireNothing() {
        var attributes = SCHEMA.itemToMap(roundTrip(part(9)), true);
        when(client.updateItem(any(UpdateItemRequest.class))).thenReturn(UpdateItemResponse.builder().attributes(attributes).build());

        adapter.adjustStock("part-vela", 5);

        var request = ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(request.capture());
        assertThat(request.getValue().expressionAttributeValues().get(":required").n()).isEqualTo("0");
    }

    @Test
    void rejectedConditionShouldBecomeStockConflict() {
        when(client.updateItem(any(UpdateItemRequest.class))).thenThrow(ConditionalCheckFailedException.builder().message("x").build());

        assertThatThrownBy(() -> adapter.adjustStock("part-vela", -1))
                .isInstanceOf(StockConflictException.class);
    }

    @Test
    void createIfMissingShouldCreateOnDemandTableAndToleratExisting() {
        var waiter = mock(DynamoDbWaiter.class);
        when(client.waiter()).thenReturn(waiter);

        adapter.createIfMissing();

        var request = ArgumentCaptor.forClass(CreateTableRequest.class);
        verify(client).createTable(request.capture());
        assertThat(request.getValue().tableName()).isEqualTo("p-catalog");
        assertThat(request.getValue().billingModeAsString()).isEqualTo("PAY_PER_REQUEST");
        verify(waiter).waitUntilTableExists(any(Consumer.class));

        when(client.createTable(any(CreateTableRequest.class))).thenThrow(ResourceInUseException.builder().message("existe").build());
        adapter.createIfMissing();
        verify(waiter, times(1)).waitUntilTableExists(any(Consumer.class));
        verify(table, never()).deleteTable();
    }

    @Test
    void reserveAndReleaseShouldBeConditionalUpdatesInTheTransaction() {
        var work = new DynamoDbUnitOfWork(client);

        var stock = new br.com.oficina.executionservice.catalog.adapter.out.dynamodb.StockDynamoDbAdapter(
                new DynamoDbProperties("us-east-1", null, "p", false), Clock.fixed(NOW, ZoneOffset.UTC));
        stock.reserve(List.of(new PartQuantity("part-a", 2), new PartQuantity("part-b", 1)), work);
        stock.release(List.of(new PartQuantity("part-c", 3)), work);
        work.commit();

        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        var items = request.getValue().transactItems();
        assertThat(items).hasSize(3);
        var reserve = items.getFirst().update();
        assertThat(reserve.tableName()).isEqualTo("p-catalog");
        assertThat(reserve.updateExpression()).isEqualTo("SET stock = stock - :qtd, updatedAt = :now");
        assertThat(reserve.conditionExpression()).contains("stock >= :qtd").contains("#type = :part");
        assertThat(reserve.expressionAttributeValues().get(":qtd").n()).isEqualTo("2");
        assertThat(reserve.key().get("id").s()).isEqualTo("part-a");
        var release = items.get(2).update();
        assertThat(release.updateExpression()).isEqualTo("SET stock = stock + :qtd, updatedAt = :now");
        assertThat(release.conditionExpression()).isEqualTo("attribute_exists(id)");
    }
}
