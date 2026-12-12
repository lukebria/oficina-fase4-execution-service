package br.com.oficina.executionservice.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Acesso ao DynamoDB. Na AWS as tabelas vêm do Terraform ({@code createTables=false}) e as credenciais da LabRole do nó;
 * localmente e nos testes, {@code endpointOverride} aponta para o DynamoDB Local e o próprio app cria as tabelas.
 *
 * @param tablePrefix prefixo dos nomes, com o ambiente: {@code oficina-fase4-execution-homolog} → tabela
 *                    {@code oficina-fase4-execution-homolog-catalog}
 */
@ConfigurationProperties(prefix = "app.dynamodb")
public record DynamoDbProperties(String region, String endpointOverride, String tablePrefix, boolean createTables) {

    public String tableName(String suffix) {
        return tablePrefix + "-" + suffix;
    }

    public boolean local() {
        return endpointOverride != null && !endpointOverride.isBlank();
    }
}
