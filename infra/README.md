# Infra do Execution Service (Terraform)

Recursos **próprios** do Execution Service. O cluster, o ECR e o Kong ficam no `oficina-fase4-infra-k8s`; a fila de
respostas da saga, no Terraform do OS Service.

| Recurso (por ambiente) | Nome | Observação |
|---|---|---|
| DynamoDB | `oficina-fase4-execution-<env>-catalog` | Serviços e peças com estoque (chave `id`) |
| DynamoDB | `oficina-fase4-execution-<env>-work-orders` | OS no Execution (chave `osId`), índice `status-updatedAt` para a fila do mecânico |
| DynamoDB | `oficina-fase4-execution-<env>-outbox` | Respostas à saga (chave `messageId`), índice `status-createdAt`, TTL `expiresAt` |
| DynamoDB | `oficina-fase4-execution-<env>-processed-messages` | Idempotência (chave `messageId`), TTL `expiresAt` |
| SQS FIFO | `oficina-fase4-execution-commands-<env>.fifo` | Comandos do orquestrador: visibility 60 s, long polling 20 s, DLQ após 5 recebimentos |
| SQS FIFO DLQ | `oficina-fase4-execution-commands-<env>-dlq.fifo` | Retenção de 14 dias; só aceita mensagens da fila de comandos |

- `<env>` = `homolog` e `prod`, os dois no mesmo state.
- Tabelas em on-demand (sem custo parado), com criptografia gerenciada pela AWS e recuperação a um ponto no tempo
  (PITR).
- As chaves e os índices são os mesmos que o app cria no DynamoDB Local. O prefixo é o `DYNAMODB_TABLE_PREFIX` do app.
- Sem IAM novo: os pods usam a LabRole do nó (plano 02).

## Dependências
- `oficina-fase4-infra-k8s` no ar: o bucket do state e a tabela de lock `oficina-fase4-tf-lock` vêm dele.
- State: bucket `oficina-mvp-tfstate-<conta>` (calculado por `scripts/state-bucket.sh`), key
  `oficina-fase4/execution-service/terraform.tfstate`.

## Como subir e derrubar
- **Pelo GitHub Actions**: `Infra (Terraform)` com `plan` ou `apply`; `Destroy (infra do Execution Service)` digitando
  `destroy`. O `cd.yml` (passo 6) chama o `infra.yml` antes do deploy.
- **Localmente** (credenciais do Learner Lab em `~/.aws/credentials`):
  ```bash
  terraform -chdir=infra init -backend-config="bucket=$(scripts/state-bucket.sh)"
  terraform -chdir=infra apply
  terraform -chdir=infra destroy
  ```
- Ordem: sobe depois do `infra-k8s` e é derrubada antes dele.

## Outputs
| Output | Uso |
|---|---|
| `dynamodb_table_prefixes` | `DYNAMODB_TABLE_PREFIX` de cada ambiente |
| `dynamodb_table_names` | Conferência |
| `commands_queue_urls`, `commands_dlq_urls` | Conferência e alerta de DLQ (plano 09) |
