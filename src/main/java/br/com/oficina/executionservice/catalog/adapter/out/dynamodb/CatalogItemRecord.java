package br.com.oficina.executionservice.catalog.adapter.out.dynamodb;

import br.com.oficina.executionservice.catalog.domain.CatalogItem;
import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

import java.math.BigDecimal;
import java.time.Instant;

/** Item da tabela {@code <prefixo>-catalog} (chave: {@code id}). Bean mutável exigido pelo Enhanced Client. */
@DynamoDbBean
public class CatalogItemRecord {
    private String id;
    private String type;
    private String name;
    private String description;
    private BigDecimal unitPrice;
    private Integer estimatedMinutes;
    private String sku;
    private Integer stock;
    private Integer minStock;
    private Boolean active;
    private Instant createdAt;
    private Instant updatedAt;

    static CatalogItemRecord from(CatalogItem item) {
        var r = new CatalogItemRecord();
        r.id = item.getId();
        r.type = item.getType().name();
        r.name = item.getName();
        r.description = item.getDescription();
        r.unitPrice = item.getUnitPrice();
        r.estimatedMinutes = item.getEstimatedMinutes();
        r.sku = item.getSku();
        if (item.isPart()) {
            r.stock = item.getStock();
            r.minStock = item.getMinStock();
        }
        r.active = item.isActive();
        r.createdAt = item.getCreatedAt();
        r.updatedAt = item.getUpdatedAt();
        return r;
    }

    CatalogItem toDomain() {
        return new CatalogItem(id, CatalogItemType.valueOf(type), name, description, unitPrice, estimatedMinutes, sku,
                stock == null ? 0 : stock, minStock == null ? 0 : minStock, Boolean.TRUE.equals(active), createdAt,
                updatedAt);
    }

    @DynamoDbPartitionKey
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public Integer getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public void setEstimatedMinutes(Integer estimatedMinutes) {
        this.estimatedMinutes = estimatedMinutes;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public Integer getStock() {
        return stock;
    }

    public void setStock(Integer stock) {
        this.stock = stock;
    }

    public Integer getMinStock() {
        return minStock;
    }

    public void setMinStock(Integer minStock) {
        this.minStock = minStock;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
