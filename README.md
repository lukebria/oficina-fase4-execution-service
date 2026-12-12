# oficina-fase4-execution-service

[![Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=alert_status)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) [![Coverage](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=coverage)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) [![Bugs](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=bugs)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) [![Code Smells](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=code_smells)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service)

Microsservico de Execucao e Producao (Java/Spring Boot, DynamoDB) - Tech Challenge Fase 4 POSTECH-FIAP

> Em construção (plano 06 da Fase 4). O README completo (papel na Saga, DynamoDB, cobertura, Swagger/Postman) entra no
> passo 7.

## O que é
Participante da **Saga orquestrada pelo OS Service**: fila de trabalho do mecânico, diagnóstico, catálogo de serviços
e peças, estoque e execução. Recebe comandos pela fila SQS FIFO `oficina-fase4-execution-commands-<env>.fifo` e
responde ao orquestrador. Banco: **DynamoDB** (o NoSQL do projeto). Contratos de mensagem: os mesmos do OS Service
([`docs/contracts/`](https://github.com/lukebria/oficina-fase4-os-service/tree/master/docs/contracts)).

- Autenticação: JWT emitido pelo login do OS Service (`POST /os/api/auth/login`), validado aqui com o mesmo
  `JWT_SECRET`. Perfis com acesso: `ADMIN` e `MECHANIC`. Sem token: 401; perfil sem permissão: 403.
- Swagger: `/execution/swagger-ui.html` (local: http://localhost:3000/execution/swagger-ui.html).

## Mensageria (SQS FIFO)
- Entrada: `oficina-fase4-execution-commands-<env>.fifo` (`IniciarDiagnostico`, `CancelarDiagnostico`,
  `ExecutarServico`, `LiberarReserva`). Saída: `oficina-fase4-os-saga-replies-<env>.fifo`, do OS Service.
- **Tudo ou nada no DynamoDB**: o registro de mensagem processada (condicional, então uma repetição é descartada), as
  mudanças de estado e as respostas no outbox vão num único `TransactWriteItems`.
- O relay envia as respostas pendentes uma por saga, na ordem, com backoff de 2 s até 5 min. Mensagem ilegível ou com
  erro persistente vai para a DLQ depois de 5 recebimentos.
- Desligada por padrão (`MESSAGING_ENABLED=false`): as respostas vão para o outbox, mas nada sai e nenhum cliente SQS é
  criado.
- Contratos: cópia do catálogo v1 em [`docs/contracts/`](docs/contracts/README.md), com teste que garante que os
  exemplos casam com os records.

## Infra própria (Terraform)
4 tabelas DynamoDB e a fila de comandos SQS FIFO com DLQ por ambiente, em [`infra/`](infra/README.md). Validada no CI
(`fmt` e `validate`, sem credenciais) e analisada pelo SonarCloud. `plan`/`apply` pelo workflow `Infra (Terraform)` e
destroy pelo `Destroy (infra do Execution Service)`.

## Deploy (Kubernetes)
O workflow `CD` roda depois do CI verde num push em `homolog` ou `master`, ou por disparo manual. Só roda com a
variable `DEPLOY_ENABLED=true` (ou no disparo manual), porque gasta crédito do Learner Lab. Etapas: `infra.yml`
(Terraform) → imagem no ECR `oficina-fase4-execution-service` (tag = SHA) → `kubectl apply` de [`k8s/`](k8s/) →
`rollout status` → smoke test em `/execution/actuator/health` pelo Kong.

| Branch | Namespace | Host no Kong | Tabelas |
|---|---|---|---|
| `master` | `prod` | hostname do Load Balancer do Kong | `oficina-fase4-execution-prod-*` |
| `homolog` | `homolog` | `homolog.oficina-fase4.local` (enviar o cabeçalho `Host`) | `oficina-fase4-execution-homolog-*` |

- Pod sem root, sem token do Kubernetes e com sistema de arquivos só de leitura; HPA de 1 a 3 réplicas por CPU.
- Credenciais AWS (DynamoDB, SQS): LabRole do nó, sem nada no manifest. Secrets do repositório: `JWT_SECRET` (o mesmo
  do OS Service) e `NEW_RELIC_LICENSE_KEY`, gravados pelo pipeline num Secret do Kubernetes, sem passar por arquivo.
- Pré-requisitos: `oficina-fase4-infra-k8s` no ar e credenciais AWS válidas nos secrets do repositório.

## Como rodar
```bash
./mvnw verify   # testes e gate de cobertura (JaCoCo >= 80%)
```

## Qualidade de código (SonarCloud)

A análise roda no CI a cada Pull Request. Assim que o pipeline de CI estiver ativo, o quality gate e a cobertura
mínima de **80%** passam a ser checagens obrigatórias para o merge. Até a primeira análise, os badges aparecem vazios.

- Painel do projeto: https://sonarcloud.io/project/overview?id=lukebria_oficina-fase4-execution-service
- Organização: `2026-oficina-mvp-pos-fiap` · Chave do projeto: `lukebria_oficina-fase4-execution-service`

## Fluxo de branches
`feat/*` → `homolog` → `master` (PR obrigatório; `master` protegida).
