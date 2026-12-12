package br.com.oficina.executionservice.shared.dynamodb;

import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDbUnitOfWorkTest {
    private final DynamoDbClient client = mock(DynamoDbClient.class);

    private static TransactWriteItem put(String table) {
        return TransactWriteItem.builder().put(Put.builder().tableName(table).build()).build();
    }

    private static CancellationReason reason(String code) {
        return CancellationReason.builder().code(code).build();
    }

    @Test
    void commitShouldSendAllItemsInOneTransaction() {
        var work = new DynamoDbUnitOfWork(client).add("a", put("t1")).add("b", put("t2"));

        work.commit();

        var request = ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(request.capture());
        assertThat(request.getValue().transactItems()).hasSize(2);
        assertThat(work.size()).isEqualTo(2);
    }

    @Test
    void emptyUnitOfWorkShouldNotCallDynamoDb() {
        new DynamoDbUnitOfWork(client).commit();

        verify(client, never()).transactWriteItems(any(TransactWriteItemsRequest.class));
    }

    @Test
    void canceledTransactionShouldReportWhichConditionsFailed() {
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class))).thenThrow(TransactionCanceledException.builder()
                .message("cancelada")
                .cancellationReasons(reason("None"), reason("ConditionalCheckFailed"), reason("ConditionalCheckFailed"))
                .build());
        var work = new DynamoDbUnitOfWork(client)
                .add("processed-message", put("p"))
                .add("stock:part-a", put("c"))
                .add("stock:part-b", put("c"));

        assertThatThrownBy(work::commit)
                .isInstanceOfSatisfying(WriteConflictException.class, conflict -> {
                    assertThat(conflict.getFailedLabels()).containsExactlyInAnyOrder("stock:part-a", "stock:part-b");
                    assertThat(conflict.failed("processed-message")).isFalse();
                    assertThat(conflict.failedAny("stock:")).isTrue();
                    assertThat(conflict.failedAny("work-order:")).isFalse();
                });
    }

    @Test
    void cancellationWithoutConditionFailureShouldPropagateOriginalError() {
        var throttled = TransactionCanceledException.builder().message("conflito de transação")
                .cancellationReasons(reason("TransactionConflict")).build();
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class))).thenThrow(throttled);
        var work = new DynamoDbUnitOfWork(client).add("a", put("t"));

        assertThatThrownBy(work::commit).isSameAs(throttled);
    }

    @Test
    void unitOfWorkShouldBeUsedOnceAndRespectTheLimit() {
        var work = new DynamoDbUnitOfWork(client).add("a", put("t"));
        work.commit();
        assertThatThrownBy(work::commit).isInstanceOf(IllegalStateException.class);
        var item = put("t");
        assertThatThrownBy(() -> work.add("b", item)).isInstanceOf(IllegalStateException.class);

        var full = new DynamoDbUnitOfWork(client);
        for (var i = 0; i < DynamoDbUnitOfWork.MAX_ITEMS; i++) {
            full.add("i" + i, put("t"));
        }
        assertThatThrownBy(() -> full.add("extra", item)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ofShouldRejectOtherImplementationsAndFactoryShouldCreateNewOnes() {
        UnitOfWork other = mock(UnitOfWork.class);
        assertThatThrownBy(() -> DynamoDbUnitOfWork.of(other)).isInstanceOf(IllegalArgumentException.class);

        var factory = new DynamoDbUnitOfWorkFactory(client);
        assertThat(DynamoDbUnitOfWork.of(factory.begin())).isNotSameAs(factory.begin());
    }

    @Test
    void timesShouldBeSortableText() {
        var whole = Instant.parse("2026-12-12T10:00:00Z");
        var fraction = Instant.parse("2026-12-12T10:00:00.5Z");

        assertThat(DynamoDbTimes.sortable(whole)).isEqualTo("2026-12-12T10:00:00.000000000Z");
        assertThat(DynamoDbTimes.sortable(whole)).isLessThan(DynamoDbTimes.sortable(fraction));
        assertThat(DynamoDbTimes.parse(DynamoDbTimes.sortable(fraction))).isEqualTo(fraction);
        assertThat(DynamoDbTimes.parse(null)).isNull();
        assertThat(DynamoDbTimes.epochSeconds(whole)).isEqualTo(whole.getEpochSecond());
    }
}
