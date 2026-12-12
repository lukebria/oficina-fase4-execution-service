# ADR-003 — Reserva atômica de peças e início automático da execução

| | |
|---|---|
| **Status** | Aceito (plano 06.4) |
| **Data** | 2026-12-12 |

## Contexto

Depois do pagamento, o orquestrador envia `ExecutarServico`. As peças do diagnóstico precisam sair do estoque **todas
ou nenhuma**: reservar parte e falhar no meio deixaria o estoque errado. Duas OS podem disputar a última unidade. A
saga espera `ExecucaoIniciada` em até 10 minutos (decisão 17) e o contrato prevê `ExecucaoFalhou` com `SEM_ESTOQUE`.

## Decisão

- **Início automático**: ao receber `ExecutarServico`, o Execution reserva e já responde `ExecucaoIniciada`, sem
  esperar ação do mecânico (decisão 16: `EM_EXECUCAO` só depois da reserva).
- **Uma transação** com uma **baixa condicional por peça** (`SET stock = stock - :qtd` se `stock >= :qtd`), a OS indo
  para `EM_EXECUCAO` com a reserva gravada, e a resposta no outbox.
- Se qualquer peça faltar, o DynamoDB **cancela a transação inteira** e nada é reservado. No `onConflict`, o handler
  registra a falta no histórico da OS (que continua `DIAGNOSTICADA`) e responde **`ExecucaoFalhou SEM_ESTOQUE`**,
  com as peças em falta no `detail` (ex.: `part-filtro-oleo: 1 em estoque, precisa de 2`).
- **Devolução** (`LiberarReserva`): incremento das peças reservadas ainda não devolvidas, na mesma transação que cancela
  a OS. É idempotente: a OS guarda que a reserva foi liberada, e uma OS finalizada não devolve nada.
- O **diagnóstico não bloqueia por estoque** (plano 06.4): o estoque pode ser reposto até o pagamento, e a garantia de
  verdade é a reserva.

## Alternativas consideradas

- **Ler o estoque e depois gravar**: duas OS leriam a mesma última unidade e o estoque ficaria negativo.
- **Mecânico clica em "iniciar execução"**: mais realista, mas o prazo da saga precisaria subir, e a reserva ficaria
  presa à disponibilidade do mecânico.

## Consequências

- Testado no DynamoDB Local com 8 threads disputando a última unidade: exatamente uma consegue.
- O `detail` do `SEM_ESTOQUE` é calculado depois da recusa, lendo o estoque atual. Se outra OS devolveu peças nesse
  intervalo, a mensagem informa que o estoque mudou durante a reserva.
