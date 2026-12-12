package br.com.oficina.executionservice.catalog.adapter.in.web;

import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CatalogItemResponseDto(String id, String type, String name, String description, BigDecimal unitPrice,
                                     Integer estimatedMinutes, String sku, Integer stock, Integer minStock,
                                     Boolean lowStock, boolean active, Instant createdAt, Instant updatedAt) {

    public static CatalogItemResponseDto from(CatalogItem item) {
        var part = item.isPart();
        return new CatalogItemResponseDto(item.id(), item.type().name(), item.name(), item.description(),
                item.unitPrice(), item.estimatedMinutes(), item.sku(), part ? item.stock() : null,
                part ? item.minStock() : null, part ? item.lowStock() : null, item.active(), item.createdAt(),
                item.updatedAt());
    }
}
