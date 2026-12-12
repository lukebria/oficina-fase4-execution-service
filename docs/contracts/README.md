# Contratos de mensagem (v1)

Contratos das mensagens trocadas entre o OS Service (orquestrador da saga), o Billing Service e o Execution
Service. Cada serviço mantém **uma cópia** destes arquivos, sem biblioteca compartilhada, para que os builds não
dependam uns dos outros. O teste `MessageContractsTest` garante que cada exemplo daqui casa com o record Java
correspondente.

## Filas e tópico (SQS/SNS **FIFO**)

| Nome físico (`<env>` = `homolog` ou `prod`) | Dono | Conteúdo |
|---|---|---|
| `oficina-fase4-execution-commands-<env>.fifo` (+ DLQ) | Execution | Comandos do OS para o Execution |
| `oficina-fase4-billing-commands-<env>.fifo` (+ DLQ) | Billing | Comandos do OS para o Billing |
| `oficina-fase4-os-saga-replies-<env>.fifo` (+ DLQ) | OS | Respostas de Billing e Execution para o orquestrador |
| `oficina-fase4-os-events-<env>.fifo` (SNS) | OS | Evento `OrdemServicoStatusAlterado` |

Cada serviço cria (Terraform) só as filas de entrada dele e descobre as dos outros pelo nome (`GetQueueUrl`).

## Envelope

Todo corpo de mensagem é um JSON com este formato:

| Campo | Tipo | Regra |
|---|---|---|
| `messageId` | UUID | Único por mensagem. É também o `MessageDeduplicationId` |
| `type` | string | Nome da mensagem (ex.: `GerarOrcamento`) |
| `version` | inteiro | Versão do contrato do payload. Hoje sempre `1` |
| `sagaId` | UUID | Id da saga. Toda resposta **copia** o `sagaId` do comando que a originou, inclusive as que nascem de webhook (`PagamentoConfirmado`). Nulo só nos eventos de domínio |
| `correlationId` | string | Copiado do comando para a resposta. Vai para os logs (`correlationId` no MDC) |
| `occurredAt` | ISO-8601 UTC | Momento em que a mensagem foi gerada |
| `source` | string | Serviço que gerou a mensagem (`oficina-fase4-<serviço>`) |
| `payload` | objeto | Conteúdo específico do `type` (exemplos nas pastas abaixo) |

**Atributos da mensagem** (SQS `MessageAttributes` / SNS `MessageAttributes`, todos `String`):
`type`, `correlationId` e `traceparent` (W3C, para o trace distribuído no New Relic).

**Parâmetros FIFO no envio**:
- `MessageGroupId` = `sagaId` em comandos e respostas (ordem garantida dentro da saga); `os-<osId>` nos eventos.
- `MessageDeduplicationId` = `messageId`.

## Regras para quem consome
- **Idempotência**: guarde o `messageId` processado na mesma transação do efeito e descarte repetidas. A
  deduplicação do SQS só cobre 5 minutos e o outbox entrega pelo menos uma vez.
- **Leitor tolerante**: ignore campos desconhecidos. Um campo novo e opcional não muda a `version`; uma mudança
  incompatível vira `version: 2`.
- Só apague a mensagem da fila depois de confirmar a transação. Mensagem que não dá para interpretar não deve ser
  apagada: ela vai para a DLQ depois de 5 recebimentos.
- Se uma mensagem falhar, não processe as seguintes do mesmo `MessageGroupId` no mesmo lote.

## Regras da saga (plano 04.4)
- **Comandos de compensação** (`CancelarDiagnostico`, `CancelarOrcamento`, `LiberarReserva`, `EstornarPagamento`)
  são **idempotentes por `osId`** e **sempre confirmados** com a resposta correspondente (`DiagnosticoCancelado`,
  `OrcamentoCancelado`, `ReservaLiberada`, `PagamentoEstornado`), mesmo quando não há nada a desfazer (ex.:
  `CancelarOrcamento` sem orçamento criado). Sem confirmação em 10 min, o OS reenvia o comando com outro
  `messageId`; depois de 3 reenvios a saga vai para `FAILED`.
- O Execution envia `DiagnosticoIniciado` quando o mecânico pega a OS da fila (a OS sai de `RECEBIDA`) e
  `ExecucaoIniciada` só depois de reservar as peças (a OS só então vai para `EM_EXECUCAO`).
- Uma resposta fora do passo esperado é ignorada pelo orquestrador e fica registrada na linha do tempo da saga.
  A exceção é `PagamentoConfirmado` depois de a OS ser cancelada: o OS responde com `EstornarPagamento`.

## Catálogo

| Pasta | Mensagens |
|---|---|
| [`commands/`](commands/) | `IniciarDiagnostico`, `CancelarDiagnostico`, `ExecutarServico`, `LiberarReserva` (→ Execution); `GerarOrcamento`, `CancelarOrcamento`, `EstornarPagamento` (→ Billing) |
| [`replies/`](replies/) | `DiagnosticoIniciado`, `DiagnosticoConcluido`, `DiagnosticoCancelado`, `ExecucaoIniciada`, `ExecucaoFinalizada`, `ExecucaoFalhou`, `ReservaLiberada` (Execution); `OrcamentoGerado`, `OrcamentoAprovado`, `OrcamentoRecusado`, `PagamentoConfirmado`, `PagamentoRecusado`, `OrcamentoCancelado`, `PagamentoEstornado` (Billing) |
| [`events/`](events/) | `OrdemServicoStatusAlterado` |

Valores enumerados: `items[].type` = `SERVICE` \| `PART`; `ExecucaoFalhou.reason` = `SEM_ESTOQUE` \|
`ERRO_EXECUCAO`; `PagamentoRecusado.reason` = `RECUSADO` \| `EXPIRADO`. Os preços (`unitPrice`) vêm do catálogo do
Execution, e o Billing só soma e persiste o orçamento.
