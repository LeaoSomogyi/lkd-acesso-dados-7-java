package br.com.leaosomogyi.lkd.acessodados;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import br.com.leaosomogyi.lkd.acessodados.repository.ProductFilter;

/** Os parâmetros da busca, da query string ao repository. O filtro que vai para o Mongo está no {@code SearchCriteriaTest}. */
class SearchApiTest extends AbstractApplicationTest {

    @Test
    void parametersReachTheRepository() throws Exception {
        mvc.perform(get("/api/products/search?q=ab&minPrice=10&maxPrice=20.50&inStock=true")).andExpect(status().isOk());

        assertThat(REPOSITORY.lastFilter())
                .isEqualTo(new ProductFilter("ab", new BigDecimal("10"), new BigDecimal("20.50"), true));
    }

    @Test
    void everythingIsOptional() throws Exception {
        mvc.perform(get("/api/products/search")).andExpect(status().isOk());

        assertThat(REPOSITORY.lastFilter()).isEqualTo(ProductFilter.NONE);
    }

    @Test
    void theContentIsThePageOfProducts() throws Exception {
        createProduct("Teclado mecânico", "KB-001", "199.90", 10);
        createProduct("Mouse", "MS-001", "49.90", 0);

        mvc.perform(get("/api/products/search").param("q", "TECLADO"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].sku").value("KB-001"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "minPrice | -1    | minPrice must be greater than or equal to 0",
            "maxPrice | -0.01 | maxPrice must be greater than or equal to 0"})
    void negativePricesAre400(String parameter, String value, String message) throws Exception {
        expectInvalid(mvc.perform(get("/api/products/search").param(parameter, value)), parameter, message);
    }

    @Test
    void longTextIs400() throws Exception {
        expectInvalid(mvc.perform(get("/api/products/search").param("q", "a".repeat(101))), "q",
                "q must have at most 100 characters");
        mvc.perform(get("/api/products/search").param("q", "a".repeat(100))).andExpect(status().isOk());
    }

    @Test
    void allTheErrorsComeTogether() throws Exception {
        mvc.perform(get("/api/products/search?minPrice=-1&maxPrice=-1&sort=preco"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.minPrice", hasSize(1)))
                .andExpect(jsonPath("$.errors.maxPrice", hasSize(1)))
                // O sort é conferido depois, no service: só aparece quando o resto está certo.
                .andExpect(jsonPath("$.errors.sort").doesNotExist());
    }

    /** Erro de conversão, antes da validação: 400 com o corpo padrão do Spring, sem {@code errors}. */
    @ParameterizedTest
    @ValueSource(strings = {"inStock=talvez", "minPrice=dez"})
    void valuesOfTheWrongTypeAre400(String query) throws Exception {
        ResultActions result = mvc.perform(get("/api/products/search?" + query));

        expectProblem(result, 400, "15.5.1", "Bad Request", "/api/products/search");
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }

    private static void expectInvalid(ResultActions result, String parameter, String message) throws Exception {
        expectProblem(result, 400, "15.5.1", VALIDATION, "/api/products/search");
        result.andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors." + parameter + "[0]").value(message));
    }
}
