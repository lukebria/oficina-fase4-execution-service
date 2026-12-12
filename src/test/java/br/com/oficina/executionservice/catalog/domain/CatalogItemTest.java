package br.com.oficina.executionservice.catalog.domain;

import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogItemTest {
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(60);

    @Test
    void newPartShouldNormalizeAndKeepStock() {
        var part = CatalogItem.newPart("part-vela", " Vela ", "Vela de ignição", new BigDecimal("12.5"), " vela-01 ", 4, 2, NOW);

        assertThat(part.id()).isEqualTo("part-vela");
        assertThat(part.name()).isEqualTo("Vela");
        assertThat(part.sku()).isEqualTo("VELA-01");
        assertThat(part.unitPrice()).isEqualByComparingTo("12.50");
        assertThat(part.unitPrice().scale()).isEqualTo(2);
        assertThat(part.stock()).isEqualTo(4);
        assertThat(part.isPart()).isTrue();
        assertThat(part.lowStock()).isFalse();
        assertThat(part.active()).isTrue();
        assertThat(part.createdAt()).isEqualTo(NOW);
    }

    @Test
    void newServiceWithoutIdShouldGenerateOneWithPrefix() {
        var service = CatalogItem.newService(null, "Balanceamento", null, new BigDecimal("80"), 30, NOW);

        assertThat(service.id()).startsWith("svc-").hasSize(12);
        assertThat(service.type()).isEqualTo(CatalogItemType.SERVICE);
        assertThat(service.estimatedMinutes()).isEqualTo(30);
        assertThat(service.isPart()).isFalse();
        assertThat(service.lowStock()).isFalse();
    }

    @Test
    void lowStockWhenAtOrBelowMinimum() {
        assertThat(CatalogItem.newPart(null, "Filtro", null, BigDecimal.TEN, "F1", 3, 3, NOW).lowStock()).isTrue();
    }

    @Test
    void invalidDataShouldBeRejected() {
        assertThatThrownBy(() -> CatalogItem.newService("part-errado", "X", null, BigDecimal.ONE, 10, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("svc-");
        assertThatThrownBy(() -> CatalogItem.newService("svc-Maiúsculo", "X", null, BigDecimal.ONE, 10, NOW))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> CatalogItem.newService(null, " ", null, BigDecimal.ONE, 10, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Nome");
        assertThatThrownBy(() -> CatalogItem.newService(null, "X", null, new BigDecimal("-1"), 10, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Preço");
        assertThatThrownBy(() -> CatalogItem.newService(null, "X", null, BigDecimal.ONE, 0, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Tempo");
        assertThatThrownBy(() -> CatalogItem.newPart(null, "X", null, BigDecimal.ONE, " ", 1, 0, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("SKU");
        assertThatThrownBy(() -> CatalogItem.newPart(null, "X", null, BigDecimal.ONE, "S", -1, 0, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Estoque");
        assertThatThrownBy(() -> CatalogItem.newPart(null, "X", null, BigDecimal.ONE, "S", 1, -1, NOW))
                .isInstanceOf(BusinessException.class).hasMessageContaining("mínimo");
    }

    @Test
    void updatePartShouldChangeOnlyGivenFieldsAndNeverStock() {
        var part = CatalogItem.newPart("part-x", "Filtro", "antigo", BigDecimal.TEN, "F1", 5, 1, NOW);

        part.update(null, "novo", new BigDecimal("11"), 99, "f2", 2, false, LATER);

        assertThat(part.name()).isEqualTo("Filtro");
        assertThat(part.description()).isEqualTo("novo");
        assertThat(part.unitPrice()).isEqualByComparingTo("11.00");
        assertThat(part.estimatedMinutes()).as("peça não tem tempo estimado").isNull();
        assertThat(part.sku()).isEqualTo("F2");
        assertThat(part.minStock()).isEqualTo(2);
        assertThat(part.stock()).isEqualTo(5);
        assertThat(part.active()).isFalse();
        assertThat(part.updatedAt()).isEqualTo(LATER);
    }

    @Test
    void updateServiceShouldIgnorePartFields() {
        var service = CatalogItem.newService("svc-x", "Alinhamento", null, BigDecimal.TEN, 40, NOW);

        service.update("Alinhamento 3D", null, null, 50, "SKU", 3, null, LATER);

        assertThat(service.name()).isEqualTo("Alinhamento 3D");
        assertThat(service.estimatedMinutes()).isEqualTo(50);
        assertThat(service.sku()).isNull();
        assertThat(service.minStock()).isZero();
        assertThat(service.active()).isTrue();
    }

    @Test
    void updateShouldValidate() {
        var part = CatalogItem.newPart("part-y", "Filtro", null, BigDecimal.TEN, "F1", 5, 1, NOW);

        assertThatThrownBy(() -> part.update(" ", null, null, null, null, null, null, LATER)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> part.update(null, null, new BigDecimal("-2"), null, null, null, null, LATER))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> part.update(null, null, null, null, null, -1, null, LATER)).isInstanceOf(BusinessException.class);
    }
}
