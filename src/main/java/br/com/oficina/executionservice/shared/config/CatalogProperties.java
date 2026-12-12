package br.com.oficina.executionservice.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param seedEnabled cadastra os serviços e peças iniciais quando o catálogo está vazio (demonstração) */
@ConfigurationProperties(prefix = "app.catalog")
public record CatalogProperties(boolean seedEnabled) {}
