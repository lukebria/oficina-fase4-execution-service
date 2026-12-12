package br.com.oficina.executionservice.workorder;

import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.workorder.domain.Vehicle;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class WorkOrderFixtures {
    public static final Instant NOW = Instant.parse("2026-12-12T14:00:00Z");
    public static final UUID SAGA = UUID.fromString("7d4c2a10-5b1e-4f3a-9c8d-1e2f3a4b5c6d");

    private WorkOrderFixtures() {
    }

    public static WorkOrder received(long osId) {
        return WorkOrder.receive(osId, "OS-" + osId, SAGA, "corr-" + osId, new Vehicle("ABC1D23", "Fiat", "Uno", 2020),
                "Barulho ao frear", NOW);
    }

    public static List<WorkOrderItem> items() {
        return List.of(
                new WorkOrderItem(CatalogItemType.SERVICE, "svc-troca-oleo", "Troca de óleo", 1, new BigDecimal("180.00")),
                new WorkOrderItem(CatalogItemType.PART, "part-filtro-oleo", "Filtro de óleo", 1, new BigDecimal("45.90")),
                new WorkOrderItem(CatalogItemType.PART, "part-oleo-5w30", "Óleo 5W30", 4, new BigDecimal("39.90")),
                new WorkOrderItem(CatalogItemType.PART, "part-filtro-oleo", "Filtro de óleo", 1, new BigDecimal("45.90")));
    }

    public static WorkOrder diagnosed(long osId) {
        var order = received(osId);
        order.startDiagnosis("mecanico@oficina.com", NOW);
        order.concludeDiagnosis("Troca de óleo e filtros", items(), "mecanico@oficina.com", NOW);
        return order;
    }

    public static WorkOrder executing(long osId) {
        var order = diagnosed(osId);
        order.startExecution("b-1", NOW);
        return order;
    }
}
