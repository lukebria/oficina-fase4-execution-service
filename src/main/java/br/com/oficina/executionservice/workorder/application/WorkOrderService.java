package br.com.oficina.executionservice.workorder.application;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.BudgetItem;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoConcluido;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoIniciado;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFalhou;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFinalizada;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutionFailureReason;
import br.com.oficina.executionservice.messaging.domain.contract.ItemType;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import br.com.oficina.executionservice.shared.exception.BusinessException;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import br.com.oficina.executionservice.workorder.application.port.in.WorkOrderUseCase;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderItem;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ações do mecânico. Cada uma grava a OS (com a versão lida) e a resposta ao orquestrador numa só transação; se outra
 * pessoa gravou antes, nada é salvo e a API devolve 409. Qualquer mecânico age em qualquer OS (plano 06.4, resposta 1b):
 * o histórico registra quem fez.
 */
@Service
public class WorkOrderService implements WorkOrderUseCase {
    private final WorkOrderRepositoryPort workOrders;
    private final CatalogRepositoryPort catalog;
    private final ReplyPublisher replies;
    private final UnitOfWorkFactory unitOfWork;
    private final Clock clock;

    public WorkOrderService(WorkOrderRepositoryPort workOrders, CatalogRepositoryPort catalog, ReplyPublisher replies,
                            UnitOfWorkFactory unitOfWork, Clock clock) {
        this.workOrders = workOrders;
        this.catalog = catalog;
        this.replies = replies;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    @Override
    public List<WorkOrder> list(WorkOrderStatus status) {
        return workOrders.findByStatus(status == null ? WorkOrderStatus.AGUARDANDO_DIAGNOSTICO : status);
    }

    @Override
    public WorkOrder get(Long osId) {
        return workOrders.findById(osId)
                .orElseThrow(() -> new BusinessException("OS não encontrada no Execution: " + osId, HttpStatus.NOT_FOUND));
    }

    @Override
    public WorkOrder startDiagnosis(Long osId, String actor) {
        return act(osId, (order, now) -> {
            order.startDiagnosis(actor, now);
            return new DiagnosticoIniciado(osId, now);
        });
    }

    @Override
    public WorkOrder concludeDiagnosis(Long osId, String diagnosis, List<DiagnosedItem> items, String actor) {
        var priced = (items == null ? List.<DiagnosedItem>of() : items).stream().map(this::price).toList();
        return act(osId, (order, now) -> {
            order.concludeDiagnosis(diagnosis, priced, actor, now);
            var budgetItems = priced.stream().map(item -> new BudgetItem(ItemType.valueOf(item.type().name()),
                    item.referenceId(), item.description(), item.quantity(), item.unitPrice())).toList();
            return new DiagnosticoConcluido(osId, order.getDiagnosis(), budgetItems);
        });
    }

    @Override
    public WorkOrder finish(Long osId, String actor) {
        return act(osId, (order, now) -> {
            order.finish(actor, now);
            return new ExecucaoFinalizada(osId, now);
        });
    }

    @Override
    public WorkOrder fail(Long osId, String detail, String actor) {
        return act(osId, (order, now) -> {
            order.fail(detail, actor, now);
            return new ExecucaoFalhou(osId, ExecutionFailureReason.ERRO_EXECUCAO, detail.trim());
        });
    }

    /** Item do catálogo, ativo, com o preço de agora. O estoque não bloqueia o diagnóstico (resposta 2a). */
    private WorkOrderItem price(DiagnosedItem requested) {
        if (requested.quantity() <= 0) {
            throw new BusinessException("Quantidade deve ser maior que zero: " + requested.referenceId(), HttpStatus.BAD_REQUEST);
        }
        var item = catalog.findById(requested.referenceId())
                .filter(found -> found.isActive())
                .orElseThrow(() -> new BusinessException("Item inexistente ou inativo no catálogo: " + requested.referenceId(),
                        HttpStatus.BAD_REQUEST, Map.of("referenceId", String.valueOf(requested.referenceId()))));
        return new WorkOrderItem(item.getType(), item.getId(), item.getName(), requested.quantity(), item.getUnitPrice());
    }

    private WorkOrder act(Long osId, Transition transition) {
        var order = get(osId);
        var now = clock.instant();
        var reply = transition.apply(order, now);
        var work = unitOfWork.begin();
        workOrders.update(order, work);
        replies.reply(origin(order, now), reply, work);
        try {
            work.commit();
        } catch (WriteConflictException conflict) {
            throw new BusinessException("A OS foi alterada por outra pessoa; recarregue e tente de novo",
                    HttpStatus.CONFLICT);
        }
        return get(osId);
    }

    /** As ações do mecânico chegam por HTTP: a resposta usa o sagaId e o correlationId guardados na OS. */
    private static MessageMetadata origin(WorkOrder order, Instant now) {
        return new MessageMetadata(UUID.randomUUID(), "api", order.getSagaId(), order.getCorrelationId(), now);
    }

    @FunctionalInterface
    private interface Transition {
        ReplyPayload apply(WorkOrder order, Instant now);
    }
}
