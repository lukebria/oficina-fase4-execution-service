package br.com.oficina.executionservice.workorder.domain;

import br.com.oficina.executionservice.catalog.domain.CatalogItemType;

import java.math.BigDecimal;

/** Item do diagnóstico, com o preço do catálogo no momento em que o mecânico registrou. */
public record WorkOrderItem(CatalogItemType type, String referenceId, String description, int quantity,
                            BigDecimal unitPrice) {
}
