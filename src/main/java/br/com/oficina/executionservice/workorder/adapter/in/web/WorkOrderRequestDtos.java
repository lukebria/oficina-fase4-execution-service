package br.com.oficina.executionservice.workorder.adapter.in.web;

import br.com.oficina.executionservice.workorder.application.port.in.WorkOrderUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Corpos das ações do mecânico. */
public interface WorkOrderRequestDtos {

    record DiagnosisDto(
            @NotBlank @Size(max = 2000) String diagnosis,
            @NotEmpty @Size(max = 50) List<@Valid ItemDto> items) {

        List<WorkOrderUseCase.DiagnosedItem> toItems() {
            return items.stream().map(item -> new WorkOrderUseCase.DiagnosedItem(item.referenceId(), item.quantity())).toList();
        }
    }

    /** Serviço ou peça do catálogo; o preço vem do catálogo, não do mecânico. */
    record ItemDto(@NotBlank @Size(max = 60) String referenceId, @NotNull @Min(1) Integer quantity) {}

    record FailureDto(@NotBlank @Size(max = 1000) String detail) {}
}
