package br.com.oficina.executionservice.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Segredo do JWT de admin, atendente e mecânico emitido pelo OS Service (mesmo {@code JWT_SECRET} nos 3 serviços). */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret) {}
