package br.com.oficina.executionservice.bdd;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Contexto Spring dos cenários: app inteiro, apontando para o DynamoDB Local da suíte. */
@CucumberContextConfiguration
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class CucumberSpringConfiguration {

    @DynamicPropertySource
    static void dynamoDb(DynamicPropertyRegistry registry) {
        registry.add("app.dynamodb.endpoint-override", BddDynamoDb::endpoint);
        registry.add("app.dynamodb.create-tables", () -> Boolean.toString(BddDynamoDb.available()));
        registry.add("app.dynamodb.table-prefix", () -> "bdd");
        registry.add("app.catalog.seed-enabled", () -> Boolean.toString(BddDynamoDb.available()));
    }
}
