# Postman do Execution Service

| Arquivo | Conteúdo |
|---|---|
| [`oficina-fase4-execution-service.postman_collection.json`](oficina-fase4-execution-service.postman_collection.json) | Rotas do mecânico e do catálogo (`/execution/...`) e o login no OS Service |
| `execution-service-local.postman_environment.json` | Execution em `localhost:3001`, OS em `localhost:3000` |
| `execution-service-homolog.postman_environment.json` | Load Balancer do Kong + `hostHeader = homolog.oficina-fase4.local` |
| `execution-service-prod.postman_environment.json` | Load Balancer do Kong |

## Uso
1. Importe a collection e o ambiente. Em homolog e prod, troque `<hostname-do-lb-do-kong>` pelo hostname do Kong.
2. Rode **Auth (OS Service) → Login**: o token do OS vale no Execution, porque os dois usam o mesmo `JWT_SECRET`. Para
   as rotas do mecânico, use um usuário `MECHANIC`; para criar ou alterar o catálogo, `ADMIN`.
3. A OS só aparece na fila depois que o orquestrador envia `IniciarDiagnostico`, ou seja, depois de abrir a OS no OS
   Service com a mensageria ligada. **Fila → aguardando diagnóstico** grava o `{{osId}}` da primeira OS.
4. Siga a ordem da pasta: pegar, registrar diagnóstico. Depois do pagamento no Billing, o orquestrador envia
   `ExecutarServico`, e então vêm finalizar ou registrar falha.
