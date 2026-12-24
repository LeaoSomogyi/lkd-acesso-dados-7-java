package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.InvalidMongoDbApiUsageException;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions.BigDecimalRepresentation;
import org.springframework.data.mongodb.core.convert.QueryMapper;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/** O filtro da busca, do jeito que chega ao Mongo: nomes BSON e valores já convertidos. */
class SearchCriteriaTest {

    private final MappingMongoConverter converter = RecordingMongo.converter();

    @Test
    void allFiltersTogether() {
        Document filter = render(new ProductFilter("ab", new BigDecimal("10"), new BigDecimal("20"), true));

        assertThat(filter.keySet()).containsExactly("name", "price", "stock");
        Pattern name = (Pattern) filter.get("name");
        assertThat(name.pattern()).isEqualTo("ab");
        assertThat(name.flags() & Pattern.CASE_INSENSITIVE).isNotZero();
        assertThat(filter.get("price")).isEqualTo(
                new Document("$gte", Decimal128.parse("10")).append("$lte", Decimal128.parse("20")));
        assertThat(filter.get("stock")).isEqualTo(new Document("$gt", 0));
    }

    @Test
    void noFilterMeansEverything() {
        assertThat(render(ProductFilter.NONE)).isEmpty();
        assertThat(render(new ProductFilter("  ", null, null, null))).isEmpty();
    }

    @Test
    void eachFilterAlone() {
        assertThat(render(new ProductFilter(null, new BigDecimal("10.50"), null, null)))
                .isEqualTo(new Document("price", new Document("$gte", Decimal128.parse("10.50"))));
        assertThat(render(new ProductFilter(null, null, new BigDecimal("20"), null)))
                .isEqualTo(new Document("price", new Document("$lte", Decimal128.parse("20"))));
        assertThat(render(new ProductFilter(null, null, null, false))).isEqualTo(new Document("stock", 0));
    }

    @Test
    void userTextIsNotARegex() {
        assertThat(((Pattern) render(new ProductFilter(".*", null, null, null)).get("name")).pattern()).isEqualTo("\\.\\*");
    }

    /** Pegadinha: por que o mínimo e o máximo vão no mesmo {@code and(price)}. */
    @Test
    void theSameFieldTwiceIsRejected() {
        Criteria twice = Criteria.where(Product::getPrice).gte(BigDecimal.ONE).and(Product::getPrice).lte(BigDecimal.TEN);

        assertThatThrownBy(twice::getCriteriaObject).isInstanceOf(InvalidMongoDbApiUsageException.class);
    }

    /**
     * O {@code @Field(targetType = DECIMAL128)} vale também para os valores de consulta sobre AQUELE campo, mesmo com a
     * representação no padrão do Boot ({@code UNSPECIFIED}). A propriedade global cobre o resto: qualquer outro
     * {@link BigDecimal}, sem precisar lembrar da anotação.
     */
    @Test
    void theFieldAnnotationAlsoConvertsQueryValues() {
        MappingMongoConverter unspecified = RecordingMongo.converter(BigDecimalRepresentation.UNSPECIFIED);

        assertThat(render(unspecified, Criteria.where(Product::getPrice).gte(BigDecimal.TEN)))
                .isEqualTo(new Document("price", new Document("$gte", new Decimal128(BigDecimal.TEN))));
        assertThat(render(unspecified, Criteria.where("outro").gte(BigDecimal.TEN)))
                .isEqualTo(new Document("outro", new Document("$gte", BigDecimal.TEN)));
        assertThat(render(converter, Criteria.where("outro").gte(BigDecimal.TEN)))
                .isEqualTo(new Document("outro", new Document("$gte", new Decimal128(BigDecimal.TEN))));
    }

    private Document render(ProductFilter filter) {
        return render(converter, ProductSearchRepositoryImpl.toCriteria(filter));
    }

    static Document render(MappingMongoConverter converter, Criteria criteria) {
        return new QueryMapper(converter).getMappedObject(new Query(criteria).getQueryObject(),
                converter.getMappingContext().getPersistentEntity(Product.class));
    }
}
