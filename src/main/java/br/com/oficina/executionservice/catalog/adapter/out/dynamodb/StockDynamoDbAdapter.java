package br.com.oficina.executionservice.catalog.adapter.out.dynamodb;

import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbUnitOfWork;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.workorder.application.port.out.StockPort;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;

import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Reserva e devolução de peças da OS (plano 06.4) na tabela do catálogo, como escritas da unidade de trabalho: a reserva
 * de todas as peças, a mudança da OS e a resposta ao orquestrador são confirmadas juntas, ou nada.
 */
@Component
public class StockDynamoDbAdapter implements StockPort {
    private static final String TYPE_ALIAS = "#type";

    private final String tableName;
    private final Clock clock;

    public StockDynamoDbAdapter(DynamoDbProperties properties, Clock clock) {
        this.tableName = properties.tableName(CatalogDynamoDbAdapter.TABLE_SUFFIX);
        this.clock = clock;
    }

    /** Uma escrita condicional por peça ({@code stock >= :qtd}), rotulada {@code stock:<id>} para saber qual faltou. */
    @Override
    public void reserve(List<PartQuantity> parts, UnitOfWork unitOfWork) {
        var work = DynamoDbUnitOfWork.of(unitOfWork);
        var now = clock.instant().toString();
        for (var part : parts) {
            work.add(RESERVE_LABEL_PREFIX + part.partId(), TransactWriteItem.builder().update(update -> update
                    .tableName(tableName)
                    .key(Map.of("id", AttributeValue.fromS(part.partId())))
                    .updateExpression("SET stock = stock - :qtd, updatedAt = :now")
                    .conditionExpression("attribute_exists(id) AND " + TYPE_ALIAS + " = :part AND stock >= :qtd")
                    .expressionAttributeNames(Map.of(TYPE_ALIAS, "type"))
                    .expressionAttributeValues(Map.of(
                            ":qtd", AttributeValue.fromN(Integer.toString(part.quantity())),
                            ":now", AttributeValue.fromS(now),
                            ":part", AttributeValue.fromS(CatalogItemType.PART.name())))).build());
        }
    }

    @Override
    public void release(List<PartQuantity> parts, UnitOfWork unitOfWork) {
        var work = DynamoDbUnitOfWork.of(unitOfWork);
        var now = clock.instant().toString();
        for (var part : parts) {
            work.add("stock-release:" + part.partId(), TransactWriteItem.builder().update(update -> update
                    .tableName(tableName)
                    .key(Map.of("id", AttributeValue.fromS(part.partId())))
                    .updateExpression("SET stock = stock + :qtd, updatedAt = :now")
                    .conditionExpression("attribute_exists(id)")
                    .expressionAttributeValues(Map.of(
                            ":qtd", AttributeValue.fromN(Integer.toString(part.quantity())),
                            ":now", AttributeValue.fromS(now)))).build());
        }
    }
}
