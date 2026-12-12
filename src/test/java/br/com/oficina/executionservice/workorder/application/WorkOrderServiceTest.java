package br.com.oficina.executionservice.workorder.application;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.messaging.application.port.out.ReplyPublisher;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoConcluido;
import br.com.oficina.executionservice.messaging.domain.contract.DiagnosticoIniciado;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFalhou;
import br.com.oficina.executionservice.messaging.domain.contract.ExecucaoFinalizada;
import br.com.oficina.executionservice.messaging.domain.contract.ItemType;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import br.com.oficina.executionservice.shared.exception.BusinessException;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import br.com.oficina.executionservice.workorder.application.port.in.WorkOrderUseCase.DiagnosedItem;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.NOW;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.SAGA;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.executing;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.received;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkOrderServiceTest {
    private static final String MECHANIC = "mecanico@oficina.com";

    private final WorkOrderRepositoryPort workOrders = mock(WorkOrderRepositoryPort.class);
    private final CatalogRepositoryPort catalog = mock(CatalogRepositoryPort.class);
    private final ReplyPublisher replies = mock(ReplyPublisher.class);
    private final UnitOfWorkFactory factory = mock(UnitOfWorkFactory.class);
    private final UnitOfWork work = mock(UnitOfWork.class);
    private final WorkOrderService service = new WorkOrderService(workOrders, catalog, replies, factory,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(factory.begin()).thenReturn(work);
    }

    private ReplyPayload reply() {
        var origin = ArgumentCaptor.forClass(MessageMetadata.class);
        var payload = ArgumentCaptor.forClass(ReplyPayload.class);
        verify(replies).reply(origin.capture(), payload.capture(), eq(work));
        assertThat(origin.getValue().sagaId()).as("resposta usa o sagaId guardado na OS").isEqualTo(SAGA);
        return payload.getValue();
    }

    @Test
    void listShouldDefaultToWaitingForDiagnosis() {
        when(workOrders.findByStatus(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO)).thenReturn(List.of(received(1)));

        assertThat(service.list(null)).hasSize(1);
        service.list(WorkOrderStatus.EM_EXECUCAO);
        verify(workOrders).findByStatus(WorkOrderStatus.EM_EXECUCAO);
    }

    @Test
    void getShouldReturn404WhenMissing() {
        when(workOrders.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(9L))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void startDiagnosisShouldSaveAndReplyInOneTransaction() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(received(42)));

        service.startDiagnosis(42L, MECHANIC);

        var saved = ArgumentCaptor.forClass(WorkOrder.class);
        verify(workOrders).update(saved.capture(), eq(work));
        assertThat(saved.getValue().getMechanic()).isEqualTo(MECHANIC);
        assertThat(reply()).isEqualTo(new DiagnosticoIniciado(42L, NOW));
        verify(work).commit();
    }

    @Test
    void concludeDiagnosisShouldPriceItemsFromCatalog() {
        var order = received(42);
        order.startDiagnosis(MECHANIC, NOW);
        when(workOrders.findById(42L)).thenReturn(Optional.of(order));
        when(catalog.findById("part-filtro-oleo")).thenReturn(Optional.of(
                CatalogItem.newPart("part-filtro-oleo", "Filtro de óleo", null, new BigDecimal("45.90"), "F", 0, 5, NOW)));
        when(catalog.findById("svc-troca-oleo")).thenReturn(Optional.of(
                CatalogItem.newService("svc-troca-oleo", "Troca de óleo", null, new BigDecimal("180"), 60, NOW)));

        service.concludeDiagnosis(42L, "Troca", List.of(new DiagnosedItem("svc-troca-oleo", 1),
                new DiagnosedItem("part-filtro-oleo", 2)), MECHANIC);

        assertThat(reply()).isInstanceOfSatisfying(DiagnosticoConcluido.class, concluded -> {
            assertThat(concluded.items()).hasSize(2);
            assertThat(concluded.items().get(1).type()).isEqualTo(ItemType.PART);
            assertThat(concluded.items().get(1).unitPrice()).isEqualByComparingTo("45.90");
            assertThat(concluded.items().get(1).quantity()).isEqualTo(2);
        });
    }

    @Test
    void concludeDiagnosisShouldRejectUnknownInactiveOrZeroQuantityItems() {
        var inactive = CatalogItem.newService("svc-velho", "Velho", null, BigDecimal.ONE, 10, NOW);
        inactive.update(null, null, null, null, null, null, false, NOW);
        when(catalog.findById("svc-velho")).thenReturn(Optional.of(inactive));
        when(catalog.findById("svc-nada")).thenReturn(Optional.empty());
        var inactiveItem = List.of(new DiagnosedItem("svc-velho", 1));
        var unknown = List.of(new DiagnosedItem("svc-nada", 1));
        var zero = List.of(new DiagnosedItem("svc-velho", 0));

        assertThatThrownBy(() -> service.concludeDiagnosis(42L, "x", inactiveItem, MECHANIC)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.concludeDiagnosis(42L, "x", unknown, MECHANIC)).hasMessageContaining("svc-nada");
        assertThatThrownBy(() -> service.concludeDiagnosis(42L, "x", zero, MECHANIC)).hasMessageContaining("Quantidade");
        verify(work, never()).commit();
    }

    @Test
    void finishAndFailShouldReplyToTheSaga() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(executing(42)));
        service.finish(42L, MECHANIC);
        assertThat(reply()).isEqualTo(new ExecucaoFinalizada(42L, NOW));
    }

    @Test
    void failShouldReplyExecutionError() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(executing(42)));

        service.fail(42L, " Elevador quebrou ", MECHANIC);

        assertThat(reply()).isInstanceOfSatisfying(ExecucaoFalhou.class, f -> assertThat(f.detail()).isEqualTo("Elevador quebrou"));
    }

    @Test
    void concurrentChangeShouldBecome409() {
        when(workOrders.findById(42L)).thenReturn(Optional.of(received(42)));
        doThrow(new WriteConflictException(Set.of("work-order:42"), null)).when(work).commit();

        assertThatThrownBy(() -> service.startDiagnosis(42L, MECHANIC))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void emptyItemsShouldBeRejectedByTheDomain() {
        var order = received(42);
        order.startDiagnosis(MECHANIC, NOW);
        when(workOrders.findById(42L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.concludeDiagnosis(42L, "x", null, MECHANIC)).isInstanceOf(BusinessException.class);
        verify(replies, never()).reply(any(), any(), any());
    }
}
