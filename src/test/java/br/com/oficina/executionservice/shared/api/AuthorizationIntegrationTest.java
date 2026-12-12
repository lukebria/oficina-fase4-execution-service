package br.com.oficina.executionservice.shared.api;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.shared.security.TestTokens;
import br.com.oficina.executionservice.workorder.application.port.out.WorkOrderRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Regras de acesso do SecurityConfig com tokens no formato do OS Service. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthorizationIntegrationTest {
    @Autowired
    MockMvc mvc;
    @MockitoBean
    CatalogRepositoryPort catalog;
    @MockitoBean
    WorkOrderRepositoryPort workOrders;

    @Test
    void protectedRouteWithoutTokenShouldBeUnauthorized() throws Exception {
        mvc.perform(get("/api/work-orders")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenShouldBeUnauthorized() throws Exception {
        mvc.perform(get("/api/work-orders").header("Authorization", "Bearer nao-e-um-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void attendantShouldNotReachWorkOrders() throws Exception {
        mvc.perform(get("/api/work-orders").header("Authorization", TestTokens.bearer("ATTENDANT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void mechanicShouldPassSecurityOnWorkOrders() throws Exception {
        var status = mvc.perform(get("/api/work-orders").header("Authorization", TestTokens.bearer("MECHANIC")))
                .andReturn().getResponse().getStatus();

        assertThat(status).isNotIn(401, 403);
    }

    @Test
    void mechanicCanReadButNotChangeCatalog() throws Exception {
        var read = mvc.perform(get("/api/catalog/parts").header("Authorization", TestTokens.bearer("MECHANIC")))
                .andReturn().getResponse().getStatus();
        assertThat(read).isNotIn(401, 403);

        mvc.perform(post("/api/catalog/parts").header("Authorization", TestTokens.bearer("MECHANIC")))
                .andExpect(status().isForbidden());
    }

    @Test
    void swaggerShouldBePublic() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }
}
