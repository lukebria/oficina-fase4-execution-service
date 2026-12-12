package br.com.oficina.executionservice.workorder.adapter.out.dynamodb;

import br.com.oficina.executionservice.catalog.domain.CatalogItemType;
import br.com.oficina.executionservice.shared.dynamodb.DynamoDbTimes;
import br.com.oficina.executionservice.workorder.domain.HistoryEntry;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;
import br.com.oficina.executionservice.workorder.domain.Vehicle;
import br.com.oficina.executionservice.workorder.domain.WorkOrder;
import br.com.oficina.executionservice.workorder.domain.WorkOrderItem;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Item da tabela {@code <prefixo>-work-orders} (chave {@code osId}). Itens, reserva e histórico ficam no próprio item,
 * como listas de mapas. O índice {@code status-updatedAt} é a fila do mecânico.
 */
@DynamoDbBean
public class WorkOrderRecord {
    static final String STATUS_INDEX = "status-updatedAt";

    private Long osId;
    private String osCode;
    private String sagaId;
    private String correlationId;
    private String plate;
    private String brand;
    private String model;
    private Integer year;
    private String customerNotes;
    private String status;
    private String mechanic;
    private String diagnosis;
    private List<ItemRecord> items = new ArrayList<>();
    private List<PartRecord> reservedParts = new ArrayList<>();
    private Boolean reservationReleased;
    private String executionStartedAt;
    private List<HistoryRecord> history = new ArrayList<>();
    private String createdAt;
    private String updatedAt;
    private Long version;

    static WorkOrderRecord from(WorkOrder order, long version) {
        var r = new WorkOrderRecord();
        r.osId = order.getOsId();
        r.osCode = order.getOsCode();
        if (order.getSagaId() != null) {
            r.sagaId = order.getSagaId().toString();
        }
        r.correlationId = order.getCorrelationId();
        if (order.getVehicle() != null) {
            r.plate = order.getVehicle().plate();
            r.brand = order.getVehicle().brand();
            r.model = order.getVehicle().model();
            r.year = order.getVehicle().year();
        }
        r.customerNotes = order.getCustomerNotes();
        r.status = order.getStatus().name();
        r.mechanic = order.getMechanic();
        r.diagnosis = order.getDiagnosis();
        r.items = order.getItems().stream().map(ItemRecord::from).toList();
        r.reservedParts = order.getReservedParts().stream().map(PartRecord::from).toList();
        r.reservationReleased = order.isReservationReleased();
        if (order.getExecutionStartedAt() != null) {
            r.executionStartedAt = DynamoDbTimes.sortable(order.getExecutionStartedAt());
        }
        r.history = order.getHistory().stream().map(HistoryRecord::from).toList();
        r.createdAt = DynamoDbTimes.sortable(order.getCreatedAt());
        r.updatedAt = DynamoDbTimes.sortable(order.getUpdatedAt());
        r.version = version;
        return r;
    }

    WorkOrder toDomain() {
        var vehicle = plate == null ? null : new Vehicle(plate, brand, model, year);
        return new WorkOrder(osId, osCode, sagaId == null ? null : UUID.fromString(sagaId), correlationId, vehicle,
                customerNotes, WorkOrderStatus.valueOf(status), mechanic, diagnosis,
                safe(items).stream().map(ItemRecord::toDomain).toList(),
                safe(reservedParts).stream().map(PartRecord::toDomain).toList(),
                Boolean.TRUE.equals(reservationReleased), DynamoDbTimes.parse(executionStartedAt),
                safe(history).stream().map(HistoryRecord::toDomain).toList(),
                DynamoDbTimes.parse(createdAt), DynamoDbTimes.parse(updatedAt), version == null ? 0 : version);
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }

    /** Item do diagnóstico. */
    @DynamoDbBean
    public static class ItemRecord {
        private String type;
        private String referenceId;
        private String description;
        private Integer quantity;
        private BigDecimal unitPrice;

        static ItemRecord from(WorkOrderItem item) {
            var r = new ItemRecord();
            r.type = item.type().name();
            r.referenceId = item.referenceId();
            r.description = item.description();
            r.quantity = item.quantity();
            r.unitPrice = item.unitPrice();
            return r;
        }

