# ADR-001 — DynamoDB, com uma tabela por agregado

| | |
|---|---|
| **Status** | Aceito (plano 06, passos 2 a 5) |
| **Data** | 2026-12-12 |

## Contexto

O enunciado exige banco próprio por serviço e pelo menos um banco NoSQL no conjunto. O OS e o Billing são
relacionais (PostgreSQL). Os dados do Execution são acessados quase sempre por chave (a OS pelo `osId`, a peça pelo
id), mais uma fila por status. A operação crítica é a **reserva de peças**, que precisa ser atômica e nunca deixar o
estoque negativo.

## Decisão

- **Amazon DynamoDB** (decisão 4), com **uma tabela por agregado**: `catalog`, `work-orders`, `outbox` e
  `processed-messages`, com o prefixo do ambiente (`oficina-fase4-execution-<env>-*`).
- Índices: `work-orders` com `status-updatedAt` (fila do mecânico) e `outbox` com `status-createdAt` (relay).
- **On-demand** (sem custo parado), criptografia gerenciada pela AWS, PITR, e TTL no outbox e nas mensagens
  processadas.
- Itens, reserva e histórico da OS ficam **dentro do próprio item** (listas de mapas): a OS é lida e gravada inteira,
  com lock otimista (`version`).
- AWS SDK v2 com o **Enhanced Client** para o mapeamento, e o cliente de baixo nível para transações e escritas
  condicionais.

## Alternativas consideradas

- **Single-table design** (tudo numa tabela com chaves compostas): é a prática clássica do DynamoDB e economiza
  tabelas, mas é mais difícil de entender, explicar e testar. Os padrões de acesso são poucos e simples.
- **DocumentDB / MongoDB**: outro NoSQL possível, mas é um cluster pago por hora, enquanto o DynamoDB em on-demand não
  custa nada parado no Learner Lab.
- **PostgreSQL**: atenderia, mas o projeto precisa de um NoSQL, e o modelo do Execution (agregado lido por chave)
  encaixa bem no DynamoDB.

## Consequências

- Transações do DynamoDB (`TransactWriteItems`, até 100 itens) dão a atomicidade da reserva (ADR-003) e do outbox
  (ADR-002).
- Sem joins: a OS guarda o preço e a descrição dos itens no momento do diagnóstico, o que é o certo para um orçamento.
- Localmente e nos testes, o **DynamoDB Local** (Testcontainers) substitui a AWS; o app cria as tabelas sozinho só
  nesse modo (`create-tables`). Na AWS, quem cria é o Terraform, com as mesmas chaves e índices.
