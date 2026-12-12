package br.com.oficina.executionservice.shared.dynamodb;

import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DynamoDbBootstrapTest {
    private final ProvisionedTable table = mock(ProvisionedTable.class);

    @Test
    void shouldCreateTablesOnlyWhenEnabled() {
        new DynamoDbBootstrap(new DynamoDbProperties("us-east-1", "http://localhost:8000", "x", true), List.of(table)).run(null);
        verify(table).createIfMissing();
    }

    @Test
    void shouldDoNothingOnAws() {
        new DynamoDbBootstrap(new DynamoDbProperties("us-east-1", "", "x", false), List.of(table)).run(null);
        verify(table, never()).createIfMissing();
    }

    @Test
    void propertiesShouldBuildTableNamesAndDetectLocal() {
        var properties = new DynamoDbProperties("us-east-1", null, "oficina-fase4-execution-homolog", false);

        assertThat(properties.tableName("catalog")).isEqualTo("oficina-fase4-execution-homolog-catalog");
        assertThat(properties.local()).isFalse();
        assertThat(new DynamoDbProperties("us-east-1", "http://x", "p", true).local()).isTrue();
    }
}
