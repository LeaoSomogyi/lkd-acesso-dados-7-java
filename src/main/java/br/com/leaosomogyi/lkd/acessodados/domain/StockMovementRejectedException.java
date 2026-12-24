package br.com.leaosomogyi.lkd.acessodados.domain;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** O movimento deixaria o estoque fora da faixa: 409 com as extensões {@code stock} (o atual) e {@code delta} (o pedido). */
public class StockMovementRejectedException extends ErrorResponseException {

    public StockMovementRejectedException(String id, int stock, int delta) {
        super(HttpStatus.CONFLICT, problem(id, stock, delta), null);
    }

    private static ProblemDetail problem(String id, int stock, int delta) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Product '" + id + "' has " + stock + " in stock; a movement of " + delta
                        + " would leave it outside " + Product.MIN_STOCK + ".." + Product.MAX_STOCK + ".");
        problem.setTitle("Stock movement rejected");
        problem.setProperty("stock", stock);
        problem.setProperty("delta", delta);
        return problem;
    }
}
