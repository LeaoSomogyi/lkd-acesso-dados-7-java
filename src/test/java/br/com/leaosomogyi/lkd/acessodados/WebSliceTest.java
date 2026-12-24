package br.com.leaosomogyi.lkd.acessodados;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import br.com.leaosomogyi.lkd.acessodados.controller.ProductController;
import br.com.leaosomogyi.lkd.acessodados.repository.ProductRepository;
import br.com.leaosomogyi.lkd.acessodados.service.ProductService;

/**
 * A fatia web sobe sem nada do Mongo. Se alguém mover o {@code @EnableMongoAuditing} para a classe {@code *Application}, este
 * teste quebra: a auditoria pediria um {@code mongoMappingContext} que não existe na fatia.
 */
@WebMvcTest(ProductController.class)
@Import(ProductService.class)
class WebSliceTest {

    @MockitoBean
    ProductRepository repository;

    @Autowired
    MockMvc mvc;

    @Test
    void theSliceStartsWithoutMongo() throws Exception {
        when(repository.stats()).thenReturn(Optional.empty());

        mvc.perform(get("/api/products/stats")).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void unhandledExceptionIs500WithoutLeakingTheMessage() throws Exception {
        when(repository.stats()).thenThrow(new IllegalStateException("falha proposital"));

        mvc.perform(get("/api/products/stats"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                .andExpect(jsonPath("$.instance").value("/api/products/stats"))
                .andExpect(content().string(not(containsString("falha proposital"))));
    }
}
