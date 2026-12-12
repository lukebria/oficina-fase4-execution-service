package br.com.oficina.executionservice.workorder.application.port.in;

import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;

import java.util.List;

/** Ações do mecânico (e do admin) sobre a OS; cada uma responde ao orquestrador. */
public interface WorkOrderUseCase {
    List<WorkOrder> list(WorkOrderStatus status);

    WorkOrder get(Long osId);

    WorkOrder startDiagnosis(Long osId, String actor);

    WorkOrder concludeDiagnosis(Long osId, String diagnosis, List<DiagnosedItem> items, String actor);

    WorkOrder finish(Long osId, String actor);

    WorkOrder fail(Long osId, String detail, String actor);

    record DiagnosedItem(String referenceId, int quantity) {}
}
