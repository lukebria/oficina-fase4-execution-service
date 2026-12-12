package br.com.oficina.executionservice.catalog.domain;

import br.com.oficina.executionservice.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Item do catálogo: um serviço (mão de obra, com tempo estimado) ou uma peça (com SKU e estoque). Os preços daqui são
 * os que o Execution envia no {@code DiagnosticoConcluido}; o Billing só soma.
 */
public final class CatalogItem {
    private final String id;
    private final CatalogItemType type;
    private final Instant createdAt;
    private String name;
    private String description;
    private BigDecimal unitPrice;
    private Integer estimatedMinutes;
    private String sku;
    private final int stock;
    private int minStock;
    private boolean active;
    private Instant updatedAt;

    @SuppressWarnings("java:S107") // reconstrução a partir do banco: todos os campos do item
    public CatalogItem(String id, CatalogItemType type, String name, String description, BigDecimal unitPrice,
                       Integer estimatedMinutes, String sku, int stock, int minStock, boolean active,
                       Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.type = Objects.requireNonNull(type, "type");
        this.name = name;
        this.description = description;
        this.unitPrice = unitPrice;
        this.estimatedMinutes = estimatedMinutes;
        this.sku = sku;
        this.stock = stock;
        this.minStock = minStock;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static CatalogItem newService(String id, String name, String description, BigDecimal unitPrice,
                                         int estimatedMinutes, Instant now) {
        requireName(name);
        requirePrice(unitPrice);
        requirePositive(estimatedMinutes, "Tempo estimado");
        return new CatalogItem(idOrGenerated(id, CatalogItemType.SERVICE), CatalogItemType.SERVICE, name.trim(),
                description, money(unitPrice), estimatedMinutes, null, 0, 0, true, now, now);
    }

    @SuppressWarnings("java:S107") // os campos de uma peça nova; um objeto intermediário só repetiria a lista
    public static CatalogItem newPart(String id, String name, String description, BigDecimal unitPrice, String sku,
                                      int stock, int minStock, Instant now) {
        requireName(name);
        requirePrice(unitPrice);
        requireSku(sku);
        requireNotNegative(stock, "Estoque");
        requireNotNegative(minStock, "Estoque mínimo");
        return new CatalogItem(idOrGenerated(id, CatalogItemType.PART), CatalogItemType.PART, name.trim(), description,
                money(unitPrice), null, normalizeSku(sku), stock, minStock, true, now, now);
    }

    /** Atualiza os dados descritivos e o preço. O estoque só muda por ajuste atômico no repositório
     * (escrita condicional no DynamoDB), nunca por leitura e regravação. */
    @SuppressWarnings("java:S107") // atualização parcial: cada campo nulo fica como está
    public void update(String name, String description, BigDecimal unitPrice, Integer estimatedMinutes, String sku,
                       Integer minStock, Boolean active, Instant now) {
        if (name != null) {
            requireName(name);
            this.name = name.trim();
        }
        this.description = description;
        if (unitPrice != null) {
            requirePrice(unitPrice);
            this.unitPrice = money(unitPrice);
        }
        if (type == CatalogItemType.SERVICE && estimatedMinutes != null) {
            requirePositive(estimatedMinutes, "Tempo estimado");
            this.estimatedMinutes = estimatedMinutes;
        }
        if (type == CatalogItemType.PART) {
            if (sku != null) {
                requireSku(sku);
                this.sku = normalizeSku(sku);
            }
            if (minStock != null) {
                requireNotNegative(minStock, "Estoque mínimo");
                this.minStock = minStock;
            }
        }
        if (active != null) {
            this.active = active;
        }
        this.updatedAt = now;
    }

    public boolean isPart() {
        return type == CatalogItemType.PART;
    }

    public boolean lowStock() {
        return isPart() && stock <= minStock;
    }

    private static String idOrGenerated(String id, CatalogItemType type) {
        if (id == null || id.isBlank()) {
            return type.getIdPrefix() + UUID.randomUUID().toString().substring(0, 8);
        }
        if (!id.startsWith(type.getIdPrefix()) || !id.matches("[a-z0-9-]{3,60}")) {
            throw invalid("Id deve começar com " + type.getIdPrefix() + " e ter só letras minúsculas, números e hífen");
        }
        return id;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    private static void requireName(String name) {
        if (name == null || name.isBlank()) {
            throw invalid("Nome é obrigatório");
        }
    }

    private static void requirePrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw invalid("Preço deve ser zero ou positivo");
        }
    }

    private static void requireSku(String sku) {
        if (sku == null || sku.isBlank()) {
            throw invalid("SKU é obrigatório para peças");
        }
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) {
            throw invalid(field + " deve ser maior que zero");
        }
    }

    private static void requireNotNegative(int value, String field) {
        if (value < 0) {
            throw invalid(field + " não pode ser negativo");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(message, HttpStatus.BAD_REQUEST);
    }

    public String getId() {
        return id;
    }

    public CatalogItemType getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public Integer getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public String getSku() {
        return sku;
    }

    public int getStock() {
        return stock;
    }

    public int getMinStock() {
        return minStock;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
