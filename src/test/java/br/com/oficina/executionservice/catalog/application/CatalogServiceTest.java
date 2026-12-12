package br.com.oficina.executionservice.catalog.application;

import br.com.oficina.executionservice.catalog.application.port.in.CatalogUseCase;
import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.application.port.out.StockConflictException;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final CatalogRepositoryPort repository = mock(CatalogRepositoryPort.class);
    private final CatalogService service = new CatalogService(repository, Clock.fixed(NOW, ZoneOffset.UTC));

    private static CatalogItem part(String id, String name, int stock) {
        return CatalogItem.newPart(id, name, null, BigDecimal.TEN, "SKU-" + id, stock, 1, NOW);
    }

    @Test
    void listShouldSortByName() {
        when(repository.findByType(CatalogItemType.PART)).thenReturn(List.of(part("part-b", "Vela", 1), part("part-a", "Filtro", 1)));

        assertThat(service.list(CatalogItemType.PART)).extracting(CatalogItem::getName).containsExactly("Filtro", "Vela");
    }

    @Test
    void getShouldRejectMissingOrWrongType() {
        when(repository.findById("part-a")).thenReturn(Optional.of(part("part-a", "Filtro", 1)));

        assertThat(service.get(CatalogItemType.PART, "part-a").getName()).isEqualTo("Filtro");
        assertThatThrownBy(() -> service.get(CatalogItemType.SERVICE, "part-a"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.get(CatalogItemType.PART, "part-z")).isInstanceOf(BusinessException.class);
    }

    @Test
    void createShouldSaveNewItemsWithClockTime() {
        when(repository.findById(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var created = service.createService(new CatalogUseCase.NewService("svc-novo", "Polimento", null, new BigDecimal("200"), 90));
        var part = service.createPart(new CatalogUseCase.NewPart(null, "Lâmpada", null, new BigDecimal("15"), "LAMP", 10, 2));

        assertThat(created.getCreatedAt()).isEqualTo(NOW);
        assertThat(part.getId()).startsWith("part-");
    }

    @Test
    void createShouldRejectDuplicatedId() {
        when(repository.findById("part-a")).thenReturn(Optional.of(part("part-a", "Filtro", 1)));

        assertThatThrownBy(() -> service.createPart(new CatalogUseCase.NewPart("part-a", "Outro", null, BigDecimal.ONE, "X", 1, 0)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(repository, never()).save(any());
    }

    @Test
    void updateShouldApplyChangesAndSave() {
        when(repository.findById("part-a")).thenReturn(Optional.of(part("part-a", "Filtro", 1)));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var updated = service.update(CatalogItemType.PART, "part-a",
                new CatalogUseCase.Changes("Filtro premium", null, new BigDecimal("50"), null, null, null, null));

        assertThat(updated.getName()).isEqualTo("Filtro premium");
        assertThat(updated.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void adjustStockShouldTranslateConflictTo422() {
        when(repository.findById("part-a")).thenReturn(Optional.of(part("part-a", "Filtro", 1)));
        when(repository.adjustStock("part-a", -5)).thenThrow(new StockConflictException("sem estoque"));
        when(repository.adjustStock("part-a", 3)).thenReturn(part("part-a", "Filtro", 4));

        assertThat(service.adjustStock("part-a", 3).getStock()).isEqualTo(4);
        assertThatThrownBy(() -> service.adjustStock("part-a", -5))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));
        assertThatThrownBy(() -> service.adjustStock("part-a", 0))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
