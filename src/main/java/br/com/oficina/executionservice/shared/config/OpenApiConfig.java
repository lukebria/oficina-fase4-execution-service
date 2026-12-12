package br.com.oficina.executionservice.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger do Execution Service ({@code /execution/swagger-ui.html}). O server é calculado pelo springdoc a partir da
 * requisição, então funciona tanto local quanto atrás do Kong (o context path já entra na URL).
 */
@Configuration
public class OpenApiConfig {
    static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI executionServiceOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Execution Service - Oficina (Tech Challenge Fase 4)")
                        .version("1.0.0")
                        .description("Fila do mecânico, diagnóstico, catálogo de serviços e peças, estoque e execução. "
                                + "Participa da Saga orquestrada pelo OS Service por SQS FIFO. Autenticação: JWT emitido "
                                + "pelo login do OS Service (POST /os/api/auth/login), no botão Authorize."))
                .addSecurityItem(new SecurityRequirement().addList(BEARER))
                .components(new Components()
                        .addSecuritySchemes(BEARER, new SecurityScheme()
                                .name(BEARER)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
