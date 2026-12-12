package br.com.oficina.executionservice.messaging.application;

import br.com.oficina.executionservice.messaging.application.port.in.CommandHandler;
import br.com.oficina.executionservice.messaging.domain.MessageMetadata;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Handler provisório do passo 3 (plano 06): registra o comando e não responde. O fluxo da OS (diagnóstico, reserva,
 * execução e compensações) chega no passo 4 e substitui este handler.
 */
@Component
class LoggingCommandHandler implements CommandHandler {
    private static final Logger LOG = LoggerFactory.getLogger(LoggingCommandHandler.class);

    @Override
    public void handle(MessageMetadata metadata, CommandPayload command, UnitOfWork unitOfWork) {
        LOG.info("Comando {} recebido para a OS {} (sagaId={}); fluxo da OS entra no passo 4", metadata.type(),
                command.osId(), metadata.sagaId());
    }
}
