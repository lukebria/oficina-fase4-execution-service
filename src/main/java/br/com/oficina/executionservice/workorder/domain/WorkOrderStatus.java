package br.com.oficina.executionservice.workorder.domain;

/** Status da OS no Execution (não é o status da OS no OS Service, que é guiado pela saga). */
public enum WorkOrderStatus {
    AGUARDANDO_DIAGNOSTICO,
    EM_DIAGNOSTICO,
    DIAGNOSTICADA,
    EM_EXECUCAO,
    FINALIZADA,
    FALHOU,
    CANCELADA
}
