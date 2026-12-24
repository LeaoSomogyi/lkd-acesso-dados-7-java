package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.data.mongodb.core.query.Criteria;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/**
 * O que o compilador NÃO confere no Spring: o NOME do campo está certo ({@code Product::getStock}), mas o VALOR é um
 * {@code Object}, então um texto compila. No .NET, {@code Filter.Gte(p => p.Stock, "dez")} não compila.
 */
class QueryValueTypeIsNotCheckedTest {

    /** Num campo comum, ninguém reclama nem em execução: a consulta vai assim para o Mongo e volta vazia. */
    @Test
    void aTextReachesMongoAsAStock() {
        assertThat(SearchCriteriaTest.render(RecordingMongo.converter(), Criteria.where(Product::getStock).gte("dez")))
                .isEqualTo(new Document("stock", new Document("$gte", "dez")));
    }

    /** Já o {@code price} tem {@code @Field(targetType = DECIMAL128)}: a conversão falha, mas só em EXECUÇÃO. */
    @Test
    void aTextAsAPriceOnlyFailsAtRuntime() {
        Criteria criteria = Criteria.where(Product::getPrice).gte("dez");

        assertThatThrownBy(() -> SearchCriteriaTest.render(RecordingMongo.converter(), criteria))
                .isInstanceOf(ConversionFailedException.class);
    }
}
