# ADR-004 — Participante da saga orquestrada: comandos, respostas e compensações

| | |
|---|---|
| **Status** | Aceito (plano 06) |
| **Data** | 2026-12-12 |

## Contexto

A saga da OS é **orquestrada pelo OS Service** (ADR-001 do OS Service). O Execution é um participante: recebe
comandos, responde e desfaz o que fez quando o orquestrador pede. Os contratos v1 ficam documentados no OS Service e
são copiados em cada repositório (ADR-004 do OS Service).

## Decisão

- **Comandos aceitos**: `IniciarDiagnostico`, `ExecutarServico`, `CancelarDiagnostico` e `LiberarReserva`.
  **Respostas**: `DiagnosticoIniciado`, `DiagnosticoConcluido`, `DiagnosticoCancelado`, `ExecucaoIniciada`,
  `ExecucaoFinalizada`, `ExecucaoFalhou` e `ReservaLiberada`.
- Toda resposta copia o `sagaId` e o `correlationId` do comando. As respostas que nascem de uma ação do mecânico (por
  HTTP) usam os valores guardados na OS desde o `IniciarDiagnostico`.
- **Compensações sempre confirmadas** e **idempotentes por OS**: `CancelarDiagnostico` responde
  `DiagnosticoCancelado` e `LiberarReserva` responde `ReservaLiberada` mesmo quando não há nada a desfazer (OS
  inexistente, já cancelada ou sem reserva). Sem confirmação, o orquestrador reenviaria e acabaria marcando a saga como
  `FAILED`.
- **Comando repetido** não tem efeito duplicado (ADR-002). `ExecutarServico` repetido para uma OS já em execução
  responde de novo `ExecucaoIniciada`, sem reservar outra vez.
- **Comando fora de hora** (ex.: `ExecutarServico` para uma OS que não está diagnosticada) responde `ExecucaoFalhou`
  com `ERRO_EXECUCAO` e o motivo, para o orquestrador compensar em vez de esperar o prazo.
- Contratos: cópia de `docs/contracts/`, com teste que garante que cada exemplo casa com os records do Execution.

## Consequências

- O Execution não conhece o Billing nem a ordem da saga: só reage a comandos.
- Os 6 cenários BDD (`src/test/resources/features/`) simulam o orquestrador com os próprios exemplos JSON dos
  contratos.
