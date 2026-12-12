package br.com.oficina.executionservice.workorder.application;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.CancelarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoCancelado;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFalhou;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoIniciada;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutarServico;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutionFailureReason;
import br.com.oficina.executionservice.messaging.domain.contract.IniciarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.LiberarReserva;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import br.com.oficina.executionservice.messaging.domain.contract.ReservaLiberada;
import br.com.oficina.executionservice.messaging.domain.contract.VehicleInfo;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import br.com.oficina.executionservice.workorder.application.port.out.StockPort;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.NOW;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.diagnosed;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.executing;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.received;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkOrderCommandHandlerTest {
    private final WorkOrderRepositoryPort workOrders = mock(WorkOrderRepositoryPort.class);
    private final StockPort stock = mock(StockPort.class);
    private final CatalogRepositoryPort catalog = mock(CatalogRepositoryPort.class);
    private final ReplyPublisher replies = mock(ReplyPublisher.class);
    private final UnitOfWork work = mock(UnitOfWork.class);
    private final WorkOrderCommandHandler handler = new WorkOrderCommandHandler(workOrders, stock, catalog, replies,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final MessageMetadata metadata = new MessageMetadata(UUID.randomUUID(), "X", UUID.randomUUID(), "corr", NOW);

    private ReplyPayload reply() {
        var captor = ArgumentCaptor.forClass(ReplyPayload.class);
        verify(replies).reply(eq(metadata), captor.capture(), eq(work));
        return captor.getValue();
    }

    private WorkOrder saved() {
        var captor = ArgumentCaptor.forClass(WorkOrder.class);
        verify(workOrders).update(captor.capture(), eq(work));
        return captor.getValue();
    }

    @Test
    void iniciarDiagnosticoShouldQueueTheOrderWithoutReplying() {
        when(workOrders.findById(42L)).thenReturn(Optional.empty());

        handler.handle(metadata, new IniciarDiagnostico(42L, "OS-1", new VehicleInfo("ABC1D23", "Fiat", "Uno", 2020), "freio"), work);

        var created = ArgumentCaptor.forClass(WorkOrder.class);
        verify(workOrders).create(created.capture(), eq(work));
        assertThat(created.getValue().getStatus()).isEqualTo(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO);
        assertThat(created.getValue().getSagaId()).isEqualTo(metadata.sagaId());
        assertThat(created.getValue().getCorrelationId()).isEqualTo("corr");
        assertThat(created.getValue().getVehicle().model()).isEqualTo("Uno");
        verify(replies, never()).reply(any(), any(), any());
    }

    @Test
    void iniciarDiagnosticoForExistingOrderOrWithoutVehicleShouldBeHandled() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(received(42)));
        handler.handle(metadata, new IniciarDiagnostico(42L, "OS-1", null, null), work);
        verify(workOrders, never()).create(any(), any());

        when(workOrders.findById(43L)).thenReturn(Optional.empty());
        handler.handle(metadata, new IniciarDiagnostico(43L, "OS-2", null, null), work);
        var created = ArgumentCaptor.forClass(WorkOrder.class);
        verify(workOrders).create(created.capture(), eq(work));
        assertThat(created.getValue().getVehicle()).isNull();
    }

    @Test
    void executarServicoShouldReservePartsMoveToExecutionAndReply() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(diagnosed(42)));

        handler.handle(metadata, new ExecutarServico(42L, "b-1"), work);

        verify(stock).reserve(List.of(new PartQuantity("part-filtro-oleo", 2), new PartQuantity("part-oleo-5w30", 4)), work);
        assertThat(saved().getStatus()).isEqualTo(WorkOrderStatus.EM_EXECUCAO);
        assertThat(reply()).isEqualTo(new ExecucaoIniciada(42L, NOW));
    }

    @Test
    void repeatedExecutarServicoShouldReplyAgainWithoutReserving() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(executing(42)));

        handler.handle(metadata, new ExecutarServico(42L, "b-1"), work);

        verify(stock, never()).reserve(any(), any());
        assertThat(reply()).isInstanceOf(ExecucaoIniciada.class);
    }

    @Test
    void executarServicoForMissingOrWrongStatusShouldReplyExecutionError() {
        when(workOrders.findById(1L)).thenReturn(Optional.empty());
        handler.handle(metadata, new ExecutarServico(1L, "b"), work);
        assertThat(reply()).isInstanceOfSatisfying(ExecucaoFalhou.class,
                f -> assertThat(f.reason()).isEqualTo(ExecutionFailureReason.ERRO_EXECUCAO));

        var other = mock(UnitOfWork.class);
        when(workOrders.findById(2L)).thenReturn(Optional.of(received(2)));
        handler.handle(metadata, new ExecutarServico(2L, "b"), other);
        var captor = ArgumentCaptor.forClass(ReplyPayload.class);
        verify(replies).reply(eq(metadata), captor.capture(), eq(other));
        assertThat(((ExecucaoFalhou) captor.getValue()).detail()).contains("AGUARDANDO_DIAGNOSTICO");
        verify(stock, never()).reserve(any(), any());
    }

    @Test
    void stockConflictShouldReplySemEstoqueWithMissingParts() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(diagnosed(42)));
        when(catalog.findById("part-filtro-oleo")).thenReturn(Optional.of(
                CatalogItem.newPart("part-filtro-oleo", "Filtro", null, BigDecimal.TEN, "F", 1, 0, NOW)));
        when(catalog.findById("part-oleo-5w30")).thenReturn(Optional.of(
                CatalogItem.newPart("part-oleo-5w30", "Óleo", null, BigDecimal.TEN, "O", 80, 0, NOW)));
        var conflict = new WriteConflictException(Set.of("stock:part-filtro-oleo"), null);

        handler.onConflict(metadata, new ExecutarServico(42L, "b-1"), conflict, work);

        assertThat(reply()).isInstanceOfSatisfying(ExecucaoFalhou.class, f -> {
            assertThat(f.reason()).isEqualTo(ExecutionFailureReason.SEM_ESTOQUE);
            assertThat(f.detail()).isEqualTo("part-filtro-oleo: 1 em estoque, precisa de 2");
        });
        var order = saved();
        assertThat(order.getStatus()).isEqualTo(WorkOrderStatus.DIAGNOSTICADA);
        assertThat(order.getHistory().getLast().event()).contains("sem estoque");
    }

    @Test
    void stockConflictWhenStockRecoveredShouldStillExplain() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(diagnosed(42)));
        when(catalog.findById(any())).thenReturn(Optional.of(
                CatalogItem.newPart("part-x", "X", null, BigDecimal.TEN, "X", 99, 0, NOW)));

        handler.onConflict(metadata, new ExecutarServico(42L, "b"), new WriteConflictException(Set.of("stock:part-x"), null), work);

        assertThat(((ExecucaoFalhou) reply()).detail()).isEqualTo("estoque mudou durante a reserva");
    }

    @Test
    void otherConflictsShouldBeRethrown() {
        var versionConflict = new WriteConflictException(Set.of("work-order:42"), null);
        var execute = new ExecutarServico(42L, "b");
        assertThatThrownBy(() -> handler.onConflict(metadata, execute, versionConflict, work)).isSameAs(versionConflict);

        var stockConflict = new WriteConflictException(Set.of("stock:x"), null);
        var release = new LiberarReserva(42L, "r");
        assertThatThrownBy(() -> handler.onConflict(metadata, release, stockConflict, work)).isSameAs(stockConflict);

        when(workOrders.findById(42L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> handler.onConflict(metadata, execute, stockConflict, work)).isSameAs(stockConflict);
    }

    @Test
    void cancelarDiagnosticoShouldCancelAndAlwaysConfirm() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(received(42)));

        handler.handle(metadata, new CancelarDiagnostico(42L, "recusado"), work);

        assertThat(saved().getStatus()).isEqualTo(WorkOrderStatus.CANCELADA);
        assertThat(reply()).isEqualTo(new DiagnosticoCancelado(42L));
    }

    @Test
    void cancelarDiagnosticoWithoutOrderShouldStillConfirm() {
        when(workOrders.findById(9L)).thenReturn(Optional.empty());

        handler.handle(metadata, new CancelarDiagnostico(9L, "x"), work);

        verify(workOrders, never()).update(any(), any());
        assertThat(reply()).isEqualTo(new DiagnosticoCancelado(9L));
    }

    @Test
    void liberarReservaShouldReturnPartsAndConfirm() {
        var order = executing(42);
        order.fail("erro", "m", NOW);
        when(workOrders.findById(42L)).thenReturn(Optional.of(order));

        handler.handle(metadata, new LiberarReserva(42L, "falha"), work);

        verify(stock).release(List.of(new PartQuantity("part-filtro-oleo", 2), new PartQuantity("part-oleo-5w30", 4)), work);
        assertThat(saved().getStatus()).isEqualTo(WorkOrderStatus.CANCELADA);
        assertThat(reply()).isEqualTo(new ReservaLiberada(42L));
    }

    @Test
    void liberarReservaWithNothingReservedOrNoOrderShouldOnlyConfirm() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(diagnosed(42)));
        handler.handle(metadata, new LiberarReserva(42L, "sem estoque"), work);
        verify(stock, never()).release(any(), any());
        assertThat(reply()).isEqualTo(new ReservaLiberada(42L));

        var other = mock(UnitOfWork.class);
        when(workOrders.findById(9L)).thenReturn(Optional.empty());
        handler.handle(metadata, new LiberarReserva(9L, "x"), other);
        verify(replies).reply(metadata, new ReservaLiberada(9L), other);
    }
}
