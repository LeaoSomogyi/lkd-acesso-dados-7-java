package br.com.leaosomogyi.lkd.acessodados;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** CRUD, consultas derivadas, estatísticas e a convivência das rotas literais com {@code /{id}}. */
class ProductApiTest extends AbstractApplicationTest {

    @Test
    void createReadDelete() throws Exception {
        postProduct(product("KB-002"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/products/")))
                .andExpect(content().string(containsString("\"price\":199.90")));

        String id = createProduct("KB-001");
        mvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("KB-001"))
                .andExpect(jsonPath("$.createdAt", endsWith("Z")));

        mvc.perform(delete("/api/products/{id}", id).header("X-Api-Key", KEY)).andExpect(status().isNoContent());
        expectNotFound(mvc.perform(delete("/api/products/{id}", id).header("X-Api-Key", KEY)), id);
    }

    /** Ordem dos campos, escala do decimal e datas: o contrato inteiro numa linha. */
    @Test
    void theJsonHasTheContractFieldsInOrder() throws Exception {
        String id = createProduct("KB-001");

        mvc.perform(get("/api/products/{id}", id)).andExpect(content().string("{\"id\":\"" + id + "\",\"name\":\"Teclado\","
                + "\"sku\":\"KB-001\",\"price\":199.90,\"stock\":10,\"createdAt\":\"2026-12-25T10:00:00.123Z\","
                + "\"updatedAt\":\"2026-12-25T10:00:00.123Z\",\"version\":0}"));
    }

    @Test
    void unknownOrInvalidIdIs404() throws Exception {
        expectNotFound(mvc.perform(get("/api/products/{id}", MISSING_ID)), MISSING_ID);
        expectNotFound(mvc.perform(get("/api/products/{id}", "nao-e-objectid")), "nao-e-objectid");
    }

    @Test
    void postWithAnExistingSkuIs409() throws Exception {
        createProduct("KB-001");

        ResultActions result = postProduct(product("KB-001"));

        expectProblem(result, 409, "15.5.10", "SKU already exists", "/api/products");
        result.andExpect(jsonPath("$.detail").value("A product with SKU 'KB-001' already exists."))
                .andExpect(jsonPath("$.sku").value("KB-001"));
    }

    // ------------------------------------------------------------------------------------ consultas derivadas

    @Test
    void bySku() throws Exception {
        String id = createProduct("KB-001");

        mvc.perform(get("/api/products/by-sku/KB-001")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

        ResultActions missing = mvc.perform(get("/api/products/by-sku/NAO-EXISTE"));
        expectProblem(missing, 404, "15.5.5", "Product not found", "/api/products/by-sku/NAO-EXISTE");
        missing.andExpect(jsonPath("$.detail").value("Product with SKU 'NAO-EXISTE' was not found."));
    }

    @Test
    void lowStockUsesTheDefaultThresholdOf5() throws Exception {
        createProduct("A", "KB-001", "1", 5);
        createProduct("B", "KB-002", "1", 4);
        createProduct("C", "KB-003", "1", 0);

        mvc.perform(get("/api/products/low-stock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].stock", contains(0, 4)));
        mvc.perform(get("/api/products/low-stock").param("threshold", "0")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/products/low-stock").param("threshold", "100000")).andExpect(jsonPath("$", hasSize(3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "100001"})
    void lowStockThresholdOutOfRangeIs400(String threshold) throws Exception {
        ResultActions result = mvc.perform(get("/api/products/low-stock").param("threshold", threshold));

        expectProblem(result, 400, "15.5.1", VALIDATION, "/api/products/low-stock");
        result.andExpect(jsonPath("$.errors.threshold", hasSize(1)))
                .andExpect(jsonPath("$.errors.threshold[0]").value("threshold must be between 0 and 100000"));
    }

    // ------------------------------------------------------------------------------------ estatísticas

    @Test
    void statsOfAnEmptyCollection() throws Exception {
        mvc.perform(get("/api/products/stats")).andExpect(status().isOk()).andExpect(content().string(
                "{\"count\":0,\"totalStock\":0,\"avgPrice\":null,\"minPrice\":null,\"maxPrice\":null}"));
    }

    @Test
    void stats() throws Exception {
        createProduct("A", "KB-001", "10.00", 10);
        createProduct("B", "KB-002", "199.90", 3);

        mvc.perform(get("/api/products/stats")).andExpect(content().string(
                "{\"count\":2,\"totalStock\":13,\"avgPrice\":104.95,\"minPrice\":10.00,\"maxPrice\":199.90}"));
    }

    // ------------------------------------------------------------------------------------ rotas e chave

    @ParameterizedTest
    @ValueSource(strings = {"/api/products/stats", "/api/products/search", "/api/products/low-stock",
            "/api/products/by-sku/KB-001"})
    void literalRoutesWinOverTheId(String route) throws Exception {
        createProduct("KB-001");

        mvc.perform(get(route)).andExpect(status().isOk());
    }

    @Test
    void theFourWritesRequireTheKey() throws Exception {
        String id = createProduct("KB-001");
        List<MockHttpServletRequestBuilder> writes = List.of(
                post("/api/products").content(product("KB-002")),
                put("/api/products/{id}", id).content(productWithVersion("KB-001", 0)),
                post("/api/products/{id}/stock-movements", id).content("{\"delta\":1}"),
                delete("/api/products/{id}", id));

        for (MockHttpServletRequestBuilder write : writes) {
            mvc.perform(write.contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Missing X-Api-Key header."));
        }
        mvc.perform(get("/api/products/{id}", id)).andExpect(jsonPath("$.version").value(0));
    }

    private static void expectNotFound(ResultActions result, String id) throws Exception {
        expectProblem(result, 404, "15.5.5", "Product not found", "/api/products/" + id);
        result.andExpect(jsonPath("$.detail").value("Product '" + id + "' was not found."));
    }
}
