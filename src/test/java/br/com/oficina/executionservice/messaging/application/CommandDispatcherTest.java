package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.in.CommandHandler;
import br.com.oficina.executionservice.messaging.application.port.out.ProcessedMessagePort;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.UnreadableMessageException;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutarServico;
import br.com.oficina.executionservice.messaging.domain.contract.IniciarDiagnostico;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.shared.transaction.UnitOfWorkFactory;
import br.com.oficina.executionservice.shared.transaction.WriteConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommandDispatcherTest {
    private final ProcessedMessagePort processed = mock(ProcessedMessagePort.class);
    private final CommandHandler handler = mock(CommandHandler.class);
    private final UnitOfWorkFactory factory = mock(UnitOfWorkFactory.class);
    private final UnitOfWork work = mock(UnitOfWork.class);
    private final UnitOfWork retry = mock(UnitOfWork.class);
    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        when(factory.begin()).thenReturn(work, retry);
        dispatcher = new CommandDispatcher(processed, handler, factory, JsonMapper.builder().build());
    }

    private static String example(String type) throws IOException {
        return Files.readString(Path.of("docs", "contracts", "commands", type + ".json"));
    }

    @Test
    void shouldDeliverTypedCommandAndCommitWithProcessedMarker() throws IOException {
        var result = dispatcher.dispatch(example("IniciarDiagnostico"));

        assertThat(result.outcome()).isEqualTo(CommandDispatcher.Outcome.PROCESSED);
        var command = ArgumentCaptor.forClass(CommandPayload.class);
        var metadata = ArgumentCaptor.forClass(MessageMetadata.class);
        verify(handler).handle(metadata.capture(), command.capture(), any());
        assertThat(command.getValue()).isInstanceOfSatisfying(IniciarDiagnostico.class, c -> {
            assertThat(c.osId()).isEqualTo(42L);
            assertThat(c.vehicle().plate()).isEqualTo("ABC1D23");
        });
        assertThat(metadata.getValue().type()).isEqualTo("IniciarDiagnostico");
        assertThat(metadata.getValue().sagaId()).isNotNull();
        verify(processed).register(metadata.getValue(), work);
        verify(work).commit();
    }

    @Test
    void alreadyProcessedMessageShouldBeSkippedWithoutCallingHandler() throws IOException {
        when(processed.exists(any())).thenReturn(true);

        var result = dispatcher.dispatch(example("ExecutarServico"));

        assertThat(result.outcome()).isEqualTo(CommandDispatcher.Outcome.DUPLICATE);
        verify(handler, never()).handle(any(), any(), any());
    }

    @Test
    void concurrentDuplicateShouldBeDetectedByProcessedCondition() throws IOException {
        doThrow(new WriteConflictException(Set.of(ProcessedMessagePort.LABEL), null)).when(work).commit();

        assertThat(dispatcher.dispatch(example("LiberarReserva")).outcome()).isEqualTo(CommandDispatcher.Outcome.DUPLICATE);
        verify(handler, never()).onConflict(any(), any(), any(), any());
    }

    @Test
    void otherConflictShouldGiveHandlerASecondUnitOfWork() throws IOException {
        var conflict = new WriteConflictException(Set.of("stock:part-filtro-oleo"), null);
        doThrow(conflict).when(work).commit();

        var result = dispatcher.dispatch(example("ExecutarServico"));

        assertThat(result.outcome()).isEqualTo(CommandDispatcher.Outcome.PROCESSED);
        verify(handler).onConflict(any(), any(ExecutarServico.class), any(), any());
        verify(processed).register(any(), org.mockito.ArgumentMatchers.same(retry));
        verify(retry).commit();
    }

    @Test
    void duplicateDuringRetryShouldBeReportedAsDuplicate() throws IOException {
        doThrow(new WriteConflictException(Set.of("stock:x"), null)).when(work).commit();
        doThrow(new WriteConflictException(Set.of(ProcessedMessagePort.LABEL), null)).when(retry).commit();

        assertThat(dispatcher.dispatch(example("ExecutarServico")).outcome()).isEqualTo(CommandDispatcher.Outcome.DUPLICATE);
    }

    @Test
    void persistentConflictShouldPropagateSoTheMessageReturnsToTheQueue() throws IOException {
        doThrow(new WriteConflictException(Set.of("stock:x"), null)).when(work).commit();
        doThrow(new WriteConflictException(Set.of("work-order:42"), null)).when(retry).commit();

        var body = example("ExecutarServico");
        assertThatThrownBy(() -> dispatcher.dispatch(body)).isInstanceOf(WriteConflictException.class);
    }

    @Test
    void defaultConflictHandlingShouldRethrow() {
        CommandHandler noFallback = (metadata, command, unitOfWork) -> { };
        var conflict = new WriteConflictException(Set.of("x"), null);

        assertThatThrownBy(() -> noFallback.onConflict(null, null, conflict, retry)).isSameAs(conflict);
    }

    @Test
    void unreadableMessagesShouldBeRejected() {
        var messageId = UUID.randomUUID();
        assertThatThrownBy(() -> dispatcher.dispatch("não é json")).isInstanceOf(UnreadableMessageException.class);
        assertThatThrownBy(() -> dispatcher.dispatch("{\"type\":\"GerarOrcamento\",\"messageId\":\"" + messageId + "\"}"))
                .isInstanceOf(UnreadableMessageException.class).hasMessageContaining("desconhecido");
        assertThatThrownBy(() -> dispatcher.dispatch("{\"type\":\"ExecutarServico\",\"payload\":{}}"))
                .isInstanceOf(UnreadableMessageException.class).hasMessageContaining("sagaId");
        var noOsId = "{\"type\":\"ExecutarServico\",\"messageId\":\"" + messageId + "\",\"sagaId\":\"" + UUID.randomUUID()
                + "\",\"payload\":{\"budgetId\":\"b-1\"}}";
        assertThatThrownBy(() -> dispatcher.dispatch(noOsId)).hasMessageContaining("osId");
        var badPayload = "{\"type\":\"ExecutarServico\",\"messageId\":\"" + messageId + "\",\"sagaId\":\"" + UUID.randomUUID()
                + "\",\"payload\":{\"osId\":\"abc\"}}";
        assertThatThrownBy(() -> dispatcher.dispatch(badPayload)).hasMessageContaining("Payload inválido");
    }

    @Test
    void unknownPayloadFieldsShouldBeIgnored() {
        var body = "{\"type\":\"ExecutarServico\",\"messageId\":\"" + UUID.randomUUID() + "\",\"sagaId\":\"" + UUID.randomUUID()
                + "\",\"novoCampo\":1,\"payload\":{\"osId\":7,\"budgetId\":\"b-1\",\"campoFuturo\":true}}";

        assertThat(dispatcher.dispatch(body).outcome()).isEqualTo(CommandDispatcher.Outcome.PROCESSED);
    }
}
