package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Criteria;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/** Por que este projeto escreve {@code Product::getStock} e não {@code "stock"}: o texto errado passa por tudo, sem erro. */
class MisspelledFieldIsNotCaughtTest {

    @Test
    void aTypoInAStringReachesMongo() {
        assertThat(SearchCriteriaTest.render(RecordingMongo.converter(), Criteria.where("stokc").gt(0)))
                .isEqualTo(new Document("stokc", new Document("$gt", 0)));
    }

    @Test
    void aMethodReferenceResolvesToTheFieldName() {
        assertThat(SearchCriteriaTest.render(RecordingMongo.converter(), Criteria.where(Product::getStock).gt(0)))
                .isEqualTo(new Document("stock", new Document("$gt", 0)));
    }
}
