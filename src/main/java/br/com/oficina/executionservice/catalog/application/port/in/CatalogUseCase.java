package br.com.oficina.executionservice.catalog.application.port.in;

import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;

import java.math.BigDecimal;
import java.util.List;

public interface CatalogUseCase {
    List<CatalogItem> list(CatalogItemType type);

    CatalogItem get(CatalogItemType type, String id);

    CatalogItem createService(NewService command);

    CatalogItem createPart(NewPart command);

    CatalogItem update(CatalogItemType type, String id, Changes changes);

    CatalogItem adjustStock(String partId, int adjustment);

    record NewService(String id, String name, String description, BigDecimal unitPrice, int estimatedMinutes) {}

    record NewPart(String id, String name, String description, BigDecimal unitPrice, String sku, int stock,
                   int minStock) {}

    record Changes(String name, String description, BigDecimal unitPrice, Integer estimatedMinutes, String sku,
                   Integer minStock, Boolean active) {}
}
