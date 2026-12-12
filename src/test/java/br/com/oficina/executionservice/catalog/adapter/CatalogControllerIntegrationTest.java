package br.com.oficina.executionservice.catalog.adapter;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.security.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API do catálogo com o repositório simulado (roda sem Docker); o DynamoDB real fica no CatalogDynamoDbIntegrationTest. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CatalogControllerIntegrationTest {
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final String ADMIN = TestTokens.bearer("ADMIN");

    @Autowired
    MockMvc mvc;
    @MockitoBean
    CatalogRepositoryPort repository;

    private static CatalogItem filter() {
        return CatalogItem.newPart("part-filtro-oleo", "Filtro de óleo", null, new BigDecimal("45.90"), "FILTRO-OLEO-001", 25, 5, NOW);
    }

    private static CatalogItem oilChange() {
        return CatalogItem.newService("svc-troca-oleo", "Troca de óleo", null, new BigDecimal("180"), 60, NOW);
    }

    @Test
    void mechanicShouldListPartsAndServices() throws Exception {
        when(repository.findByType(CatalogItemType.PART)).thenReturn(List.of(filter()));
        when(repository.findByType(CatalogItemType.SERVICE)).thenReturn(List.of(oilChange()));
        var mechanic = TestTokens.bearer("MECHANIC");

        mvc.perform(get("/api/catalog/parts").header("Authorization", mechanic))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("part-filtro-oleo"))
                .andExpect(jsonPath("$[0].stock").value(25))
                .andExpect(jsonPath("$[0].lowStock").value(false));
        mvc.perform(get("/api/catalog/services").header("Authorization", mechanic))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].estimatedMinutes").value(60))
                .andExpect(jsonPath("$[0].stock").doesNotExist());
    }

    @Test
    void getShouldReturn404ForUnknownItem() throws Exception {
        when(repository.findById("svc-nada")).thenReturn(Optional.empty());

        mvc.perform(get("/api/catalog/services/svc-nada").header("Authorization", ADMIN)).andExpect(status().isNotFound());
    }

    @Test
    void adminShouldCreateAndUpdateItems() throws Exception {
        when(repository.findById("svc-polimento")).thenReturn(Optional.empty());
        when(repository.findById("part-filtro-oleo")).thenReturn(Optional.of(filter()));
        when(repository.findById("svc-troca-oleo")).thenReturn(Optional.of(oilChange()));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        mvc.perform(post("/api/catalog/services").header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"svc-polimento\",\"name\":\"Polimento\",\"unitPrice\":250,\"estimatedMinutes\":120}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("SERVICE"));
        mvc.perform(put("/api/catalog/parts/part-filtro-oleo").header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitPrice\":49.9,\"minStock\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowStock").value(true));
        mvc.perform(put("/api/catalog/services/svc-troca-oleo").header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estimatedMinutes\":70}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estimatedMinutes").value(70));
        mvc.perform(get("/api/catalog/parts/part-filtro-oleo").header("Authorization", ADMIN)).andExpect(status().isOk());
    }

    @Test
    void invalidBodyShouldReturn400WithFields() throws Exception {
        mvc.perform(post("/api/catalog/parts").header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"unitPrice\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.name").exists())
                .andExpect(jsonPath("$.details.sku").exists());
    }

    @Test
    void stockAdjustmentShouldReturnUpdatedPart() throws Exception {
        when(repository.findById("part-filtro-oleo")).thenReturn(Optional.of(filter()));
        when(repository.adjustStock("part-filtro-oleo", 10)).thenReturn(
                CatalogItem.newPart("part-filtro-oleo", "Filtro de óleo", null, new BigDecimal("45.90"), "FILTRO-OLEO-001", 35, 5, NOW));

        mvc.perform(patch("/api/catalog/parts/part-filtro-oleo/stock").header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"adjustment\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(35));
    }
}
