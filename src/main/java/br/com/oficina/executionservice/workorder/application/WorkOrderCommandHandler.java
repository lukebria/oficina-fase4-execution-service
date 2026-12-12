package br.com.oficina.executionservice.workorder.application;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.messaging.application.port.in.CommandHandler;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.CancelarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoCancelado;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFalhou;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoIniciada;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutarServico;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutionFailureReason;
import br.com.oficina.executionservice.messaging.domain.contract.IniciarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.LiberarReserva;
import br.com.oficina.executionservice.messaging.domain.contract.ReservaLiberada;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import br.com.oficina.executionservice.workorder.application.port.out.StockPort;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import br.com.oficina.executionservice.workorder.domain.Vehicle;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.stream.Collectors;

/**
 * Comandos do orquestrador (plano 06.4). Cada um acrescenta as escritas na unidade de trabalho do dispatcher, que as
 * confirma junto com o registro de mensagem processada: um comando repetido não reserva nem devolve peças duas vezes.
 * Compensações sempre confirmam, mesmo sem nada a desfazer (regra do contrato).
 */
@Component
public class WorkOrderCommandHandler implements CommandHandler {
    private static final Logger LOG = LoggerFactory.getLogger(WorkOrderCommandHandler.class);

    private final WorkOrderRepositoryPort workOrders;
    private final StockPort stock;
    private final CatalogRepositoryPort catalog;
    private final ReplyPublisher replies;
    private final Clock clock;

    public WorkOrderCommandHandler(WorkOrderRepositoryPort workOrders, StockPort stock, CatalogRepositoryPort catalog,
                                   ReplyPublisher replies, Clock clock) {
        this.workOrders = workOrders;
        this.stock = stock;
        this.catalog = catalog;
        this.replies = replies;
        this.clock = clock;
    }

    @Override
    public void handle(MessageMetadata metadata, CommandPayload command, UnitOfWork work) {
        switch (command) {
            case IniciarDiagnostico c -> receive(metadata, c, work);
            case ExecutarServico c -> execute(metadata, c, work);
            case CancelarDiagnostico c -> cancelDiagnosis(metadata, c, work);
            case LiberarReserva c -> releaseReservation(metadata, c, work);
        }
    }

    /** A reserva falhou por estoque: grava a falta e responde {@code SEM_ESTOQUE}; outro conflito volta para a fila. */
    @Override
    public void onConflict(MessageMetadata metadata, CommandPayload command, WriteConflictException conflict, UnitOfWork retry) {
        if (!(command instanceof ExecutarServico execute) || !conflict.failedAny(StockPort.RESERVE_LABEL_PREFIX)) {
            throw conflict;
        }
        var order = workOrders.findById(execute.osId()).orElseThrow(() -> conflict);
        var detail = shortageDetail(order);
        order.registerStockShortage(detail, clock.instant());
        workOrders.update(order, retry);
        replies.reply(metadata, new ExecucaoFalhou(execute.osId(), ExecutionFailureReason.SEM_ESTOQUE, detail), retry);
        LOG.warn("OS {}: execução recusada por falta de estoque ({})", execute.osId(), detail);
    }

    private void receive(MessageMetadata metadata, IniciarDiagnostico command, UnitOfWork work) {
        if (workOrders.findById(command.osId()).isPresent()) {
            LOG.info("OS {} já estava na fila do Execution; IniciarDiagnostico ignorado", command.osId());
            return;
        }
        var vehicle = command.vehicle() == null ? null : new Vehicle(command.vehicle().plate(), command.vehicle().brand(),
                command.vehicle().model(), command.vehicle().year());
        workOrders.create(WorkOrder.receive(command.osId(), command.osCode(), metadata.sagaId(), metadata.correlationId(),
                vehicle, command.customerNotes(), clock.instant()), work);
    }

    private void execute(MessageMetadata metadata, ExecutarServico command, UnitOfWork work) {
        var found = workOrders.findById(command.osId());
        if (found.isEmpty()) {
            replies.reply(metadata, new ExecucaoFalhou(command.osId(), ExecutionFailureReason.ERRO_EXECUCAO,
                    "OS não encontrada no Execution"), work);
            return;
        }
        var order = found.get();
        if (order.getStatus() == WorkOrderStatus.EM_EXECUCAO) {
            replies.reply(metadata, new ExecucaoIniciada(command.osId(), order.getExecutionStartedAt()), work);
            return;
        }
        if (order.getStatus() != WorkOrderStatus.DIAGNOSTICADA) {
            replies.reply(metadata, new ExecucaoFalhou(command.osId(), ExecutionFailureReason.ERRO_EXECUCAO,
                    "OS em " + order.getStatus() + ", esperado DIAGNOSTICADA"), work);
            return;
        }
        var now = clock.instant();
        var parts = order.startExecution(command.budgetId(), now);
        stock.reserve(parts, work);
        workOrders.update(order, work);
        replies.reply(metadata, new ExecucaoIniciada(command.osId(), now), work);
    }

    private void cancelDiagnosis(MessageMetadata metadata, CancelarDiagnostico command, UnitOfWork work) {
        workOrders.findById(command.osId()).ifPresent(order -> {
            order.cancelDiagnosis(command.reason(), clock.instant());
            workOrders.update(order, work);
        });
        replies.reply(metadata, new DiagnosticoCancelado(command.osId()), work);
    }

    private void releaseReservation(MessageMetadata metadata, LiberarReserva command, UnitOfWork work) {
        workOrders.findById(command.osId()).ifPresent(order -> {
            var parts = order.releaseReservation(command.reason(), clock.instant());
            if (!parts.isEmpty()) {
                stock.release(parts, work);
            }
            workOrders.update(order, work);
        });
        replies.reply(metadata, new ReservaLiberada(command.osId()), work);
    }

    /** Peças que faltam agora, para o {@code detail} do {@code ExecucaoFalhou} (ex.: "part-x: 0 em estoque, precisa de 1"). */
    private String shortageDetail(WorkOrder order) {
        var needed = order.getItems().stream()
                .filter(item -> item.type() == br.com.oficina.executionservice.catalog.domain.CatalogItemType.PART)
                .collect(Collectors.groupingBy(item -> item.referenceId(), java.util.LinkedHashMap::new,
                        Collectors.summingInt(item -> item.quantity())));
        var missing = needed.entrySet().stream()
                .map(e -> new PartQuantity(e.getKey(), e.getValue()))
                .filter(part -> availableOf(part.partId()) < part.quantity())
                .map(part -> part.partId() + ": " + availableOf(part.partId()) + " em estoque, precisa de " + part.quantity())
                .collect(Collectors.joining("; "));
        return missing.isEmpty() ? "estoque mudou durante a reserva" : missing;
    }

    private int availableOf(String partId) {
        return catalog.findById(partId).map(part -> part.getStock()).orElse(0);
    }
}
