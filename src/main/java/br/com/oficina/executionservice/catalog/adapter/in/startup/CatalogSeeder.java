package br.com.oficina.executionservice.catalog.adapter.in.startup;

import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.shared.config.CatalogProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

/**
 * Catálogo inicial para a demonstração (o mesmo do monolito da Fase 3), só quando a tabela está vazia. Os ids são os
 * mesmos dos exemplos de contrato ({@code part-filtro-oleo} etc.).
 */
@Component
@Order(2)
public class CatalogSeeder implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(CatalogSeeder.class);

    private final CatalogRepositoryPort catalog;
    private final CatalogProperties properties;
    private final Clock clock;

    public CatalogSeeder(CatalogRepositoryPort catalog, CatalogProperties properties, Clock clock) {
        this.catalog = catalog;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.seedEnabled() || !catalog.isEmpty()) {
            return;
        }
        var now = clock.instant();
        var items = List.of(
                CatalogItem.newService("svc-troca-oleo", "Troca de óleo", "Troca de óleo do motor", new BigDecimal("180.00"), 60, now),
                CatalogItem.newService("svc-alinhamento", "Alinhamento", "Alinhamento de direção", new BigDecimal("120.00"), 45, now),
                CatalogItem.newService("svc-diagnostico-eletronico", "Diagnóstico eletrônico", "Leitura e diagnóstico via scanner",
                        new BigDecimal("150.00"), 50, now),
                CatalogItem.newPart("part-filtro-oleo", "Filtro de óleo", null, new BigDecimal("45.90"), "FILTRO-OLEO-001", 25, 5, now),
                CatalogItem.newPart("part-oleo-5w30", "Óleo 5W30", null, new BigDecimal("39.90"), "OLEO-5W30-001", 80, 12, now),
                CatalogItem.newPart("part-pastilha-freio", "Pastilha de freio", null, new BigDecimal("180.00"), "PASTILHA-FREIO-001",
                        10, 3, now));
        items.forEach(catalog::save);
        LOG.info("Catálogo inicial cadastrado: {} itens", items.size());
    }
}
