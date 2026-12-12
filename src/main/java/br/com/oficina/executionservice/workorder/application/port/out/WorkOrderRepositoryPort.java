package br.com.oficina.executionservice.workorder.application.port.out;

import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;

import java.util.List;
import java.util.Optional;

public interface WorkOrderRepositoryPort {
    /** Rótulo das escritas da OS na unidade de trabalho; a condição falha se outra gravação chegou antes. */
    static String label(Long osId) {
        return "work-order:" + osId;
    }

    Optional<WorkOrder> findById(Long osId);

    /** Fila por status, da mais antiga para a mais nova (última alteração). */
    List<WorkOrder> findByStatus(WorkOrderStatus status);

    /** Grava uma OS nova, só se ainda não existir. */
    void create(WorkOrder order, UnitOfWork unitOfWork);

    /** Grava a OS só se a versão no banco for a lida ({@link WorkOrder#getVersion()}); a nova versão é a seguinte. */
    void update(WorkOrder order, UnitOfWork unitOfWork);
}
