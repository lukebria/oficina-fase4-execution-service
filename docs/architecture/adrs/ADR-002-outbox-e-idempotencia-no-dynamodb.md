# ADR-002 — Unidade de trabalho, outbox e idempotência no DynamoDB

| | |
|---|---|
| **Status** | Aceito (plano 06, passo 3) |
| **Data** | 2026-12-12 |

## Contexto

O Execution recebe comandos do orquestrador por SQS FIFO e responde pela fila do OS Service. A mudança de estado e o
envio da resposta não podem se separar: se o pod cair entre os dois, o orquestrador fica esperando ou recebe uma
resposta de algo que não foi gravado. O SQS entrega **pelo menos uma vez**, então o mesmo comando pode chegar duas
vezes, e reservar peças duas vezes seria um erro grave.

## Decisão

- **Unidade de trabalho** (`DynamoDbUnitOfWork`): cada comando vira um único `TransactWriteItems` com:
  1. o registro de **mensagem processada**, gravado com a condição "não existir";
  2. as **mudanças de estado** (OS, estoque);
  3. a **resposta no outbox**.
  
  Tudo ou nada.
- Se a condição da mensagem processada falhar, o comando é uma **repetição** e é descartado. Antes da transação, uma
  consulta rápida evita trabalho na repetição comum; a condição cobre duas réplicas processando o mesmo comando ao
  mesmo tempo.
- Se outra condição falhar (ex.: estoque), a `WriteConflictException` diz qual foi, pelo rótulo de cada escrita, e o
  handler ganha **uma segunda unidade de trabalho** (`onConflict`) para gravar outro desfecho (ADR-003).
- **Relay** agendado: lê as pendentes pelo índice `status-createdAt`, envia **uma por saga, a mais antiga**, com
  backoff de 2 s até 5 min, e desiste depois de 10 tentativas. As datas são gravadas com 9 casas de nanossegundos para
  a ordem alfabética ser a cronológica.
- **TTL** apaga as respostas enviadas (7 dias) e as mensagens processadas (14 dias).

## Alternativas consideradas

- **DynamoDB Streams** lidos pelo serviço: dispensa o polling, mas exige controle de shards e checkpoint, sem ganho no
  volume do projeto.
- **Publicar direto depois de gravar**: mais simples, mas perde a resposta se o pod cair entre as duas operações.

## Consequências

- O DynamoDB não tem trava por linha (`SKIP LOCKED`): duas réplicas podem enviar a mesma resposta. O SQS descarta a
  cópia pelo `MessageDeduplicationId` (= `messageId`) e o OS, pela idempotência do consumo.
- Uma transação aceita até 100 escritas, o que limita uma OS a algo como 95 peças diferentes, muito acima do uso real.
