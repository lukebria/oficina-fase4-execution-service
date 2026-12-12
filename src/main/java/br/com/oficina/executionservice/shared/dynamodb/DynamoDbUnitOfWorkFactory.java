package br.com.oficina.executionservice.shared.dynamodb;

import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

@Component
public class DynamoDbUnitOfWorkFactory implements UnitOfWorkFactory {
    private final DynamoDbClient client;

    public DynamoDbUnitOfWorkFactory(DynamoDbClient client) {
        this.client = client;
    }

    @Override
    public UnitOfWork begin() {
        return new DynamoDbUnitOfWork(client);
    }
}
