package br.com.oficina.executionservice.shared.transaction;

public interface UnitOfWorkFactory {
    UnitOfWork begin();
}
