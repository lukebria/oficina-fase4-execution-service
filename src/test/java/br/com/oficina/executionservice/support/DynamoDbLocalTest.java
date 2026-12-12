package br.com.oficina.executionservice.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base dos testes que usam o DynamoDB Local (Testcontainers). Sem Docker, são pulados; o runner do CI tem Docker e
 * sempre os executa. O app cria as tabelas sozinho ({@code create-tables=true}).
 */
@Testcontainers(disabledWithoutDocker = true)
public abstract class DynamoDbLocalTest {
    @Container
    @SuppressWarnings("resource") // o ciclo de vida é da extensão do Testcontainers
    protected static final GenericContainer<?> DYNAMODB = new GenericContainer<>(DockerImageName.parse("amazon/dynamodb-local:2.5.4"))
            .withCommand("-jar", "DynamoDBLocal.jar", "-inMemory", "-sharedDb")
            .withExposedPorts(8000);

    @DynamicPropertySource
    static void dynamoDb(DynamicPropertyRegistry registry) {
        registry.add("app.dynamodb.endpoint-override", () -> "http://" + DYNAMODB.getHost() + ":" + DYNAMODB.getMappedPort(8000));
        registry.add("app.dynamodb.create-tables", () -> "true");
        registry.add("app.dynamodb.table-prefix", () -> "it");
        registry.add("app.catalog.seed-enabled", () -> "true");
    }
}
