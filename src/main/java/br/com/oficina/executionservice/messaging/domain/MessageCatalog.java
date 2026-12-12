package br.com.oficina.executionservice.messaging.domain;

import br.com.oficina.executionservice.messaging.domain.contract.CancelarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.messaging.domain.contract.ExecutarServico;
import br.com.oficina.executionservice.messaging.domain.contract.IniciarDiagnostico;
import br.com.oficina.executionservice.messaging.domain.contract.LiberarReserva;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Catálogo v1 do lado do Execution: comandos que ele aceita; o nome do tipo é o nome simples do record. */
public final class MessageCatalog {
    public static final int CONTRACT_VERSION = 1;
    public static final String SOURCE = "oficina-fase4-execution-service";

    private static final Map<String, Class<? extends CommandPayload>> COMMAND_TYPES =
            Stream.<Class<? extends CommandPayload>>of(IniciarDiagnostico.class, CancelarDiagnostico.class,
                            ExecutarServico.class, LiberarReserva.class)
                    .collect(Collectors.toUnmodifiableMap(Class::getSimpleName, Function.identity()));

    private MessageCatalog() {
    }

    public static String typeName(Object payload) {
        return payload.getClass().getSimpleName();
    }

    public static Optional<Class<? extends CommandPayload>> commandClass(String typeName) {
        return Optional.ofNullable(typeName).map(COMMAND_TYPES::get);
    }

    public static Map<String, Class<? extends CommandPayload>> commandTypes() {
        return COMMAND_TYPES;
    }
}