        WorkOrderItem toDomain() {
            return new WorkOrderItem(CatalogItemType.valueOf(type), referenceId, description, quantity, unitPrice);
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getReferenceId() {
            return referenceId;
        }

        public void setReferenceId(String referenceId) {
            this.referenceId = referenceId;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }

        public BigDecimal getUnitPrice() {
            return unitPrice;
        }

        public void setUnitPrice(BigDecimal unitPrice) {
            this.unitPrice = unitPrice;
        }
    }

    /** Peça reservada. */
    @DynamoDbBean
    public static class PartRecord {
        private String partId;
        private Integer quantity;

        static PartRecord from(PartQuantity part) {
            var r = new PartRecord();
            r.partId = part.partId();
            r.quantity = part.quantity();
            return r;
        }

        PartQuantity toDomain() {
            return new PartQuantity(partId, quantity);
        }

        public String getPartId() {
            return partId;
        }

        public void setPartId(String partId) {
            this.partId = partId;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }
    }

    /** Entrada da linha do tempo. */
    @DynamoDbBean
    public static class HistoryRecord {
        private String at;
        private String event;
        private String actor;
        private String detail;

        static HistoryRecord from(HistoryEntry entry) {
            var r = new HistoryRecord();
            r.at = DynamoDbTimes.sortable(entry.at());
            r.event = entry.event();
            r.actor = entry.actor();
            r.detail = entry.detail();
            return r;
        }

        HistoryEntry toDomain() {
            return new HistoryEntry(DynamoDbTimes.parse(at), event, actor, detail);
        }

        public String getAt() {
            return at;
        }

        public void setAt(String at) {
            this.at = at;
        }

        public String getEvent() {
            return event;
        }

        public void setEvent(String event) {
            this.event = event;
        }

        public String getActor() {
            return actor;
        }

        public void setActor(String actor) {
            this.actor = actor;
        }

        public String getDetail() {
            return detail;
        }

        public void setDetail(String detail) {
            this.detail = detail;
        }
    }

    @DynamoDbPartitionKey
    public Long getOsId() {
        return osId;
    }

    public void setOsId(Long osId) {
        this.osId = osId;
    }

    public String getOsCode() {
        return osCode;
    }

    public void setOsCode(String osCode) {
        this.osCode = osCode;
    }

    public String getSagaId() {
        return sagaId;
    }

    public void setSagaId(String sagaId) {
        this.sagaId = sagaId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getPlate() {
        return plate;
    }

    public void setPlate(String plate) {
        this.plate = plate;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Integer getYear() {
        return year;
    }

    public void setYear(Integer year) {
        this.year = year;
    }

    public String getCustomerNotes() {
        return customerNotes;
    }

    public void setCustomerNotes(String customerNotes) {
        this.customerNotes = customerNotes;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = STATUS_INDEX)
    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMechanic() {
        return mechanic;
    }

    public void setMechanic(String mechanic) {
        this.mechanic = mechanic;
    }

    public String getDiagnosis() {
        return diagnosis;
    }

    public void setDiagnosis(String diagnosis) {
        this.diagnosis = diagnosis;
    }

    public List<ItemRecord> getItems() {
        return items;
    }

    public void setItems(List<ItemRecord> items) {
        this.items = items;
    }

    public List<PartRecord> getReservedParts() {
        return reservedParts;
    }

    public void setReservedParts(List<PartRecord> reservedParts) {
        this.reservedParts = reservedParts;
    }

    public Boolean getReservationReleased() {
        return reservationReleased;
    }

    public void setReservationReleased(Boolean reservationReleased) {
        this.reservationReleased = reservationReleased;
    }

    public String getExecutionStartedAt() {
        return executionStartedAt;
    }

    public void setExecutionStartedAt(String executionStartedAt) {
        this.executionStartedAt = executionStartedAt;
    }

    public List<HistoryRecord> getHistory() {
        return history;
    }

    public void setHistory(List<HistoryRecord> history) {
        this.history = history;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    @DynamoDbSecondarySortKey(indexNames = STATUS_INDEX)
    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
