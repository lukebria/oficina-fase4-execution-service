package br.com.oficina.executionservice.workorder.domain;

import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.NOW;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.diagnosed;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.executing;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.items;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.received;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkOrderTest {
    private static final String MECHANIC = "mecanico@oficina.com";

    @Test
    void receivedOrderShouldWaitForDiagnosisWithHistory() {
        var order = received(42);

        assertThat(order.getStatus()).isEqualTo(WorkOrderStatus.AGUARDANDO_DIAGNOSTICO);
        assertThat(order.getVersion()).isZero();
        assertThat(order.getVehicle().plate()).isEqualTo("ABC1D23");
        assertThat(order.getHistory()).singleElement().satisfies(entry -> {
            assertThat(entry.actor()).isEqualTo(HistoryEntry.ORCHESTRATOR);
            assertThat(entry.detail()).isEqualTo("Barulho ao frear");
        });
    }

    @Test
    void happyPathShouldMoveThroughStatusesAndRecordWhoDidIt() {
        var order = received(42);

        order.startDiagnosis(MECHANIC, NOW);
        assertThat(order.getMechanic()).isEqualTo(MECHANIC);
        order.concludeDiagnosis("  Troca de óleo  ", items(), "outro@oficina.com", NOW);
        assertThat(order.getStatus()).isEqualTo(WorkOrderStatus.DIAGNOSTICADA);
        assertThat(order.getDiagnosis()).isEqualTo("Troca de óleo");

        var parts = order.startExecution("b-9", NOW);
        assertThat(parts).containsExactly(new PartQuantity("part-filtro-oleo", 2), new PartQuantity("part-oleo-5w30", 4));
        assertThat(order.getReservedParts()).isEqualTo(parts);
        assertThat(order.getExecutionStartedAt()).isEqualTo(NOW);

        order.finish(MECHANIC, NOW);
        assertThat(order.getStatus()).isEqualTo(WorkOrderStatus.FINALIZADA);
        assertThat(order.getHistory()).extracting(HistoryEntry::actor)
                .containsExactly(HistoryEntry.ORCHESTRATOR, MECHANIC, "outro@oficina.com", HistoryEntry.ORCHESTRATOR, MECHANIC);
    }

    @Test
    void invalidTransitionsShouldBeConflicts() {
        var order = received(1);

        assertThatThrownBy(() -> order.finish(MECHANIC, NOW))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> order.startExecution("b", NOW)).isInstanceOf(BusinessException.class);
        var items = items();
        assertThatThrownBy(() -> order.concludeDiagnosis("x", items, MECHANIC, NOW)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> order.fail("x", MECHANIC, NOW)).isInstanceOf(BusinessException.class);
        order.startDiagnosis(MECHANIC, NOW);
        assertThatThrownBy(() -> order.startDiagnosis(MECHANIC, NOW)).isInstanceOf(BusinessException.class);
    }

    @Test
    void diagnosisAndFailureNeedContent() {
        var order = received(1);
        order.startDiagnosis(MECHANIC, NOW);
        var items = items();
        var none = List.<WorkOrderItem>of();

        assertThatThrownBy(() -> order.concludeDiagnosis(" ", items, MECHANIC, NOW))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> order.concludeDiagnosis("ok", none, MECHANIC, NOW)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> order.concludeDiagnosis("ok", null, MECHANIC, NOW)).isInstanceOf(BusinessException.class);

        var running = executing(2);
        assertThatThrownBy(() -> running.fail(" ", MECHANIC, NOW)).isInstanceOf(BusinessException.class);
        running.fail(" Elevador quebrou ", MECHANIC, NOW);
        assertThat(running.getStatus()).isEqualTo(WorkOrderStatus.FALHOU);
        assertThat(running.getHistory().getLast().detail()).isEqualTo("Elevador quebrou");
    }

    @Test
    void stockShortageShouldKeepOrderDiagnosed() {
        var order = diagnosed(3);

        order.registerStockShortage("part-filtro-oleo: 0 em estoque, precisa de 2", NOW);

        assertThat(order.getStatus()).isEqualTo(WorkOrderStatus.DIAGNOSTICADA);
        assertThat(order.getHistory().getLast().detail()).contains("part-filtro-oleo");
    }

    @Test
    void cancelDiagnosisOnlyBeforeExecution() {
        var waiting = received(4);
        assertThat(waiting.cancelDiagnosis("orçamento recusado", NOW)).isTrue();
        assertThat(waiting.getStatus()).isEqualTo(WorkOrderStatus.CANCELADA);

        var running = executing(5);
        assertThat(running.cancelDiagnosis("atrasado", NOW)).isFalse();
        assertThat(running.getStatus()).isEqualTo(WorkOrderStatus.EM_EXECUCAO);
        assertThat(running.getHistory().getLast().event()).contains("ignorado");
    }

    @Test
    void releaseReservationShouldReturnPartsOnceAndCancel() {
        var failed = executing(6);
        failed.fail("erro", MECHANIC, NOW);

        assertThat(failed.releaseReservation("compensação", NOW)).hasSize(2);
        assertThat(failed.getStatus()).isEqualTo(WorkOrderStatus.CANCELADA);
        assertThat(failed.isReservationReleased()).isTrue();
        assertThat(failed.releaseReservation("de novo", NOW)).as("não devolve duas vezes").isEmpty();
    }

    @Test
    void releaseReservationWithoutReservationOrAfterFinishShouldReturnNothing() {
        var diagnosed = diagnosed(7);
        assertThat(diagnosed.releaseReservation("sem estoque", NOW)).isEmpty();
        assertThat(diagnosed.getStatus()).isEqualTo(WorkOrderStatus.CANCELADA);

        var finished = executing(8);
        finished.finish(MECHANIC, NOW);
        assertThat(finished.releaseReservation("tarde", NOW)).isEmpty();
        assertThat(finished.getStatus()).isEqualTo(WorkOrderStatus.FINALIZADA);
    }
}
