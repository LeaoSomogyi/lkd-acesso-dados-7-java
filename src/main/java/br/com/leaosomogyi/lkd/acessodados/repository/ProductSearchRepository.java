package br.com.leaosomogyi.lkd.acessodados.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;

/**
 * Fragmento do {@link ProductRepository}: as operações que precisam do {@code MongoTemplate}. O Spring Data acha a classe
 * {@code ProductSearchRepositoryImpl} pelo sufixo {@code Impl} e a encaixa no mesmo proxy; quem usa o repository não
 * percebe a diferença. (No .NET não precisa: lá a classe inteira já é sua.)
 */
public interface ProductSearchRepository {

    /** Busca dinâmica, com total. Filtro vazio = todos. */
    Page<Product> search(ProductFilter filter, Pageable pageable);

    /**
     * Soma {@code delta} ao estoque numa única operação do Mongo, desde que o resultado fique em {@code 0..100000}.
     *
     * @return o produto DEPOIS da alteração; vazio se nada casou (não existe, ou sairia da faixa)
     */
    Optional<Product> applyStockMovement(String id, int delta);

    /**
     * Primeira gravação de um documento anterior a este post, sem o campo {@code version}.
     *
     * @return o produto já com {@code version: 1}; vazio se ele não existe mais ou se alguém gravou antes
     */
    Optional<Product> updateUnversioned(Product product);
}
