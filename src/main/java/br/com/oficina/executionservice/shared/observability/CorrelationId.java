package br.com.oficina.executionservice.shared.observability;

import org.slf4j.MDC;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@code correlationId} de uma operação de negócio: nasce na requisição HTTP (cabeçalho {@code X-Correlation-Id} ou
 * gerado), vai no envelope de toda mensagem que ela origina e volta nas respostas. Fica no MDC para aparecer nos
 * logs ECS.
 */
public final class CorrelationId {
    public static final String MDC_KEY = "correlationId";
    public static final String HEADER = "X-Correlation-Id";
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private CorrelationId() {
    }

    public static Optional<String> current() {
        return Optional.ofNullable(MDC.get(MDC_KEY)).filter(CorrelationId::isValid);
    }

    public static String currentOrNew() {
        return current().orElseGet(CorrelationId::newId);
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    /** Aceita só valores curtos e sem caracteres especiais, para não permitir injeção em log vinda do cabeçalho. */
    public static boolean isValid(String value) {
        return value != null && VALID.matcher(value).matches();
    }
}
