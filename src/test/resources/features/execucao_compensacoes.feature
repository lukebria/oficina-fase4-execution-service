# language: pt
Funcionalidade: Compensações e mensagens repetidas no Execution Service
  As compensações são idempotentes por OS e sempre confirmadas, e um comando repetido não tem efeito duplicado.

  Cenário: Orçamento recusado cancela o diagnóstico
    Quando o orquestrador envia "IniciarDiagnostico"
    E o mecânico pega a OS para diagnóstico
    E o mecânico registra o diagnóstico "Alinhamento" com os itens:
      | item            | quantidade |
      | svc-alinhamento | 1          |
    E o orquestrador envia "CancelarDiagnostico"
    Então a OS no Execution está "CANCELADA"
    E as respostas enviadas ao orquestrador foram "DiagnosticoIniciado, DiagnosticoConcluido, DiagnosticoCancelado"

  Cenário: Falha na execução devolve as peças na compensação
    Dado que a peça "part-bdd-pastilha" tem 6 unidades em estoque
    Quando o orquestrador envia "IniciarDiagnostico"
    E o mecânico pega a OS para diagnóstico
    E o mecânico registra o diagnóstico "Troca de pastilhas" com os itens:
      | item              | quantidade |
      | part-bdd-pastilha | 4          |
    E o orquestrador envia "ExecutarServico"
    Então o estoque da peça "part-bdd-pastilha" é 2
    Quando o mecânico registra a falha "Disco empenado, precisa de outra peça"
    Então a OS no Execution está "FALHOU"
    Quando o orquestrador envia "LiberarReserva"
    Então a OS no Execution está "CANCELADA"
    E o estoque da peça "part-bdd-pastilha" é 6
    E as respostas enviadas ao orquestrador foram "DiagnosticoIniciado, DiagnosticoConcluido, ExecucaoIniciada, ExecucaoFalhou, ReservaLiberada"

  Cenário: Comandos repetidos não reservam nem devolvem peças duas vezes
    Dado que a peça "part-bdd-filtro-ar" tem 3 unidades em estoque
    Quando o orquestrador envia "IniciarDiagnostico"
    E o mecânico pega a OS para diagnóstico
    E o mecânico registra o diagnóstico "Filtro de ar" com os itens:
      | item               | quantidade |
      | part-bdd-filtro-ar | 2          |
    E o orquestrador envia "ExecutarServico"
    E o mesmo comando chega de novo
    Então o comando é descartado como repetido
    E o estoque da peça "part-bdd-filtro-ar" é 1
    Quando o orquestrador envia "LiberarReserva"
    E o mesmo comando chega de novo
    Então o comando é descartado como repetido
    E o estoque da peça "part-bdd-filtro-ar" é 3
    E as respostas enviadas ao orquestrador foram "DiagnosticoIniciado, DiagnosticoConcluido, ExecucaoIniciada, ReservaLiberada"

  Cenário: Compensação sem nada a desfazer confirma assim mesmo
    Quando o orquestrador envia "CancelarDiagnostico"
    E o orquestrador envia "LiberarReserva"
    Então as respostas enviadas ao orquestrador foram "DiagnosticoCancelado, ReservaLiberada"
