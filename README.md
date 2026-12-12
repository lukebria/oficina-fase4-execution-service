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
