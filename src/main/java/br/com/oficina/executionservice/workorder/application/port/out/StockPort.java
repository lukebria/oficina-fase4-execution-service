package br.com.oficina.executionservice.workorder.application.port.out;

import br.com.oficina.executionservice.shared.transaction.UnitOfWork;
import br.com.oficina.executionservice.workorder.domain.PartQuantity;

import java.util.List;

/** Reserva e devolução de peças como escritas da unidade de trabalho (atômicas junto com a OS e a resposta). */
public interface StockPort {
    String RESERVE_LABEL_PREFIX = "stock:";

    /** Decremento condicional de cada peça ({@code estoque >= quantidade}); se uma falhar, nada é gravado. */
    void reserve(List<PartQuantity> parts, UnitOfWork unitOfWork);

    /** Devolve as peças ao estoque. */
    void release(List<PartQuantity> parts, UnitOfWork unitOfWork);
}
