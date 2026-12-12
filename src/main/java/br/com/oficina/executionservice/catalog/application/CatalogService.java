package br.com.oficina.executionservice.catalog.application;

import br.com.oficina.executionservice.catalog.application.port.in.CatalogUseCase;
import br.com.oficina.executionservice.catalog.application.port.out.CatalogRepositoryPort;
import br.com.oficina.executionservice.catalog.application.port.out.StockConflictException;
import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class CatalogService implements CatalogUseCase {
    private final CatalogRepositoryPort catalog;
    private final Clock clock;

    public CatalogService(CatalogRepositoryPort catalog, Clock clock) {
        this.catalog = catalog;
        this.clock = clock;
    }

    @Override
    public List<CatalogItem> list(CatalogItemType type) {
        return catalog.findByType(type).stream().sorted(Comparator.comparing(CatalogItem::getName)).toList();
    }

    @Override
    public CatalogItem get(CatalogItemType type, String id) {
        return catalog.findById(id)
                .filter(item -> item.getType() == type)
                .orElseThrow(() -> new BusinessException("Item não encontrado no catálogo: " + id, HttpStatus.NOT_FOUND));
    }

    @Override
    public CatalogItem createService(NewService command) {
        var item = CatalogItem.newService(command.id(), command.name(), command.description(), command.unitPrice(),
                command.estimatedMinutes(), clock.instant());
        return create(item);
    }

    @Override
    public CatalogItem createPart(NewPart command) {
        var item = CatalogItem.newPart(command.id(), command.name(), command.description(), command.unitPrice(),
                command.sku(), command.stock(), command.minStock(), clock.instant());
        return create(item);
    }

    @Override
    public CatalogItem update(CatalogItemType type, String id, Changes changes) {
        var item = get(type, id);
        item.update(changes.name(), changes.description(), changes.unitPrice(), changes.estimatedMinutes(),
                changes.sku(), changes.minStock(), changes.active(), clock.instant());
        return catalog.save(item);
    }

    @Override
    public CatalogItem adjustStock(String partId, int adjustment) {
        get(CatalogItemType.PART, partId);
        if (adjustment == 0) {
            throw new BusinessException("O ajuste de estoque não pode ser zero", HttpStatus.BAD_REQUEST);
        }
        try {
            return catalog.adjustStock(partId, adjustment);
        } catch (StockConflictException conflict) {
            throw new BusinessException("Estoque insuficiente para o ajuste", HttpStatus.UNPROCESSABLE_CONTENT,
                    Map.of("partId", partId, "adjustment", adjustment));
        }
    }

    private CatalogItem create(CatalogItem item) {
        if (catalog.findById(item.getId()).isPresent()) {
            throw new BusinessException("Já existe um item com o id " + item.getId(), HttpStatus.CONFLICT);
        }
        return catalog.save(item);
    }
}
