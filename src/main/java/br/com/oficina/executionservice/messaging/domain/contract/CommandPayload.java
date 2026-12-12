package br.com.oficina.executionservice.messaging.domain.contract;

/**
 * Comandos que o Execution recebe do orquestrador (fila {@code execution-commands}). O nome do tipo na mensagem é o
 * nome simples do record (contrato v1).
 */
public sealed interface CommandPayload permits
        IniciarDiagnostico,
        CancelarDiagnostico,
        ExecutarServico,
        LiberarReserva {

    /** Toda mensagem da saga é sobre uma OS. */
    Long osId();
}
