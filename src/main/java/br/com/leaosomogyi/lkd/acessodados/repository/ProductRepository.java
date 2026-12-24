package br.com.leaosomogyi.lkd.acessodados.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;
import br.com.leaosomogyi.lkd.acessodados.domain.ProductStats;

/**
 * O repository que ninguém implementa: o Spring Data gera um proxy no startup. Nele se juntam três fontes:
 * <ol>
 *   <li>o CRUD pronto da {@link MongoRepository} ({@code insert}, {@code save}, {@code findById}, {@code findAll(Pageable)});</li>
 *   <li>os métodos abaixo, em que o NOME é a consulta (o {@code PartTree} separa as palavras e confere cada propriedade: um nome
 *       errado derruba o startup, e não a requisição);</li>
 *   <li>o fragmento {@link ProductSearchRepository}, escrito à mão, para o que não cabe num nome.</li>
 * </ol>
 * No .NET não há essa geração: o repo irmão tem uma classe {@code MongoProductRepository} com um método por consulta, cada um
 * com o seu {@code Find(p => ...)}. Em troca, lá o compilador confere tudo.
 */
public interface ProductRepository extends MongoRepository<Product, String>, ProductSearchRepository {

    /**
     * {@code find({ sku: ? }).sort({ _id: 1 }).limit(1)}
     * <p>
     * Por que não só {@code findBySku}? Num volume antigo da série pode haver SKUs repetidos (o índice único só chegou no
     * post #6). Com {@code Optional<Product> findBySku}, dois resultados viram
     * {@code IncorrectResultSizeDataAccessException}, ou seja, um 500. O {@code First} põe {@code limit(1)} na consulta.
     */
    Optional<Product> findFirstBySkuOrderByIdAsc(String sku);

    /** {@code find({ stock: { $lt: ? } }).sort({ stock: 1, _id: 1 }).limit(20)} */
    List<Product> findTop20ByStockLessThanOrderByStockAscIdAsc(int threshold);

    /**
     * {@code deleteMany({ _id: ? })}, devolvendo quantos saíram. O {@code deleteById} pronto é {@code void}: não diz se o
     * produto existia, e o 404 precisaria de outra consulta.
     */
    long deleteProductById(String id);

    /**
     * Estatísticas da coleção inteira. Vazio quando não há produtos (o {@code $group} não produz nada).
     * <p>
     * CUIDADO: isto é texto. Os nomes são os do BSON, e nenhum compilador confere: renomear {@code price} na classe
     * {@link Product} deixaria esta média nula, sem erro. O {@code StatsPipelineFieldsTest} é o guarda escrito à mão. No .NET, a
     * mesma agregação é um {@code GroupBy} em LINQ, e o nome errado não compila.
     */
    @Aggregation(pipeline = {
            """
            { $group: { _id: null, count: { $sum: 1 }, totalStock: { $sum: '$stock' }, avgPrice: { $avg: '$price' },
                        minPrice: { $min: '$price' }, maxPrice: { $max: '$price' } } }""",
            """
            { $project: { _id: 0, count: 1, totalStock: 1, avgPrice: { $round: ['$avgPrice', 2] },
                          minPrice: 1, maxPrice: 1 } }"""
    })
    Optional<ProductStats> stats();
}
