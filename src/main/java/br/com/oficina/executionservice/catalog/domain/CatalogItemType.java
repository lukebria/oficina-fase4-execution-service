package br.com.oficina.executionservice.catalog.domain;

/** Tipo do item: o mesmo valor de {@code items[].type} no contrato {@code DiagnosticoConcluido}. */
public enum CatalogItemType {
    SERVICE("svc-"),
    PART("part-");

    private final String idPrefix;

    CatalogItemType(String idPrefix) {
        this.idPrefix = idPrefix;
    }

    public String getIdPrefix() {
        return idPrefix;
    }
}
