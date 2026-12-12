package br.com.oficina.executionservice.shared.dynamodb;

import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Unidade de trabalho do DynamoDB: as escritas viram um único {@code TransactWriteItems} (até 100 itens, tudo ou
 * nada). Se o DynamoDB cancelar a transação, os motivos vêm na mesma ordem dos itens, e é assim que se descobre qual
 * condição falhou.
 */
public class DynamoDbUnitOfWork implements UnitOfWork {
    static final int MAX_ITEMS = 100;
    private static final String CONDITION_FAILED = "ConditionalCheckFailed";

    private final DynamoDbClient client;
    private final List<TransactWriteItem> items = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private boolean committed;

    public DynamoDbUnitOfWork(DynamoDbClient client) {
        this.client = client;
    }

    /** Converte a unidade de trabalho genérica na do DynamoDB (os adapters só recebem esta implementação). */
    public static DynamoDbUnitOfWork of(UnitOfWork unitOfWork) {
        if (unitOfWork instanceof DynamoDbUnitOfWork dynamo) {
            return dynamo;
        }
        throw new IllegalArgumentException("Unidade de trabalho não é do DynamoDB: " + unitOfWork.getClass().getName());
    }

    public DynamoDbUnitOfWork add(String label, TransactWriteItem item) {
        if (committed) {
            throw new IllegalStateException("Unidade de trabalho já confirmada");
        }
        if (items.size() == MAX_ITEMS) {
            throw new IllegalStateException("O DynamoDB aceita no máximo " + MAX_ITEMS + " escritas por transação");
        }
        labels.add(label);
        items.add(item);
        return this;
    }

    @Override
    public void commit() {
        if (committed) {
            throw new IllegalStateException("Unidade de trabalho já confirmada");
        }
        committed = true;
        if (items.isEmpty()) {
            return;
        }
        try {
            client.transactWriteItems(TransactWriteItemsRequest.builder().transactItems(items).build());
        } catch (TransactionCanceledException canceled) {
            var failed = new LinkedHashSet<String>();
            var reasons = canceled.cancellationReasons();
            for (var i = 0; i < reasons.size() && i < labels.size(); i++) {
                if (CONDITION_FAILED.equals(reasons.get(i).code())) {
                    failed.add(labels.get(i));
                }
            }
            if (failed.isEmpty()) {
                throw canceled;
            }
            throw new WriteConflictException(failed, canceled);
        }
    }

    @Override
    public int size() {
        return items.size();
    }
}
