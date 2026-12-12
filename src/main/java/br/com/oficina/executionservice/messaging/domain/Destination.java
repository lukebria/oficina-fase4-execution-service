package br.com.oficina.executionservice.messaging.domain;

/**
 * Fila de origem ou de destino. O nome físico é montado com o ambiente: {@code oficina-fase4-<nome>-<env>.fifo}.
 */
public enum Destination {
    /** Entrada: comandos do orquestrador (fila deste serviço, criada pelo Terraform daqui). */
    EXECUTION_COMMANDS("execution-commands"),
    /** Saída: respostas para o orquestrador (fila do OS Service, descoberta pelo nome). */
    OS_SAGA_REPLIES("os-saga-replies");

    private final String nameSuffix;

    Destination(String nameSuffix) {
        this.nameSuffix = nameSuffix;
    }

    public String getNameSuffix() {
        return nameSuffix;
    }
}
