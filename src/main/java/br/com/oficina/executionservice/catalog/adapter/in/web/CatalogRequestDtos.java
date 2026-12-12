package br.com.oficina.executionservice.catalog.adapter.in.web;

import br.com.oficina.executionservice.catalog.application.port.in.CatalogUseCase;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Corpos das requisições do catálogo. */
public final class CatalogRequestDtos {
    private CatalogRequestDtos() {
    }

    public record NewServiceDto(
            @Size(max = 60) String id,
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 500) String description,
            @NotNull @DecimalMin("0.00") BigDecimal unitPrice,
            @NotNull @Min(1) Integer estimatedMinutes) {

        public CatalogUseCase.NewService toCommand() {
            return new CatalogUseCase.NewService(id, name, description, unitPrice, estimatedMinutes);
        }
    }

    public record NewPartDto(
            @Size(max = 60) String id,
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 500) String description,
            @NotNull @DecimalMin("0.00") BigDecimal unitPrice,
            @NotBlank @Size(max = 40) String sku,
            @NotNull @Min(0) Integer stock,
            @NotNull @Min(0) Integer minStock) {

        public CatalogUseCase.NewPart toCommand() {
            return new CatalogUseCase.NewPart(id, name, description, unitPrice, sku, stock, minStock);
        }
    }

    public record UpdateDto(
            @Size(min = 2, max = 120) String name,
            @Size(max = 500) String description,
            @DecimalMin("0.00") BigDecimal unitPrice,
            @Min(1) Integer estimatedMinutes,
            @Size(max = 40) String sku,
            @Min(0) Integer minStock,
            Boolean active) {

        public CatalogUseCase.Changes toChanges() {
            return new CatalogUseCase.Changes(name, description, unitPrice, estimatedMinutes, sku, minStock, active);
        }
    }

    /** {@code adjustment} positivo repõe o estoque; negativo dá baixa (ex.: perda), nunca abaixo de zero. */
    public record StockAdjustmentDto(@NotNull Integer adjustment) {}
}
