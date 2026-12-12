# oficina-fase4-execution-service

[![Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=alert_status)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) [![Coverage](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=coverage)](https://sonarcloud.io/component_measures?id=lukebria_oficina-fase4-execution-service&metric=coverage) [![Bugs](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=bugs)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) [![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=lukebria_oficina-fase4-execution-service&metric=vulnerabilities)](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service)

**Execution Service** da oficina mecânica (Tech Challenge Fase 4, POSTECH/FIAP 12SOAT): fila do mecânico, diagnóstico,
catálogo de serviços e peças, estoque e execução. Participa da **Saga orquestrada pelo OS Service**. Banco:
**DynamoDB**, o NoSQL do projeto.

| Repositório | Papel |
|---|---|
| [oficina-fase4-os-service](https://github.com/lukebria/oficina-fase4-os-service) | OS, cadastros, login e **orquestrador da saga** |
| [oficina-fase4-billing-service](https://github.com/lukebria/oficina-fase4-billing-service) | Orçamento, aprovação e pagamento |
| **oficina-fase4-execution-service** (este) | Diagnóstico, catálogo, estoque e execução |
| [oficina-fase4-infra-k8s](https://github.com/lukebria/oficina-fase4-infra-k8s) | EKS, ECR, Kong, New Relic |
| [oficina-fase4-auth-function](https://github.com/lukebria/oficina-fase4-auth-function) | Lambda de autenticação do cliente |

## Sumário
[Responsabilidades](#responsabilidades) · [Stack](#stack) · [Arquitetura](#arquitetura) ·
[Papel na Saga](#papel-na-saga) · [DynamoDB](#dynamodb) · [Mensageria](#mensageria-sqs-fifo) · [APIs](#apis) ·
[Qualidade e cobertura](#qualidade-e-cobertura) · [Como rodar](#como-rodar) · [Infra](#infra-própria-terraform) ·
[Deploy](#deploy-kubernetes)

## Responsabilidades
- **Fila do mecânico**: a OS chega pelo comando `IniciarDiagnostico` e espera o mecânico pegar.
- **Diagnóstico**: o mecânico registra o diagnóstico com serviços e peças do catálogo; os **preços vêm do catálogo**.
- **Catálogo e estoque**: CRUD de serviços e peças para o admin, ajuste de estoque atômico.
- **Execução**: reserva atômica das peças ao receber `ExecutarServico`, finalização ou registro de falha.
- **Compensações**: `CancelarDiagnostico` e `LiberarReserva` (devolve as peças).

Não tem login próprio: valida o **JWT do OS Service** e usa o perfil do token (`ADMIN`, `MECHANIC`).

## Stack
Java 21 · Spring Boot 4 (Web, Security, Validation, Actuator) · **Amazon DynamoDB** (AWS SDK v2 + Enhanced Client) ·
Amazon SQS FIFO · JWT (jjwt) · springdoc-openapi · OpenTelemetry → New Relic · JUnit 5, Mockito, **Testcontainers
(DynamoDB Local)**, **Cucumber** · JaCoCo, PMD, SpotBugs, Checkstyle, SonarCloud · Docker · Kubernetes (EKS) + Kong ·
Terraform · GitHub Actions.

## Arquitetura
Hexagonal, por módulo (`catalog`, `workorder`, `messaging`, `shared`). Uma **unidade de trabalho** abstrai a transação
do DynamoDB: casos de uso acrescentam escritas, e a implementação confirma tudo num `TransactWriteItems`. Detalhes em
[`docs/architecture.md`](docs/architecture.md).

```mermaid
flowchart LR
    mec([Mecânico / Admin]) -->|JWT do OS| kong[Kong /execution/**] --> web[REST]
    subgraph ex[Execution Service]
        web --> app[Casos de uso]
        listener[Consumidor SQS] --> handler[Handler dos comandos]
        app --> uow[Unidade de trabalho]
        handler --> uow
        relay[OutboxRelay]
    end
    cq[[execution-commands.fifo]] --> listener
    uow --> ddb[(DynamoDB)]
    relay --> ddb
    relay --> rq[[os-saga-replies.fifo]]
    os[OS Service<br/>orquestrador] --> cq
    rq --> os
```

| ADR | Decisão |
|---|---|
| [ADR-001](docs/architecture/adrs/ADR-001-dynamodb-tabela-por-agregado.md) | DynamoDB, uma tabela por agregado |
| [ADR-002](docs/architecture/adrs/ADR-002-outbox-e-idempotencia-no-dynamodb.md) | Unidade de trabalho, outbox e idempotência no DynamoDB |
| [ADR-003](docs/architecture/adrs/ADR-003-reserva-atomica-de-pecas.md) | Reserva atômica de peças e início automático da execução |
| [ADR-004](docs/architecture/adrs/ADR-004-participante-da-saga.md) | Participante da saga: comandos, respostas e compensações |
| [ADR-005](docs/architecture/adrs/ADR-005-autenticacao-stateless.md) | Autenticação stateless com o JWT do OS Service |

## Papel na Saga
A saga é **orquestrada** pelo OS Service; a estratégia e a justificativa estão no
[README do OS Service](https://github.com/lukebria/oficina-fase4-os-service#saga-estratégia-e-justificativa). O
Execution é **participante**: reage a comandos, responde e desfaz o que fez quando pedido (ADR-004).

```mermaid
sequenceDiagram
    autonumber
    participant OS as OS Service
    participant EX as Execution
    actor M as Mecânico
    OS->>EX: IniciarDiagnostico
    M->>EX: pega a OS
    EX-->>OS: DiagnosticoIniciado
    M->>EX: registra diagnóstico
    EX-->>OS: DiagnosticoConcluido (itens com preço)
    OS->>EX: ExecutarServico
    EX-->>OS: ExecucaoIniciada (peças reservadas) ou ExecucaoFalhou SEM_ESTOQUE
    M->>EX: finaliza
    EX-->>OS: ExecucaoFinalizada
```

| Comando | O Execution faz | Responde |
|---|---|---|
| `IniciarDiagnostico` | Coloca a OS na fila do mecânico | Nada (o `DiagnosticoIniciado` sai quando o mecânico pega) |
| `ExecutarServico` | Reserva **todas** as peças, muda a OS e responde numa transação só | `ExecucaoIniciada`; se faltar peça, nada é reservado e responde `ExecucaoFalhou SEM_ESTOQUE` com as peças em falta |
| `CancelarDiagnostico` | Cancela a OS se ainda não está em execução | `DiagnosticoCancelado`, **sempre** |
| `LiberarReserva` | Devolve as peças reservadas (uma vez só) e cancela a OS | `ReservaLiberada`, **sempre** |

Comando repetido não tem efeito duplicado; compensação sem nada a desfazer confirma assim mesmo.

## DynamoDB
4 tabelas por ambiente (`oficina-fase4-execution-<env>-*`), em on-demand, criptografadas, com PITR (ADR-001).

```mermaid
erDiagram
    catalog {
        string id PK
    }
    work_orders {
        number osId PK
    }
    outbox {
        string messageId PK
    }
    processed_messages {
        string messageId PK
    }
    work_orders ||--o{ catalog : "itens e reserva"
```

- `work-orders`: índice `status-updatedAt` (fila do mecânico) e lock otimista (`version`).
- `outbox`: índice `status-createdAt` (relay) e TTL das enviadas. `processed-messages`: TTL.
- **Reserva atômica**: baixa condicional por peça (`stock >= quantidade`) na mesma transação da OS e da resposta
  (ADR-003). Testada com 8 threads disputando a última unidade: só uma consegue.
- Diagrama completo em [`docs/diagramas/05-tabelas-dynamodb.mmd`](docs/diagramas/05-tabelas-dynamodb.mmd).

## Mensageria (SQS FIFO)
- Entrada: `oficina-fase4-execution-commands-<env>.fifo` (+ DLQ). Saída: `oficina-fase4-os-saga-replies-<env>.fifo`,
  do OS Service, descoberta pelo nome.
- **Tudo ou nada** (ADR-002): registro de mensagem processada (condicional), mudanças e resposta no outbox num único
  `TransactWriteItems`. O relay envia uma resposta por saga, na ordem, com backoff.
- Contratos v1: cópia de [`docs/contracts/`](docs/contracts/README.md), com teste que garante que os exemplos casam com
  os records.
- Desligada por padrão (`MESSAGING_ENABLED=false`): as respostas vão para o outbox e nada sai.

## APIs
Swagger: `/execution/swagger-ui.html` (local: http://localhost:3001/execution/swagger-ui.html, com o compose). Token:
login no OS Service (`POST /os/api/auth/login`). Collection Postman em [`docs/postman/`](docs/postman/README.md).

| Método e caminho (prefixo `/execution`) | Quem pode |
|---|---|
| `GET /api/work-orders?status=...`, `GET /api/work-orders/{osId}` | Admin, mecânico |
| `POST /api/work-orders/{osId}/diagnosis/start` | Admin, mecânico (envia `DiagnosticoIniciado`) |
| `POST /api/work-orders/{osId}/diagnosis` | Admin, mecânico (envia `DiagnosticoConcluido`) |
| `POST /api/work-orders/{osId}/finish` | Admin, mecânico (envia `ExecucaoFinalizada`) |
| `POST /api/work-orders/{osId}/failure` | Admin, mecânico (envia `ExecucaoFalhou ERRO_EXECUCAO`) |
| `GET /api/catalog/services`, `/parts` e `/{id}` | Admin, mecânico |
| `POST`/`PUT /api/catalog/services`, `/parts`; `PATCH /api/catalog/parts/{id}/stock` | Admin |
| `GET /actuator/health`, `/actuator/health/{liveness,readiness}` | Público (probes) |

Sem token: 401. Perfil sem permissão: 403. Transição inválida ou OS alterada por outra pessoa: 409.

## Qualidade e cobertura

| Indicador | Valor (12/12/2026) | Fonte |
|---|---|---|
| Testes | **179** (unitários, integração no DynamoDB Local e BDD) | [Execuções do CI](https://github.com/lukebria/oficina-fase4-execution-service/actions/workflows/ci.yml) |
| Cenários BDD (Cucumber, em português) | **6**: fluxo feliz, sem estoque, orçamento recusado, falha com devolução das peças, comandos repetidos, compensação sem nada a desfazer | [`src/test/resources/features/`](src/test/resources/features/) |
| Cobertura (SonarCloud, último PR) | **97,7%** (linhas: 99,4%) | [SonarCloud](https://sonarcloud.io/component_measures?id=lukebria_oficina-fase4-execution-service&metric=coverage) |
| Gate de cobertura | JaCoCo **≥ 80%** de linhas no serviço inteiro; abaixo disso o build falha | `pom.xml` |
| Bugs e vulnerabilidades | **0 / 0**, quality gate aprovado (Java, Terraform e Kubernetes analisados) | [Painel do SonarCloud](https://sonarcloud.io/summary/overall?id=lukebria_oficina-fase4-execution-service) |

- O relatório HTML do JaCoCo fica no artefato `jacoco-report` de cada execução do CI.
- Jobs do CI: `build-test`, `static-analysis`, `terraform`, `k8s`, `docker` e `sonarcloud`.
- Os badges no topo passam a mostrar os números de `master` depois da primeira análise da branch.

## Como rodar
```bash
./mvnw verify    # unitários, integração, BDD e gate de cobertura
```
Os testes no DynamoDB Local (adapters, concorrência da reserva e os 6 cenários BDD) usam Testcontainers: rodam quando
o Docker está disponível e são pulados sem ele (o CI sempre roda). Sem Docker, os testes unitários dos adapters com o
SDK simulado mantêm a cobertura acima do gate.

**Local com Docker Compose** (DynamoDB Local + serviço, tabelas e catálogo criados sozinhos, mensageria desligada):
```bash
docker compose up --build
```
Swagger em http://localhost:3001/execution/swagger-ui.html. Token: login no OS Service com o mesmo `JWT_SECRET`.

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
- Credenciais AWS (DynamoDB, SQS): LabRole do nó. Secrets do repositório: `JWT_SECRET` (o mesmo do OS) e
  `NEW_RELIC_LICENSE_KEY`, gravados pelo pipeline num Secret do Kubernetes, sem passar por arquivo.
- Fluxo completo em [`docs/diagramas/06-cicd.mmd`](docs/diagramas/06-cicd.mmd).

## Fluxo de branches
`feat/*` → `homolog` → `master`, sempre por PR. `master` e `homolog` são protegidas.
