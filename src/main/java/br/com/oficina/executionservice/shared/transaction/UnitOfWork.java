package br.com.oficina.executionservice.shared.transaction;

/**
 * Conjunto de escritas confirmadas juntas, ou nenhuma (no DynamoDB, um {@code TransactWriteItems}). Os adapters de
 * persistência acrescentam as escritas; quem coordena (o dispatcher de comandos) chama {@link #commit()}.
 */
public interface UnitOfWork {

    /**
     * @throws WriteConflictException se alguma escrita condicional for recusada; nada é gravado
     */
    void commit();

    /** Quantas escritas já foram acrescentadas. */
    int size();
}
