package br.com.oficina.executionservice.catalog.adapter;

import br.com.oficina.executionservice.catalog.adapter.in.startup.CatalogSeeder;
import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.shared.config.CatalogProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogSeederTest {
    private final CatalogRepositoryPort catalog = mock(CatalogRepositoryPort.class);

    @Test
    void shouldSeedContractItemsWhenEmpty() {
        when(catalog.isEmpty()).thenReturn(true);

        new CatalogSeeder(catalog, new CatalogProperties(true), Clock.systemUTC()).run(null);

        var saved = ArgumentCaptor.forClass(CatalogItem.class);
        verify(catalog, times(6)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(CatalogItem::getId)
                .contains("svc-troca-oleo", "part-filtro-oleo", "part-pastilha-freio");
    }

    @Test
    void shouldNotSeedWhenCatalogHasItemsOrSeedIsDisabled() {
        when(catalog.isEmpty()).thenReturn(false);
        new CatalogSeeder(catalog, new CatalogProperties(true), Clock.systemUTC()).run(null);
        new CatalogSeeder(catalog, new CatalogProperties(false), Clock.systemUTC()).run(null);

        verify(catalog, never()).save(any());
    }
}
