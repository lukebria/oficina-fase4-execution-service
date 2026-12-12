package br.com.oficina.executionservice.workorder.domain;

import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A OS dentro do Execution: fila do mecânico, diagnóstico, reserva de peças e execução. As transições que respondem ao
 * orquestrador ficam aqui; o estoque e as mensagens são gravados pelo caso de uso na mesma unidade de trabalho.
 * {@code version} é o lock otimista: a gravação exige a versão lida.
 */
public final class WorkOrder {
    private static final Set<WorkOrderStatus> CANCELLABLE = EnumSet.of(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO,
            WorkOrderStatus.EM_DIAGNOSTICO, WorkOrderStatus.DIAGNOSTICADA);

    private final Long osId;
    private final String osCode;
    private final UUID sagaId;
    private final String correlationId;
    private final Vehicle vehicle;
    private final String customerNotes;
    private final Instant createdAt;
    private final long version;
    private final List<HistoryEntry> history;
    private WorkOrderStatus status;
    private String mechanic;
    private String diagnosis;
    private List<WorkOrderItem> items;
    private List<PartQuantity> reservedParts;
    private boolean reservationReleased;
    private Instant executionStartedAt;
    private Instant updatedAt;

    @SuppressWarnings("java:S107") // reconstrução a partir do banco: todos os campos da OS
    public WorkOrder(Long osId, String osCode, UUID sagaId, String correlationId, Vehicle vehicle, String customerNotes,
                     WorkOrderStatus status, String mechanic, String diagnosis, List<WorkOrderItem> items,
                     List<PartQuantity> reservedParts, boolean reservationReleased, Instant executionStartedAt,
                     List<HistoryEntry> history, Instant createdAt, Instant updatedAt, long version) {
        this.osId = Objects.requireNonNull(osId, "osId");
        this.osCode = osCode;
        this.sagaId = sagaId;
        this.correlationId = correlationId;
        this.vehicle = vehicle;
        this.customerNotes = customerNotes;
        this.status = Objects.requireNonNull(status, "status");
        this.mechanic = mechanic;
        this.diagnosis = diagnosis;
        this.items = List.copyOf(items == null ? List.of() : items);
        this.reservedParts = List.copyOf(reservedParts == null ? List.of() : reservedParts);
        this.reservationReleased = reservationReleased;
        this.executionStartedAt = executionStartedAt;
        this.history = new ArrayList<>(history == null ? List.of() : history);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** OS recebida do orquestrador ({@code IniciarDiagnostico}): entra na fila do mecânico. */
    @SuppressWarnings("java:S107")
    public static WorkOrder receive(Long osId, String osCode, UUID sagaId, String correlationId, Vehicle vehicle,
                                    String customerNotes, Instant now) {
        var order = new WorkOrder(osId, osCode, sagaId, correlationId, vehicle, customerNotes,
                WorkOrderStatus.AGUARDANDO_DIAGNOSTICO, null, null, List.of(), List.of(), false, null, List.of(), now, now, 0);
        order.record(now, "OS recebida para diagnóstico", HistoryEntry.ORCHESTRATOR, customerNotes);
        return order;
    }

    /** O mecânico pega a OS da fila. */
    public void startDiagnosis(String actor, Instant now) {
        require(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO, "pegar para diagnóstico");
        status = WorkOrderStatus.EM_DIAGNOSTICO;
        mechanic = actor;
        record(now, "Diagnóstico iniciado", actor, null);
    }

    /** O mecânico registra o diagnóstico com os itens já precificados pelo catálogo. */
    public void concludeDiagnosis(String text, List<WorkOrderItem> diagnosedItems, String actor, Instant now) {
        require(WorkOrderStatus.EM_DIAGNOSTICO, "concluir o diagnóstico");
        if (text == null || text.isBlank()) {
            throw new BusinessException("O diagnóstico é obrigatório", HttpStatus.BAD_REQUEST);
        }
        if (diagnosedItems == null || diagnosedItems.isEmpty()) {
            throw new BusinessException("O diagnóstico precisa de pelo menos um serviço ou peça", HttpStatus.BAD_REQUEST);
        }
        status = WorkOrderStatus.DIAGNOSTICADA;
        diagnosis = text.trim();
        items = List.copyOf(diagnosedItems);
        record(now, "Diagnóstico concluído", actor, diagnosedItems.size() + " itens");
    }

    /**
     * Começa a execução ({@code ExecutarServico}): devolve as peças a reservar (somadas por id), que o caso de uso grava
     * na mesma transação que esta mudança. Se faltar estoque, a transação inteira é cancelada.
     */
    public List<PartQuantity> startExecution(String budgetId, Instant now) {
        require(WorkOrderStatus.DIAGNOSTICADA, "iniciar a execução");
        Map<String, Integer> totals = new LinkedHashMap<>();
        items.stream().filter(item -> item.type() == CatalogItemType.PART)
                .forEach(item -> totals.merge(item.referenceId(), item.quantity(), Integer::sum));
        var parts = totals.entrySet().stream().map(e -> new PartQuantity(e.getKey(), e.getValue())).toList();
        status = WorkOrderStatus.EM_EXECUCAO;
        reservedParts = parts;
        reservationReleased = false;
        executionStartedAt = now;
        record(now, "Execução iniciada, peças reservadas", HistoryEntry.ORCHESTRATOR,
                "orçamento " + budgetId + ", " + parts.size() + " peças");
        return parts;
    }

    /** A reserva falhou por falta de estoque: a OS continua diagnosticada e a falta fica registrada. */
    public void registerStockShortage(String detail, Instant now) {
        record(now, "Execução recusada: sem estoque", HistoryEntry.ORCHESTRATOR, detail);
    }

    public void finish(String actor, Instant now) {
        require(WorkOrderStatus.EM_EXECUCAO, "finalizar");
        status = WorkOrderStatus.FINALIZADA;
        record(now, "Execução finalizada", actor, null);
    }

    /** Erro durante a execução: as peças continuam reservadas até a compensação ({@code LiberarReserva}). */
    public void fail(String detail, String actor, Instant now) {
        require(WorkOrderStatus.EM_EXECUCAO, "registrar falha");
        if (detail == null || detail.isBlank()) {
            throw new BusinessException("Descreva a falha", HttpStatus.BAD_REQUEST);
        }
        status = WorkOrderStatus.FALHOU;
        record(now, "Falha na execução", actor, detail.trim());
    }

    /** Compensação {@code CancelarDiagnostico}: só antes da execução. Devolve se mudou algo. */
    public boolean cancelDiagnosis(String reason, Instant now) {
        if (!CANCELLABLE.contains(status)) {
            record(now, "Cancelamento do diagnóstico ignorado (status " + status + ")", HistoryEntry.ORCHESTRATOR, reason);
            return false;
        }
        status = WorkOrderStatus.CANCELADA;
        record(now, "Diagnóstico cancelado", HistoryEntry.ORCHESTRATOR, reason);
        return true;
    }

    /**
     * Compensação {@code LiberarReserva}: devolve as peças reservadas ainda não liberadas e cancela a OS. Uma OS
     * finalizada não devolve nada (as peças foram usadas).
     */
    public List<PartQuantity> releaseReservation(String reason, Instant now) {
        if (status == WorkOrderStatus.FINALIZADA) {
            record(now, "Liberação da reserva ignorada: OS já finalizada", HistoryEntry.ORCHESTRATOR, reason);
            return List.of();
        }
        var toReturn = reservationReleased ? List.<PartQuantity>of() : reservedParts;
        reservationReleased = true;
        status = WorkOrderStatus.CANCELADA;
        record(now, toReturn.isEmpty() ? "Cancelada sem peças a devolver" : "Reserva liberada, peças devolvidas",
                HistoryEntry.ORCHESTRATOR, reason);
        return toReturn;
    }

    private void require(WorkOrderStatus expected, String action) {
        if (status != expected) {
            throw new BusinessException("Não é possível " + action + " com a OS em " + status, HttpStatus.CONFLICT);
        }
    }

    private void record(Instant now, String event, String actor, String detail) {
        history.add(new HistoryEntry(now, event, actor, detail));
        updatedAt = now;
    }

    public Long getOsId() {
        return osId;
    }

    public String getOsCode() {
        return osCode;
    }

    public UUID getSagaId() {
        return sagaId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public String getCustomerNotes() {
        return customerNotes;
    }

    public WorkOrderStatus getStatus() {
        return status;
    }

    public String getMechanic() {
        return mechanic;
    }

    public String getDiagnosis() {
        return diagnosis;
    }

    public List<WorkOrderItem> getItems() {
        return items;
    }

    public List<PartQuantity> getReservedParts() {
        return reservedParts;
    }

    public boolean isReservationReleased() {
        return reservationReleased;
    }

    public Instant getExecutionStartedAt() {
        return executionStartedAt;
    }

    public List<HistoryEntry> getHistory() {
        return List.copyOf(history);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
