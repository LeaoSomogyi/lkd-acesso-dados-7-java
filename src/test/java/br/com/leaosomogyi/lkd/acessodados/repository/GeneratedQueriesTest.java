package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.domain.ProductStats;
import br.com.leaosomogyi.lkd.acessodados.support.MutableClock;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/** Do método à consulta: o que cada método do repository manda ao driver (é a tabela do README). */
class GeneratedQueriesTest {

    private static final String ID = "665f1c2e8a1b2c3d4e5f6a7b";

    private final RecordingMongo mongo = new RecordingMongo(new MutableClock());
    private final ProductRepository repository = mongo.repository();

    @AfterEach
    void close() {
        mongo.close();
    }

    @Test
    void bySkuBecomesAFindWithSortAndLimit() {
        mongo.found = List.of(document("Teclado", 10));

        assertThat(repository.findFirstBySkuOrderByIdAsc("KB-001").orElseThrow().getName()).isEqualTo("Teclado");

        assertThat(mongo.call("find").document(0)).isEqualTo(new Document("sku", "KB-001"));
        assertThat(mongo.call("sort").document(0)).isEqualTo(new Document("_id", 1));
        assertThat(mongo.call("limit").args()).containsExactly(1);
    }

    @Test
    void lowStockBecomesAFindWithSortAndLimit() {
        assertThat(repository.findTop20ByStockLessThanOrderByStockAscIdAsc(5)).isEmpty();

        assertThat(mongo.call("find").document(0)).isEqualTo(new Document("stock", new Document("$lt", 5)));
        // Comparado como texto porque a ordem das chaves importa, e o equals do Document a ignora.
        assertThat(mongo.call("sort").document(0).toJson()).isEqualTo("{\"stock\": 1, \"_id\": 1}");
        assertThat(mongo.call("limit").args()).containsExactly(20);
    }

    @Test
    void deleteReturnsHowManyWereRemoved() {
        assertThat(repository.deleteProductById(ID)).isEqualTo(1);
        assertThat(mongo.call("deleteMany").document(0)).isEqualTo(new Document("_id", new ObjectId(ID)));

        mongo.matched = 0;
        assertThat(repository.deleteProductById(ID)).isZero();
    }

    /** Sem checar {@code ObjectId.isValid}: a string segue como veio, e nenhum {@code _id} casa. */
    @Test
    void anIdThatIsNotAnObjectIdIsJustNotFound() {
        assertThat(repository.findById("nao-e-objectid")).isEmpty();
        assertThat(mongo.call("find").document(0)).isEqualTo(new Document("_id", "nao-e-objectid"));
    }

    @Test
    void statsRunsThePipelineAndMapsTheRecord() {
        mongo.found = List.of(new Document("count", 2).append("totalStock", 13).append("avgPrice", Decimal128.parse("104.95"))
                .append("minPrice", Decimal128.parse("10.00")).append("maxPrice", Decimal128.parse("199.90")));

        assertThat(repository.stats()).contains(new ProductStats(2, 13, new BigDecimal("104.95"), new BigDecimal("10.00"),
                new BigDecimal("199.90")));

        List<?> pipeline = (List<?>) mongo.call("aggregate").args().getFirst();
        assertThat(pipeline).hasSize(2);
        assertThat(((Document) pipeline.get(1)).get("$project", Document.class).get("avgPrice"))
                .isEqualTo(new Document("$round", List.of("$avgPrice", 2)));
    }

    @Test
    void statsOfAnEmptyCollectionIsEmpty() {
        assertThat(repository.stats()).isEmpty();
    }

    // ------------------------------------------------------------------------------------ paginação

    @Test
    void theReadyMadeFindAllAlwaysCounts() {
        mongo.found = List.of(document("Teclado", 10));
        mongo.count = 1;

        Page<Product> page = repository.findAll(PageRequest.of(0, 20, Sort.by("price").descending().and(Sort.by("id"))));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(mongo.methods()).startsWith("count", "find"); // página incompleta, e mesmo assim contou
        assertThat(mongo.call("sort").document(0).toJson()).isEqualTo("{\"price\": -1, \"_id\": 1}");
    }

    @Test
    void theSearchSkipsTheCountWhenThePageIsIncomplete() {
        mongo.found = List.of(document("Teclado", 10));

        assertThat(search(0, 2).getTotalElements()).isEqualTo(1);
        assertThat(search(3, 2).getTotalElements()).isEqualTo(7); // offset 6 + 1 item
        assertThat(mongo.methods()).doesNotContain("count");
    }

    @Test
    void theSearchCountsWhenThePageIsFullOrBeyondTheEnd() {
        mongo.count = 5;
        mongo.found = List.of(document("Teclado", 10), document("Mouse", 3));
        assertThat(search(0, 2).getTotalElements()).isEqualTo(5);

        mongo.found = List.of();
        Page<Product> beyond = search(9, 2);
        assertThat(beyond.getTotalElements()).isEqualTo(5);
        assertThat(beyond.getTotalPages()).isEqualTo(3);
        assertThat(mongo.methods().stream().filter("count"::equals)).hasSize(2);
    }

    /** {@code page=2147483647}: o skip não cabe no int do driver, e o Mongo recusaria o número negativo. */
    @Test
    void aPageTooFarForTheDriverIsEmptyInsteadOfAnError() {
        mongo.count = 5;

        Page<Product> page = search(Integer.MAX_VALUE, 100);

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(mongo.methods()).containsExactly("count");
    }

    private Page<Product> search(int page, int size) {
        return repository.search(ProductFilter.NONE, PageRequest.of(page, size, Sort.by("id")));
    }

    private static Document document(String name, int stock) {
        return new Document("_id", new ObjectId()).append("name", name).append("sku", "KB-001")
                .append("price", Decimal128.parse("199.90")).append("stock", stock).append("createdAt", new Date(0))
                .append("updatedAt", new Date(0)).append("version", 0L);
    }
}
