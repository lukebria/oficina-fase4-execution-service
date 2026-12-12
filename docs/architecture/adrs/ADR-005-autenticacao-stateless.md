# ADR-005 — Autenticação stateless com o JWT do OS Service

| | |
|---|---|
| **Status** | Aceito (plano 06, passo 1) |
| **Data** | 2026-12-12 |

## Contexto

Quem usa a API do Execution é o mecânico ou o admin. O login e o cadastro de usuários pertencem ao OS Service, que
emite um JWT HS256 com os claims `sub`, `email` e `role`. Duplicar usuários no Execution criaria dois cadastros para
manter em sincronia.

## Decisão

- O Execution **valida o JWT do OS** com o mesmo `JWT_SECRET` (assinatura e expiração) e **confia no claim `role`**,
  sem banco de usuários (stateless).
- Acesso: `ADMIN` e `MECHANIC` na fila e nas ações da OS; o mecânico **lê** o catálogo e só o admin **altera**.
- **Qualquer mecânico age em qualquer OS** (plano 06.4, resposta 1b). O histórico da OS registra quem fez cada ação
  (e-mail do token).
- Sem token ou com token inválido: **401**; token válido sem o perfil exigido: **403**.
- Sem usuário em memória: um `UserDetailsService` vazio impede o Spring de criar o usuário padrão com senha gerada.

## Alternativas consideradas

- **Consultar o OS a cada requisição** para validar o usuário: acoplamento síncrono e um ponto de falha a mais.
- **Só o mecânico que pegou a OS conclui** (resposta 1a): mais rastreável, mas foi preterido pela simplicidade e porque
  o histórico já mostra quem fez.

## Consequências

- Um usuário desativado no OS continua com acesso ao Execution até o token expirar (`JWT_EXPIRES_IN_MINUTES`).
- Trocar o `JWT_SECRET` exige atualizar os 3 serviços juntos.
