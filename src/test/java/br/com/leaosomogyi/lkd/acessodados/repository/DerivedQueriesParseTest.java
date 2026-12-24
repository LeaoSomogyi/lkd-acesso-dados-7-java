package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.annotation.QueryAnnotation;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.repository.query.parser.PartTree;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;

/** O nome do método É a consulta: o {@link PartTree} é a peça do Spring Data que o lê, no startup. */
class DerivedQueriesParseTest {

    @Test
    void everyDerivedMethodIsAValidQuery() {
        List<String> derived = Arrays.stream(ProductRepository.class.getDeclaredMethods())
                .filter(method -> !method.isSynthetic())
                .filter(method -> !AnnotatedElementUtils.hasMetaAnnotationTypes(method, QueryAnnotation.class))
                .map(Method::getName).toList();

        assertThat(derived).containsExactlyInAnyOrder("findFirstBySkuOrderByIdAsc",
                "findTop20ByStockLessThanOrderByStockAscIdAsc", "deleteProductById");
        assertThat(derived).allSatisfy(name ->
                assertThatCode(() -> new PartTree(name, Product.class)).doesNotThrowAnyException());
    }

    @Test
    void theNameCarriesLimitAndOrder() {
        PartTree lowStock = new PartTree("findTop20ByStockLessThanOrderByStockAscIdAsc", Product.class);

        assertThat(lowStock.getMaxResults()).isEqualTo(20);
        assertThat(lowStock.getSort()).hasToString("stock: ASC,id: ASC");
    }

    /** Diferente do texto num {@code Criteria}: aqui o erro de digitação não chega à produção. */
    @Test
    void aMisspelledPropertyFails() {
        assertThatThrownBy(() -> new PartTree("findByStokc", Product.class)).isInstanceOf(PropertyReferenceException.class);
    }
}
