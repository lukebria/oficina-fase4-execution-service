package br.com.oficina.executionservice.catalog.adapter;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.application.port.out.StockConflictException;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.security.TestTokens;
import br.com.oficina.executionservice.support.DynamoDbLocalTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Catálogo de ponta a ponta no DynamoDB Local: tabela criada pelo app, seed, API e ajuste atômico de estoque. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CatalogDynamoDbIntegrationTest extends DynamoDbLocalTest {
    @Autowired
    CatalogRepositoryPort catalog;
    @Autowired
    MockMvc mvc;

    @Test
    void seedShouldCreateContractExampleItems() {
        assertThat(catalog.findById("part-filtro-oleo")).get()
                .satisfies(part -> {
                    assertThat(part.getType()).isEqualTo(CatalogItemType.PART);
                    assertThat(part.getUnitPrice()).isEqualByComparingTo("45.90");
                    assertThat(part.getSku()).isEqualTo("FILTRO-OLEO-001");
                });
        assertThat(catalog.findByType(CatalogItemType.SERVICE)).extracting(CatalogItem::getId)
                .contains("svc-troca-oleo", "svc-alinhamento", "svc-diagnostico-eletronico");
        assertThat(catalog.isEmpty()).isFalse();
    }

    @Test
    void adjustStockShouldBeConditional() {
        catalog.save(CatalogItem.newPart("part-it-ajuste", "Vela", null, new BigDecimal("30"), "VELA-1", 2, 1, Instant.now()));

        assertThat(catalog.adjustStock("part-it-ajuste", -2).getStock()).isZero();
        assertThatThrownBy(() -> catalog.adjustStock("part-it-ajuste", -1))
                .isInstanceOf(StockConflictException.class);
        assertThat(catalog.adjustStock("part-it-ajuste", 5).getStock()).isEqualTo(5);
        assertThatThrownBy(() -> catalog.adjustStock("svc-troca-oleo", 1))
                .as("serviço não tem estoque").isInstanceOf(StockConflictException.class);
        assertThatThrownBy(() -> catalog.adjustStock("part-inexistente", 1))
                .isInstanceOf(StockConflictException.class);
    }

    @Test
    void concurrentRequestsForTheLastUnitShouldNeverGoNegative() throws Exception {
        catalog.save(CatalogItem.newPart("part-it-ultima", "Correia", null, new BigDecimal("90"), "CORREIA-1", 1, 0, Instant.now()));
        var start = new CountDownLatch(1);
        Callable<Boolean> takeOne = () -> {
            start.await();
            try {
                catalog.adjustStock("part-it-ultima", -1);
                return true;
            } catch (StockConflictException conflict) {
                return false;
            }
        };
        var executor = Executors.newFixedThreadPool(8);
        try {
            var results = new ArrayList<Future<Boolean>>();
            for (var i = 0; i < 8; i++) {
                results.add(executor.submit(takeOne));
            }
            start.countDown();
            var successes = 0;
            for (var result : results) {
                if (result.get(30, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
            assertThat(catalog.findById("part-it-ultima").orElseThrow().getStock()).isZero();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void apiShouldCreatePartAndAdjustStock() throws Exception {
        var admin = TestTokens.bearer("ADMIN");
        mvc.perform(post("/api/catalog/parts").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id":"part-it-api","name":"Amortecedor","unitPrice":350.5,"sku":"amort-1","stock":3,"minStock":1}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("AMORT-1"))
                .andExpect(jsonPath("$.unitPrice").value(350.50));

        mvc.perform(patch("/api/catalog/parts/part-it-api/stock").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"adjustment\":-3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(0))
                .andExpect(jsonPath("$.lowStock").value(true));

        mvc.perform(patch("/api/catalog/parts/part-it-api/stock").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"adjustment\":-1}"))
                .andExpect(status().isUnprocessableContent());

        mvc.perform(get("/api/catalog/parts/part-it-api").header("Authorization", TestTokens.bearer("MECHANIC")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Amortecedor"));
    }
}
