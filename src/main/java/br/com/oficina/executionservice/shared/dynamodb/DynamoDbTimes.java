package br.com.oficina.executionservice.shared.dynamodb;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Datas gravadas como texto de tamanho fixo (sempre 9 casas de nanossegundos), para que a ordem alfabética seja a
 * ordem cronológica nas chaves de ordenação. {@code Instant.toString()} omite zeros e quebraria essa ordem.
 */
public final class DynamoDbTimes {
    private static final DateTimeFormatter SORTABLE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS'Z'").withZone(ZoneOffset.UTC);

    private DynamoDbTimes() {
    }

    public static String sortable(Instant instant) {
        return SORTABLE_FORMAT.format(instant);
    }

    public static Instant parse(String value) {
        return value == null ? null : Instant.parse(value);
    }

    /** Atributo de TTL do DynamoDB: segundos desde a época. */
    public static long epochSeconds(Instant instant) {
        return instant.getEpochSecond();
    }
}
