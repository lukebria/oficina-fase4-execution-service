# language: pt
Funcionalidade: Execução da OS no Execution Service
  O Execution recebe os comandos do orquestrador (OS Service), o mecânico trabalha pela API, e cada passo responde à saga.

  Cenário: Fluxo feliz do diagnóstico à finalização
    Dado que a peça "part-bdd-filtro" tem 5 unidades em estoque
    Quando o orquestrador envia "IniciarDiagnostico"
    Então a OS no Execution está "AGUARDANDO_DIAGNOSTICO"
    E nenhuma resposta foi enviada ao orquestrador
    Quando o mecânico pega a OS para diagnóstico
    E o mecânico registra o diagnóstico "Troca de óleo e filtro" com os itens:
      | item            | quantidade |
      | svc-troca-oleo  | 1          |
      | part-bdd-filtro | 2          |
    Então a OS no Execution está "DIAGNOSTICADA"
    E a resposta "DiagnosticoConcluido" traz o item "svc-troca-oleo" a "180.00"
    Quando o orquestrador envia "ExecutarServico"
    Então a OS no Execution está "EM_EXECUCAO"
    E o estoque da peça "part-bdd-filtro" é 3
    Quando o mecânico finaliza a execução
    Então a OS no Execution está "FINALIZADA"
    E as respostas enviadas ao orquestrador foram "DiagnosticoIniciado, DiagnosticoConcluido, ExecucaoIniciada, ExecucaoFinalizada"

  Cenário: Peça sem estoque recusa a execução sem reservar nada
    Dado que a peça "part-bdd-correia" tem 1 unidade em estoque
    E que a peça "part-bdd-vela" tem 10 unidades em estoque
    Quando o orquestrador envia "IniciarDiagnostico"
    E o mecânico pega a OS para diagnóstico
    E o mecânico registra o diagnóstico "Troca de correia e velas" com os itens:
      | item             | quantidade |
      | part-bdd-correia | 2          |
      | part-bdd-vela    | 4          |
    E o orquestrador envia "ExecutarServico"
    Então a OS no Execution está "DIAGNOSTICADA"
    E o estoque da peça "part-bdd-correia" é 1
    E o estoque da peça "part-bdd-vela" é 10
    E as respostas enviadas ao orquestrador foram "DiagnosticoIniciado, DiagnosticoConcluido, ExecucaoFalhou"
    E a última resposta tem o motivo "SEM_ESTOQUE" citando "part-bdd-correia: 1 em estoque, precisa de 2"
