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

        assertThat(part.getId()).isEqualTo("part-vela");
        assertThat(part.getName()).isEqualTo("Vela");
        assertThat(part.getSku()).isEqualTo("VELA-01");
        assertThat(part.getUnitPrice()).isEqualByComparingTo("12.50");
        assertThat(part.getUnitPrice().scale()).isEqualTo(2);
        assertThat(part.getStock()).isEqualTo(4);
        assertThat(part.isPart()).isTrue();
        assertThat(part.lowStock()).isFalse();
        assertThat(part.isActive()).isTrue();
        assertThat(part.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void newServiceWithoutIdShouldGenerateOneWithPrefix() {
        var service = CatalogItem.newService(null, "Balanceamento", null, new BigDecimal("80"), 30, NOW);

        assertThat(service.getId()).startsWith("svc-").hasSize(12);
        assertThat(service.getType()).isEqualTo(CatalogItemType.SERVICE);
        assertThat(service.getEstimatedMinutes()).isEqualTo(30);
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
        var negative = new BigDecimal("-1");
        assertThatThrownBy(() -> CatalogItem.newService(null, "X", null, negative, 10, NOW))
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

        assertThat(part.getName()).isEqualTo("Filtro");
        assertThat(part.getDescription()).isEqualTo("novo");
        assertThat(part.getUnitPrice()).isEqualByComparingTo("11.00");
        assertThat(part.getEstimatedMinutes()).as("peça não tem tempo estimado").isNull();
        assertThat(part.getSku()).isEqualTo("F2");
        assertThat(part.getMinStock()).isEqualTo(2);
        assertThat(part.getStock()).isEqualTo(5);
        assertThat(part.isActive()).isFalse();
        assertThat(part.getUpdatedAt()).isEqualTo(LATER);
    }

    @Test
    void updateServiceShouldIgnorePartFields() {
        var service = CatalogItem.newService("svc-x", "Alinhamento", null, BigDecimal.TEN, 40, NOW);

        service.update("Alinhamento 3D", null, null, 50, "SKU", 3, null, LATER);

        assertThat(service.getName()).isEqualTo("Alinhamento 3D");
        assertThat(service.getEstimatedMinutes()).isEqualTo(50);
        assertThat(service.getSku()).isNull();
        assertThat(service.getMinStock()).isZero();
        assertThat(service.isActive()).isTrue();
    }

    @Test
    void updateShouldValidate() {
        var part = CatalogItem.newPart("part-y", "Filtro", null, BigDecimal.TEN, "F1", 5, 1, NOW);

        assertThatThrownBy(() -> part.update(" ", null, null, null, null, null, null, LATER)).isInstanceOf(BusinessException.class);
        var negative = new BigDecimal("-2");
        assertThatThrownBy(() -> part.update(null, null, negative, null, null, null, null, LATER))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> part.update(null, null, null, null, null, -1, null, LATER)).isInstanceOf(BusinessException.class);
    }
}
