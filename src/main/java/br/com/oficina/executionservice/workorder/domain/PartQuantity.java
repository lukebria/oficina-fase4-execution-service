package br.com.oficina.executionservice.workorder.domain;

/** Peça e quantidade a reservar ou devolver ao estoque. */
public record PartQuantity(String partId, int quantity) {
}
