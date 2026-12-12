package br.com.oficina.executionservice.messaging;

import br.com.oficina.executionservice.messaging.domain.MessageCatalog;
import br.com.oficina.executionservice.messaging.domain.contract.CommandPayload;
import br.com.oficina.executionservice.messaging.domain.contract.ReplyPayload;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * As mensagens que o Execution recebe e envia casam exatamente com os exemplos de {@code docs/contracts/} (cópia do
 * catálogo v1 do OS Service, ADR-004): desserializam sem campo desconhecido e têm os mesmos campos que o record gera.
 * Se o OS mudar um exemplo, a cópia aqui precisa mudar junto, e este teste mostra onde.
 */
class MessageContractsTest {
    private static final Path CONTRACTS = Path.of("docs", "contracts");
    private static final JsonMapper STRICT = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    static Stream<Arguments> catalog() {
        return Stream.of(
                folder("commands", CommandPayload.class),
                folder("replies", ReplyPayload.class)
        ).flatMap(s -> s);
    }

    private static Stream<Arguments> folder(String folder, Class<?> sealedType) {
        return Stream.of(sealedType.getPermittedSubclasses()).map(type -> Arguments.of(folder, type));
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("catalog")
    void exampleShouldMatchRecord(String folder, Class<?> type) throws IOException {
        var file = CONTRACTS.resolve(folder).resolve(type.getSimpleName() + ".json");
        assertThat(file).exists();

        JsonNode envelope = STRICT.readTree(Files.readString(file));
        assertThat(envelope.get("type").asString()).isEqualTo(type.getSimpleName());
        assertThat(envelope.get("version").asInt()).isEqualTo(MessageCatalog.CONTRACT_VERSION);
        assertThat(fieldNames(envelope)).containsExactlyInAnyOrder("messageId", "type", "version", "sagaId",
                "correlationId", "occurredAt", "source", "payload");

        var payload = STRICT.treeToValue(envelope.get("payload"), type);
        JsonNode roundTrip = STRICT.valueToTree(payload);
        assertThat(fieldNames(roundTrip)).isEqualTo(fieldNames(envelope.get("payload")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("catalog")
    void catalogShouldKnowEveryCommand(String folder, Class<?> type) {
        if ("commands".equals(folder)) {
            assertThat(MessageCatalog.commandClass(type.getSimpleName())).contains(type.asSubclass(CommandPayload.class));
        }
    }

    private static Set<String> fieldNames(JsonNode node) {
        var names = new HashSet<String>();
        node.propertyNames().forEach(names::add);
        return names;
    }
}
