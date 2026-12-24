package br.com.leaosomogyi.lkd.acessodados;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;

/** {@code POST /api/products/{id}/stock-movements}. A atomicidade em si é do Mongo: quem a prova é o k6. */
class StockMovementApiTest extends AbstractApplicationTest {

    @Test
    void theMovementChangesStockVersionAndUpdatedAt() throws Exception {
        String id = createProduct("KB-001");
        CLOCK.advance(Duration.ofMinutes(5));

        moveStock(id, "{\"delta\":-3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(7))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-25T10:05:00.123Z"));
    }

    @Test
    void zeroOnlyIncrementsTheVersion() throws Exception {
        String id = createProduct("KB-001");

        moveStock(id, "{\"delta\":0}").andExpect(jsonPath("$.stock").value(10)).andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void worksOnADocumentWithoutVersion() throws Exception {
        String id = REPOSITORY.insertUnversioned("KB-001");

        moveStock(id, "{\"delta\":1}").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void beyondTheRangeIs409AndWritesNothing() throws Exception {
        String id = createProduct("KB-001");

        ResultActions result = moveStock(id, "{\"delta\":-11}");

        expectProblem(result, 409, "15.5.10", "Stock movement rejected", "/api/products/" + id + "/stock-movements");
        result.andExpect(jsonPath("$.detail").value("Product '" + id
                        + "' has 10 in stock; a movement of -11 would leave it outside 0..100000."))
                .andExpect(jsonPath("$.stock").value(10))
                .andExpect(jsonPath("$.delta").value(-11));
        mvc.perform(get("/api/products/{id}", id)).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void missingProductIs404() throws Exception {
        ResultActions result = moveStock(MISSING_ID, "{\"delta\":1}");

        expectProblem(result, 404, "15.5.5", "Product not found", "/api/products/" + MISSING_ID + "/stock-movements");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{}               | delta is required",
            "{\"delta\":null} | delta is required",
            "{\"delta\":1001} | delta must be between -1000 and 1000",
            "{\"delta\":-1001}| delta must be between -1000 and 1000"})
    void invalidDeltaIs400(String body, String message) throws Exception {
        ResultActions result = moveStock(MISSING_ID, body);

        expectProblem(result, 400, "15.5.1", VALIDATION, "/api/products/" + MISSING_ID + "/stock-movements");
        result.andExpect(jsonPath("$.errors.delta.length()").value(1))
                .andExpect(jsonPath("$.errors.delta[0]").value(message));
    }
}
