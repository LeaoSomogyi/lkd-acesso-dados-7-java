package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.mapping.MongoPersistentEntity;
import org.springframework.data.mongodb.repository.Aggregation;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.domain.ProductStats;
import br.com.leaosomogyi.lkd.acessodados.support.RecordingMongo;

/**
 * O que no .NET é trabalho do compilador, aqui é um teste escrito à mão: cada {@code '$campo'} do pipeline tem de existir. Se
 * alguém renomear {@code price} em {@link Product}, é este teste que avisa.
 */
class StatsPipelineFieldsTest {

    private static final Pattern FIELD = Pattern.compile("'\\$(\\w+)'");

    private final String[] pipeline = pipeline();

    @Test
    void theGroupStageReadsRealFields() {
        MongoPersistentEntity<?> product = RecordingMongo.converter().getMappingContext()
                .getRequiredPersistentEntity(Product.class);
        Set<String> persistent = new TreeSet<>();
        product.forEach(property -> persistent.add(property.getFieldName()));

        assertThat(fields(pipeline[0])).containsExactlyInAnyOrder("price", "stock").isSubsetOf(persistent);
    }

    @Test
    void theProjectStageProducesTheRecordComponents() {
        Document group = Document.parse(pipeline[0]).get("$group", Document.class);
        Document project = Document.parse(pipeline[1]).get("$project", Document.class);

        assertThat(fields(pipeline[1])).isSubsetOf(group.keySet());
        project.remove("_id");
        assertThat(project.keySet()).isEqualTo(Arrays.stream(ProductStats.class.getRecordComponents())
                .map(component -> component.getName()).collect(Collectors.toSet()));
    }

    private static Set<String> fields(String stage) {
        return FIELD.matcher(stage).results().map(result -> result.group(1)).collect(Collectors.toSet());
    }

    private static String[] pipeline() {
        try {
            return ProductRepository.class.getMethod("stats").getAnnotation(Aggregation.class).pipeline();
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
