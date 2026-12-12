package br.com.oficina.executionservice.workorder.adapter.in.web;

import br.com.oficina.executionservice.workorder.domain.HistoryEntry;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import br.com.oficina.executionservice.workorder.domain.Vehicle;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record WorkOrderResponseDto(Long osId, String osCode, String status, Vehicle vehicle, String customerNotes,
                                   String mechanic, String diagnosis, List<WorkOrderItem> items, BigDecimal total,
                                   List<PartQuantity> reservedParts, boolean reservationReleased,
                                   Instant executionStartedAt, List<HistoryEntry> history, Instant createdAt,
                                   Instant updatedAt) {

    public static WorkOrderResponseDto from(WorkOrder order) {
        var total = order.getItems().stream()
                .map(item -> item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new WorkOrderResponseDto(order.getOsId(), order.getOsCode(), order.getStatus().name(), order.getVehicle(),
                order.getCustomerNotes(), order.getMechanic(), order.getDiagnosis(), order.getItems(), total,
                order.getReservedParts(), order.isReservationReleased(), order.getExecutionStartedAt(),
                order.getHistory(), order.getCreatedAt(), order.getUpdatedAt());
    }
}
