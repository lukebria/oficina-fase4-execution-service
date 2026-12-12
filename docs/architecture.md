# Arquitetura do Execution Service

Detalhe do que o [README](../README.md) resume. Decisões e alternativas nas [ADRs](architecture/adrs/), contratos em
[`contracts/`](contracts/README.md) e diagramas em [`diagramas/`](diagramas/README.md).

## Papel no sistema
Participante da saga orquestrada pelo OS Service (ADR-004).
- **É dono de**: fila do mecânico, diagnóstico, catálogo de serviços e peças, estoque e execução.
- **Não é dono de**: OS, cliente e veículo (OS Service); orçamento, aprovação e pagamento (Billing). Recebe do OS só o
  necessário para o mecânico trabalhar (código da OS, veículo, observações) e responde por mensagem.

## Camadas (hexagonal)

| Módulo | Domínio | Aplicação | Adapters |
|---|---|---|---|
| `catalog` | `CatalogItem` (serviço ou peça, preço, estoque) | `CatalogService` | REST `/api/catalog`; DynamoDB `catalog`; `StockDynamoDbAdapter` (reserva e devolução como escritas da transação); seed inicial |
| `workorder` | `WorkOrder` (estados, itens, reserva, histórico, versão) | `WorkOrderCommandHandler` (comandos da saga), `WorkOrderService` (ações do mecânico) | REST `/api/work-orders`; DynamoDB `work-orders` |
| `messaging` | Envelope, contratos v1, `OutboxMessage` | `CommandDispatcher`, `OutboxWriter`, `OutboxRelay` | Consumidor SQS, transporte SQS, DynamoDB `outbox` e `processed-messages`, tracing |
| `shared` | — | Unidade de trabalho (`UnitOfWork`, `WriteConflictException`) | `DynamoDbUnitOfWork`, segurança JWT, erros HTTP, observabilidade |

A unidade de trabalho é uma porta: os casos de uso só acrescentam escritas e chamam `commit()`. A implementação do
DynamoDB transforma tudo num `TransactWriteItems` e traduz o cancelamento em "qual condição falhou" pelo rótulo de
cada escrita (`processed-message`, `stock:<peça>`, `work-order:<osId>`).

## Caminho de um comando

```mermaid
sequenceDiagram
    participant Q as execution-commands.fifo
    participant L as Consumidor SQS
    participant D as CommandDispatcher
    participant H as WorkOrderCommandHandler
    participant DB as DynamoDB
    participant R as OutboxRelay
    participant OS as os-saga-replies.fifo

    L->>Q: ReceiveMessage (long polling 20 s)
    L->>D: corpo da mensagem
    D->>DB: messageId já processado? (atalho)
    D->>H: comando tipado + unidade de trabalho
    H->>H: regra da OS (estado, reserva, compensação)
    D->>DB: TransactWriteItems: processed-message (condicional) + OS/estoque + resposta no outbox
    L->>Q: DeleteMessage
    loop a cada 1 s
        R->>DB: pendentes pelo índice status-createdAt (uma por saga)
        R->>OS: SendMessage (MessageGroupId = sagaId)
        R->>DB: marca SENT (TTL de 7 dias)
    end
```

## Tratamento de falhas

| Situação | Comportamento |
|---|---|
| Peça sem estoque na reserva | A transação é cancelada e nada é reservado. Uma nova transação grava a falta na OS e responde `ExecucaoFalhou SEM_ESTOQUE` |
| Comando repetido | Descartado pelo atalho ou pela condição da mensagem processada, sem efeito duplicado |
| Dois mecânicos na mesma OS | Lock otimista: o segundo recebe 409 e precisa recarregar |
| Erro inesperado no handler | Nada é gravado, a mensagem volta à fila em 60 s e vai para a DLQ depois de 5 recebimentos |
| Mensagem ilegível | Log de erro, não é apagada e vai para a DLQ, sem travar outras sagas |
| SQS fora do ar ao responder | O relay tenta de novo com backoff (2 s até 5 min); a saga do lado do OS tem prazo e compensa se precisar |
| Compensação sem nada a desfazer | Confirma assim mesmo (`DiagnosticoCancelado`, `ReservaLiberada`) |

## Observabilidade
- Logs JSON (ECS) com `trace.id`, `span.id` e `correlationId`. O `traceparent` chega nos atributos da mensagem e o
  consumo abre um span filho, e cada resposta leva o trace adiante.
- Métricas: `messaging.command.received` (por tipo e desfecho), `messaging.outbox.sent|retry|failed`.
- Dashboards e alerta de DLQ: plano 09.

## Segurança
- JWT do OS Service validado com o mesmo segredo, perfil pelo claim `role` (ADR-005). 401 sem token, 403 sem perfil.
- CSRF desligado de propósito: API stateless, autenticada só por cabeçalho (`java:S4502` revisado).
- No cluster: pod sem root, sem token do Kubernetes e com sistema de arquivos só de leitura. Acesso ao DynamoDB e ao SQS
  pela LabRole do nó, sem credencial em arquivo.
