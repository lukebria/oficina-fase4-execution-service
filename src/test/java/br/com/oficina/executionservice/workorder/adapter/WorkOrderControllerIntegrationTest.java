package br.com.oficina.executionservice.workorder.adapter;

import br.com.oficina.executionservice.shared.exception.BusinessException;
import br.com.oficina.executionservice.shared.security.TestTokens;
import br.com.oficina.executionservice.workorder.application.port.in.WorkOrderUseCase;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.diagnosed;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.executing;
import static br.com.oficina.executionservice.workorder.WorkOrderFixtures.received;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API do mecânico com o caso de uso simulado: rotas, validação, usuário do token e códigos HTTP. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkOrderControllerIntegrationTest {
    private static final String MECHANIC = TestTokens.bearer("MECHANIC");

    @Autowired
    MockMvc mvc;
    @MockitoBean
    WorkOrderUseCase workOrders;

    @Test
    void queueShouldListWaitingOrders() throws Exception {
        when(workOrders.list(null)).thenReturn(List.of(received(42)));

        mvc.perform(get("/api/work-orders").header("Authorization", MECHANIC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].osId").value(42))
                .andExpect(jsonPath("$[0].status").value("AGUARDANDO_DIAGNOSTICO"))
                .andExpect(jsonPath("$[0].vehicle.plate").value("ABC1D23"));
    }

    @Test
    void queueShouldFilterByStatusAndRejectInvalidStatus() throws Exception {
        when(workOrders.list(WorkOrderStatus.EM_EXECUCAO)).thenReturn(List.of(executing(7)));

        mvc.perform(get("/api/work-orders?status=EM_EXECUCAO").header("Authorization", MECHANIC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reservedParts[0].partId").value("part-filtro-oleo"));
        mvc.perform(get("/api/work-orders?status=QUALQUER").header("Authorization", MECHANIC))
                .andExpect(status().isBadRequest());
    }

    @Test
    void detailShouldShowItemsTotalAndHistory() throws Exception {
        when(workOrders.get(42L)).thenReturn(diagnosed(42));

        mvc.perform(get("/api/work-orders/42").header("Authorization", MECHANIC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.total").value(431.40))
                .andExpect(jsonPath("$.history.length()").value(3));
    }

    @Test
    void actionsShouldUseTheTokenUser() throws Exception {
        when(workOrders.startDiagnosis(42L, "mechanic@oficina.com")).thenReturn(received(42));
        when(workOrders.concludeDiagnosis(eq(42L), eq("Troca de óleo"), any(), eq("mechanic@oficina.com"))).thenReturn(diagnosed(42));
        when(workOrders.finish(42L, "mechanic@oficina.com")).thenReturn(executing(42));
        when(workOrders.fail(42L, "Elevador quebrou", "mechanic@oficina.com")).thenReturn(executing(42));

        mvc.perform(post("/api/work-orders/42/diagnosis/start").header("Authorization", MECHANIC)).andExpect(status().isOk());
        mvc.perform(post("/api/work-orders/42/diagnosis").header("Authorization", MECHANIC).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diagnosis\":\"Troca de óleo\",\"items\":[{\"referenceId\":\"svc-troca-oleo\",\"quantity\":1}]}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/work-orders/42/finish").header("Authorization", MECHANIC)).andExpect(status().isOk());
        mvc.perform(post("/api/work-orders/42/failure").header("Authorization", MECHANIC).contentType(MediaType.APPLICATION_JSON)
                .content("{\"detail\":\"Elevador quebrou\"}")).andExpect(status().isOk());

        verify(workOrders).concludeDiagnosis(eq(42L), eq("Troca de óleo"),
                eq(List.of(new WorkOrderUseCase.DiagnosedItem("svc-troca-oleo", 1))), eq("mechanic@oficina.com"));
    }

    @Test
    void invalidBodiesAndConflictsShouldMapToHttpCodes() throws Exception {
        mvc.perform(post("/api/work-orders/42/diagnosis").header("Authorization", MECHANIC).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"diagnosis\":\"\",\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.diagnosis").exists())
                .andExpect(jsonPath("$.details.items").exists());
        mvc.perform(post("/api/work-orders/42/failure").header("Authorization", MECHANIC).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());

        when(workOrders.finish(42L, "mechanic@oficina.com"))
                .thenThrow(new BusinessException("Não é possível finalizar com a OS em DIAGNOSTICADA", HttpStatus.CONFLICT));
        mvc.perform(post("/api/work-orders/42/finish").header("Authorization", MECHANIC))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível finalizar com a OS em DIAGNOSTICADA"));
    }
}
