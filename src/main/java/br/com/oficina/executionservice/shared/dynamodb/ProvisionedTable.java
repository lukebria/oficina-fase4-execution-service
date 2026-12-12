package br.com.oficina.executionservice.shared.dynamodb;

/**
 * Tabela que o app sabe criar quando roda com o DynamoDB Local ({@code app.dynamodb.create-tables=true}). Na AWS
 * quem cria é o Terraform ({@code infra/}), com a mesma chave e os mesmos índices.
 */
public interface ProvisionedTable {
    void createIfMissing();
}
