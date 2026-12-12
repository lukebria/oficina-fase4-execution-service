package br.com.oficina.executionservice.bdd;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.messaging.application.CommandDispatcher;
import br.com.oficina.executionservice.shared.config.DynamoDbProperties;
import br.com.oficina.executionservice.shared.security.TestTokens;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Entao;
import io.cucumber.java.pt.Quando;
import org.junit.jupiter.api.Assumptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Passos dos cenários. O orquestrador é simulado entregando ao {@link CommandDispatcher} os exemplos de
 * {@code docs/contracts/commands/} (o mesmo caminho de uma mensagem lida da fila); o mecânico usa a API com JWT. As
 * respostas são conferidas no outbox, no DynamoDB Local.
 */
public class ExecutionSteps {
    private static final Path COMMANDS = Path.of("docs", "contracts", "commands");
    private static final String MECHANIC = TestTokens.bearer("MECHANIC");

    @Autowired
    CommandDispatcher dispatcher;
    @Autowired
    CatalogRepositoryPort catalog;
    @Autowired
    MockMvc mvc;
    @Autowired
    DynamoDbClient dynamoDb;
    @Autowired
    DynamoDbProperties properties;
    @Autowired
    JsonMapper json;

    private long osId;
    private UUID sagaId;
    private String lastCommand;
    private CommandDispatcher.Outcome lastOutcome;

    @Before
    public void newOrder() {
        Assumptions.assumeTrue(BddDynamoDb.available(), "Docker indisponível: cenários BDD rodam no CI");
        osId = ThreadLocalRandom.current().nextLong(1_000_000, 9_000_000);
        sagaId = UUID.randomUUID();
    }

    @Dado("que a peça {string} tem {int} unidade(s) em estoque")
    public void partStock(String partId, int stock) {
        catalog.save(CatalogItem.newPart(partId, "Peça " + partId, null, new BigDecimal("45.90"), "SKU-" + partId, stock, 0,
                Instant.now()));
    }

    @Quando("o orquestrador envia {string}")
    public void orchestratorSends(String type) throws IOException {
        lastCommand = command(type);
        lastOutcome = dispatcher.dispatch(lastCommand).outcome();
    }

    @Quando("o mesmo comando chega de novo")
    public void sameCommandAgain() {
        lastOutcome = dispatcher.dispatch(lastCommand).outcome();
    }

    @Entao("o comando é descartado como repetido")
    public void commandDiscarded() {
        assertThat(lastOutcome).isEqualTo(CommandDispatcher.Outcome.DUPLICATE);
    }

    @Quando("o mecânico pega a OS para diagnóstico")
    public void mechanicStarts() throws Exception {
        mvc.perform(post("/api/work-orders/{id}/diagnosis/start", osId).header("Authorization", MECHANIC))
                .andExpect(status().isOk());
    }

    @Quando("o mecânico registra o diagnóstico {string} com os itens:")
    public void mechanicDiagnoses(String diagnosis, DataTable table) throws Exception {
        var items = new ArrayList<Map<String, Object>>();
        for (var row : table.asMaps()) {
            items.add(Map.of("referenceId", row.get("item"), "quantity", Integer.parseInt(row.get("quantidade"))));
        }
        var body = json.writeValueAsString(Map.of("diagnosis", diagnosis, "items", items));
        mvc.perform(post("/api/work-orders/{id}/diagnosis", osId).header("Authorization", MECHANIC)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    @Quando("o mecânico finaliza a execução")
    public void mechanicFinishes() throws Exception {
        mvc.perform(post("/api/work-orders/{id}/finish", osId).header("Authorization", MECHANIC)).andExpect(status().isOk());
    }

    @Quando("o mecânico registra a falha {string}")
    public void mechanicFails(String detail) throws Exception {
        mvc.perform(post("/api/work-orders/{id}/failure", osId).header("Authorization", MECHANIC)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("detail", detail))))
                .andExpect(status().isOk());
    }

    @Entao("a OS no Execution está {string}")
    public void orderStatus(String expected) throws Exception {
        var response = mvc.perform(get("/api/work-orders/{id}", osId).header("Authorization", MECHANIC))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(response).get("status").asString()).isEqualTo(expected);
    }

    @Entao("o estoque da peça {string} é {int}")
    public void stockIs(String partId, int expected) {
        assertThat(catalog.findById(partId).orElseThrow().getStock()).isEqualTo(expected);
    }

    @Entao("as respostas enviadas ao orquestrador foram {string}")
    public void repliesWere(String expected) {
        var types = replies().stream().map(reply -> reply.get("type").asString()).toList();
        assertThat(types).containsExactlyElementsOf(List.of(expected.split(",\\s*")));
    }

    @Entao("nenhuma resposta foi enviada ao orquestrador")
    public void noReplies() {
        assertThat(replies()).isEmpty();
    }

    @E("a última resposta tem o motivo {string} citando {string}")
    public void lastReplyReason(String reason, String text) {
        var payload = replies().getLast().get("payload");
        assertThat(payload.get("reason").asString()).isEqualTo(reason);
        assertThat(payload.get("detail").asString()).contains(text);
    }

    @E("a resposta {string} traz o item {string} a {string}")
    public void replyItemPrice(String type, String item, String price) {
        var reply = replies().stream().filter(r -> type.equals(r.get("type").asString())).findFirst().orElseThrow();
        var found = new ArrayList<JsonNode>();
        reply.get("payload").get("items").forEach(node -> {
            if (item.equals(node.get("referenceId").asString())) {
                found.add(node);
            }
        });
        assertThat(found).singleElement().satisfies(node -> assertThat(node.get("unitPrice").decimalValue())
                .isEqualByComparingTo(price));
    }

    private String command(String type) throws IOException {
        var envelope = (ObjectNode) json.readTree(Files.readString(COMMANDS.resolve(type + ".json")));
        envelope.put("messageId", UUID.randomUUID().toString());
        envelope.put("sagaId", sagaId.toString());
        ((ObjectNode) envelope.get("payload")).put("osId", osId);
        return json.writeValueAsString(envelope);
    }

    /** Respostas desta saga no outbox, em ordem de gravação. */
    private List<JsonNode> replies() {
        var items = dynamoDb.scan(ScanRequest.builder()
                .tableName(properties.tableName("outbox"))
                .filterExpression("groupId = :saga")
                .expressionAttributeValues(Map.of(":saga", AttributeValue.fromS(sagaId.toString())))
                .build()).items();
        return items.stream()
                .sorted(Comparator.comparing(item -> item.get("createdAt").s()))
                .map(item -> json.readTree(item.get("body").s()))
                .toList();
    }
}
