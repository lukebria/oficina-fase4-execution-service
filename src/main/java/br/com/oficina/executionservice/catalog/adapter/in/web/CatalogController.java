package br.com.oficina.executionservice.catalog.adapter.in.web;

import br.com.oficina.executionservice.catalog.application.port.in.CatalogUseCase;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Catálogo", description = "Serviços e peças com preço e estoque. Leitura: admin e mecânico; escrita: admin")
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {
    private final CatalogUseCase catalog;

    public CatalogController(CatalogUseCase catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/services")
    @Operation(summary = "Lista os serviços")
    public List<CatalogItemResponseDto> listServices() {
        return catalog.list(CatalogItemType.SERVICE).stream().map(CatalogItemResponseDto::from).toList();
    }

    @GetMapping("/services/{id}")
    public CatalogItemResponseDto getService(@PathVariable String id) {
        return CatalogItemResponseDto.from(catalog.get(CatalogItemType.SERVICE, id));
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogItemResponseDto createService(@RequestBody @Valid CatalogRequestDtos.NewServiceDto request) {
        return CatalogItemResponseDto.from(catalog.createService(request.toCommand()));
    }

    @PutMapping("/services/{id}")
    public CatalogItemResponseDto updateService(@PathVariable String id, @RequestBody @Valid CatalogRequestDtos.UpdateDto request) {
        return CatalogItemResponseDto.from(catalog.update(CatalogItemType.SERVICE, id, request.toChanges()));
    }

    @GetMapping("/parts")
    @Operation(summary = "Lista as peças com estoque (lowStock = no mínimo ou abaixo)")
    public List<CatalogItemResponseDto> listParts() {
        return catalog.list(CatalogItemType.PART).stream().map(CatalogItemResponseDto::from).toList();
    }

    @GetMapping("/parts/{id}")
    public CatalogItemResponseDto getPart(@PathVariable String id) {
        return CatalogItemResponseDto.from(catalog.get(CatalogItemType.PART, id));
    }

    @PostMapping("/parts")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogItemResponseDto createPart(@RequestBody @Valid CatalogRequestDtos.NewPartDto request) {
        return CatalogItemResponseDto.from(catalog.createPart(request.toCommand()));
    }

    @PutMapping("/parts/{id}")
    public CatalogItemResponseDto updatePart(@PathVariable String id, @RequestBody @Valid CatalogRequestDtos.UpdateDto request) {
        return CatalogItemResponseDto.from(catalog.update(CatalogItemType.PART, id, request.toChanges()));
    }

    @PatchMapping("/parts/{id}/stock")
    @Operation(summary = "Ajusta o estoque (positivo repõe, negativo dá baixa); atômico, nunca fica negativo")
    public CatalogItemResponseDto adjustStock(@PathVariable String id,
                                              @RequestBody @Valid CatalogRequestDtos.StockAdjustmentDto request) {
        return CatalogItemResponseDto.from(catalog.adjustStock(id, request.adjustment()));
    }
}
