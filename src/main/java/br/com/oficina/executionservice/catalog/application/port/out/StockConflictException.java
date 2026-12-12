package br.com.oficina.executionservice.catalog.application.port.out;

/** O ajuste de estoque não pôde ser aplicado: peça inexistente ou estoque insuficiente. */
public class StockConflictException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public StockConflictException(String message) {
        super(message);
    }
}
