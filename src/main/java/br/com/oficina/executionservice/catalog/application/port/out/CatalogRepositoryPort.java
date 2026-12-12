package br.com.oficina.executionservice.catalog.application.port.out;

import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;

import java.util.List;
import java.util.Optional;

public interface CatalogRepositoryPort {
    CatalogItem save(CatalogItem item);

    Optional<CatalogItem> findById(String id);

    List<CatalogItem> findByType(CatalogItemType type);

    boolean isEmpty();

    /**
     * Soma {@code delta} ao estoque da peça de forma atômica (escrita condicional): o estoque nunca fica negativo, mesmo
     * com pedidos simultâneos.
     *
     * @return a peça com o estoque novo
     * @throws StockConflictException se a peça não existir ou o estoque não for suficiente
     */
    CatalogItem adjustStock(String partId, int delta);

    /** O ajuste não pôde ser aplicado. */
    final class StockConflictException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public StockConflictException(String message) {
            super(message);
        }
    }
}
