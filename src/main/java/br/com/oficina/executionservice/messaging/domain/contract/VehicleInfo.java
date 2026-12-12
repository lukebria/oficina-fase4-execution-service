package br.com.oficina.executionservice.messaging.domain.contract;

/** Dados do veículo enviados no {@link IniciarDiagnostico}. */
public record VehicleInfo(String plate, String brand, String model, Integer year) {
}
