package br.com.oficina.executionservice.shared.config;

import br.com.oficina.executionservice.shared.security.JwtAuthenticationFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Regras de acesso do Execution. Quem chama é o mecânico ou o admin, com o JWT emitido pelo login do OS Service;
 * o resto do fluxo chega por mensagem (fila de comandos), sem HTTP.
 */
@Configuration
@EnableConfigurationProperties({JwtProperties.class, AppCorsProperties.class})
public class SecurityConfig {
    private static final String ADMIN = "ADMIN";
    private static final String MECHANIC = "MECHANIC";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        http
                // CSRF desligado de propósito (regra java:S4502 revisada): API stateless, autenticada só pelo cabeçalho
                // "Authorization: Bearer", nunca por cookie. Sem credencial que o navegador envie sozinho, não existe o
                // vetor de CSRF que o token protegeria.
                .csrf(csrf -> csrf.disable()) // NOSONAR
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Sem token (ou token inválido) = 401; token válido sem o perfil exigido = 403
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
                        // Probes do Kubernetes: só expõem UP/DOWN
                        .requestMatchers("/api/health", "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()

                        // Fila do mecânico, diagnóstico e execução
                        .requestMatchers("/api/work-orders", "/api/work-orders/**").hasAnyRole(ADMIN, MECHANIC)

                        // Catálogo e estoque: o mecânico consulta (para montar o diagnóstico), só o admin altera
                        .requestMatchers(HttpMethod.GET, "/api/catalog/**").hasAnyRole(ADMIN, MECHANIC)
                        .requestMatchers("/api/catalog/**").hasRole(ADMIN)

                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /** Sem login local: impede o Spring de criar o usuário em memória com senha gerada. */
    @Bean
    UserDetailsService noLocalUsers() {
        return username -> {
            throw new UsernameNotFoundException("O Execution não tem usuários locais; use o JWT do OS Service");
        };
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppCorsProperties properties) {
        var configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(
                Arrays.stream(properties.allowedOrigins().split(","))
                        .map(String::trim)
                        .toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id"));
        configuration.setAllowCredentials(true);

        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
