package br.com.oficina.executionservice.shared.dynamodb;

import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/** Cria as tabelas no DynamoDB Local antes de qualquer outro runner (o seed do catálogo vem depois). */
@Component
@Order(1)
public class DynamoDbBootstrap implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DynamoDbBootstrap.class);

    private final DynamoDbProperties properties;
    private final List<ProvisionedTable> tables;

    public DynamoDbBootstrap(DynamoDbProperties properties, List<ProvisionedTable> tables) {
        this.properties = properties;
        this.tables = tables;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.createTables()) {
            return;
        }
        LOG.info("Criando tabelas do DynamoDB que faltam ({} definidas)", tables.size());
        tables.forEach(ProvisionedTable::createIfMissing);
    }
}
