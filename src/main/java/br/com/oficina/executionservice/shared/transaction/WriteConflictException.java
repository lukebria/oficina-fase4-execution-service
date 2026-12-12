package br.com.oficina.executionservice.shared.transaction;

import java.util.Set;

/**
 * Uma ou mais escritas condicionais da unidade de trabalho foram recusadas e nada foi gravado. {@code failedLabels}
 * diz quais (cada escrita leva um rótulo, ex.: {@code processed-message}, {@code stock:part-filtro-oleo}).
 */
public class WriteConflictException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final transient Set<String> failedLabels;

    public WriteConflictException(Set<String> failedLabels, Throwable cause) {
        super("Escrita condicional recusada: " + failedLabels, cause);
        this.failedLabels = Set.copyOf(failedLabels);
    }

    public Set<String> getFailedLabels() {
        return failedLabels;
    }

    public boolean failed(String label) {
        return failedLabels.contains(label);
    }

    /** Alguma escrita com rótulo começando por {@code prefix} foi recusada. */
    public boolean failedAny(String prefix) {
        return failedLabels.stream().anyMatch(label -> label.startsWith(prefix));
    }
}
