package br.com.oficina.executionservice.messaging.domain;

/** Mensagem recebida que não dá para interpretar (JSON inválido, tipo desconhecido, campos obrigatórios ausentes). */
public class UnreadableMessageException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public UnreadableMessageException(String message) {
        super(message);
    }

    public UnreadableMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
