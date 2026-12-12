package br.com.oficina.executionservice.workorder.adapter;

import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import br.com.oficina.executionservice.workorder.adapter.out.dynamodb.WorkOrderDynamoDbAdapter;
import br.com.oficina.executionservice.workorder.adapter.out.dynamodb.WorkOrderRecord;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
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
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.SAGA;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.executing;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.received;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Mapeamento e expressões da tabela work-orders com o SDK simulado (o real fica no BDD, no DynamoDB Local). */
@SuppressWarnings({"unchecked", "rawtypes"})
class WorkOrderDynamoDbAdapterTest {
    private static final TableSchema<WorkOrderRecord> SCHEMA = TableSchema.fromBean(WorkOrderRecord.class);

    private final DynamoDbClient client = mock(DynamoDbClient.class);
    private final DynamoDbEnhancedClient enhanced = mock(DynamoDbEnhancedClient.class);
    private final DynamoDbTable table = mock(DynamoDbTable.class);
    private final DynamoDbIndex index = mock(DynamoDbIndex.class);
    private WorkOrderDynamoDbAdapter adapter;

    @BeforeEach
    void setUp() {
        when(enhanced.table(eq("p-work-orders"), any(TableSchema.class))).thenReturn(table);
        when(table.tableName()).thenReturn("p-work-orders");
        when(table.index(anyString())).thenReturn(index);
        adapter = new WorkOrderDynamoDbAdapter(client, enhanced, new DynamoDbProperties("us-east-1", null, "p", false));
    }

    private Map<String, AttributeValue> written(WorkOrder order, boolean create) {
        var work = new DynamoDbUnitOfWork(client);
        if (create) {
            adapter.create(order, work);
        } else {
            adapter.update(order, work);
        }
        work.commit();
        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client, times(1)).transactWriteItems(request.capture());
        return request.getValue().transactItems().getFirst().put().item();
    }

    @Test
    void createShouldBeConditionalAndRoundTripAllFields() {
        var order = executing(42);
        var work = new DynamoDbUnitOfWork(client);
        adapter.create(order, work);
        work.commit();
        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        var put = request.getValue().transactItems().getFirst().put();
        assertThat(put.conditionExpression()).isEqualTo("attribute_not_exists(osId)");
        assertThat(put.item().get("version").n()).isEqualTo("1");

        when(table.getItem(any(Key.class))).thenReturn(SCHEMA.mapToItem(put.item()));
        var found = adapter.findById(42L).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(WorkOrderStatus.EM_EXECUCAO);
        assertThat(found.getSagaId()).isEqualTo(SAGA);
        assertThat(found.getVehicle().brand()).isEqualTo("Fiat");
        assertThat(found.getItems()).hasSize(4);
        assertThat(found.getItems().getFirst().unitPrice()).isEqualByComparingTo("180.00");
        assertThat(found.getReservedParts()).hasSize(2);
        assertThat(found.getHistory()).hasSize(order.getHistory().size());
        assertThat(found.getExecutionStartedAt()).isEqualTo(order.getExecutionStartedAt());
        assertThat(found.getVersion()).isEqualTo(1);
    }

    @Test
    void updateShouldRequireTheReadVersionAndIncrementIt() {
        var order = received(42);

        var item = written(order, false);

        assertThat(item.get("version").n()).isEqualTo("1");
        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        var put = request.getValue().transactItems().getFirst().put();
        assertThat(put.conditionExpression()).isEqualTo("version = :expected");
        assertThat(put.expressionAttributeValues().get(":expected").n()).isEqualTo("0");
    }

    @Test
    void orderWithoutSagaOrVehicleShouldMap() {
        var order = WorkOrder.receive(5L, "OS-5", null, null, null, null, received(1).getCreatedAt());
        var item = written(order, true);
        when(table.getItem(any(Key.class))).thenReturn(SCHEMA.mapToItem(item));

        var found = adapter.findById(5L).orElseThrow();

        assertThat(found.getSagaId()).isNull();
        assertThat(found.getVehicle()).isNull();
        assertThat(adapter.findById(5L)).isPresent();
    }

    @Test
    void findByIdAndQueueShouldHandleEmptyAndIndex() {
        assertThat(adapter.findById(1L)).isEmpty();

        var stored = SCHEMA.mapToItem(SCHEMA.itemToMap(recordOf(received(42)), true));
        SdkIterable<Page<WorkOrderRecord>> pages = () -> List.of(Page.create(List.of(stored))).iterator();
        when(index.query(any(QueryEnhancedRequest.class))).thenReturn(pages);

        assertThat(adapter.findByStatus(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO)).extracting(WorkOrder::getOsId).containsExactly(42L);
        var query = ArgumentCaptor.forClass(QueryEnhancedRequest.class);
        verify(index).query(query.capture());
        assertThat(query.getValue().scanIndexForward()).isTrue();
    }

    private WorkOrderRecord recordOf(WorkOrder order) {
        var item = written(order, true);
        return SCHEMA.mapToItem(item);
    }

    @Test
    void createIfMissingShouldCreateTableWithStatusIndexAndTolerateExisting() {
        var waiter = mock(DynamoDbWaiter.class);
        when(client.waiter()).thenReturn(waiter);

        adapter.createIfMissing();

        var request = ArgumentCaptor.forClass(CreateTableRequest.class);
        verify(client).createTable(request.capture());
        assertThat(request.getValue().tableName()).isEqualTo("p-work-orders");
        assertThat(request.getValue().globalSecondaryIndexes()).singleElement()
                .satisfies(index -> assertThat(index.indexName()).isEqualTo("status-updatedAt"));

        when(client.createTable(any(CreateTableRequest.class))).thenThrow(ResourceInUseException.builder().message("x").build());
        adapter.createIfMissing();
        verify(waiter).waitUntilTableExists(any(Consumer.class));
    }
}
