package br.com.leaosomogyi.lkd.acessodados.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.util.StringUtils;

import br.com.leaosomogyi.lkd.acessodados.domain.Product;

/**
 * Implementação do fragmento, com {@code MongoTemplate}. O sufixo {@code Impl} é o que faz o Spring Data encontrá-la; não há
 * {@code @Repository} nem {@code @Component}.
 * <p>
 * Os campos são citados como {@code Product::getPrice} (Spring Data 4.1+), e não como {@code "price"}: um getter que não
 * existe não compila. O que continua sem checagem é o VALOR, porque {@code gte}, {@code is} e {@code set} recebem
 * {@code Object}. No .NET, {@code Filter.Gte(p => p.Price, min)} confere os dois.
 */
class ProductSearchRepositoryImpl implements ProductSearchRepository {

    private final MongoOperations mongo;
    private final Clock clock;

    ProductSearchRepositoryImpl(MongoOperations mongo, Clock clock) {
        this.mongo = mongo;
        this.clock = clock;
    }

    @Override
    public Page<Product> search(ProductFilter filter, Pageable pageable) {
        Criteria criteria = toCriteria(filter);

        // O driver recebe o skip como int: além de 2^31 o Spring Data faria um cast silencioso, e o Mongo recusaria o valor
        // negativo. Página tão distante é sempre vazia, então nem consultamos.
        List<Product> content = pageable.getOffset() > Integer.MAX_VALUE
                ? List.of()
                : mongo.find(new Query(criteria).with(pageable), Product.class);

        // Só executa o count se for preciso: uma página incompleta já revela o total. (O findAll(Pageable) pronto do
        // repository não faz essa conta: ele executa o count sempre.)
        return PageableExecutionUtils.getPage(content, pageable, () -> mongo.count(new Query(criteria), Product.class));
    }

    static Criteria toCriteria(ProductFilter filter) {
        Criteria criteria = new Criteria();
        if (StringUtils.hasText(filter.q())) {
            criteria.and(Product::getName).regex(RegexEscaper.escape(filter.q()), "i");
        }

        BigDecimal min = filter.minPrice();
        BigDecimal max = filter.maxPrice();
        if (min != null || max != null) {
            // PEGADINHA: os dois limites vão no MESMO and(price). Um segundo and(price) lançaria
            // InvalidMongoDbApiUsageException, porque o documento da consulta não pode ter a chave "price" duas vezes.
            Criteria price = criteria.and(Product::getPrice);
            if (min != null) {
                price.gte(min);
            }
            if (max != null) {
                price.lte(max);
            }
        }

        if (filter.inStock() != null) {
            Criteria stock = criteria.and(Product::getStock);
            if (filter.inStock()) {
                stock.gt(0);
            } else {
                stock.is(0);
            }
        }
        return criteria;
    }

    /**
     * Sem ler-somar-gravar: a condição vai no FILTRO, e o Mongo confere e altera o documento de forma atômica.
     * <p>
     * Repare no que NÃO está escrito: o incremento da versão. Como {@link Product} tem {@code @Version}, o Spring Data
     * acrescenta {@code $inc: { version: 1 }} (int64) a todo update que não mexa nesse campo. Ele não CONFERE a versão, nem
     * precisa: quem protege o estoque é o filtro.
     * <p>
     * Já o {@code updatedAt} é à mão: a auditoria age sobre entidades salvas, e aqui não há entidade.
     */
    @Override
    public Optional<Product> applyStockMovement(String id, int delta) {
        Query query = new Query(Criteria.where(Product::getId).is(id)
                .and(Product::getStock).gte(Product.MIN_STOCK - delta).lte(Product.MAX_STOCK - delta));
        Update update = new Update()
                .inc(Product::getStock, delta)
                .set(Product::getUpdatedAt, clock.instant());
        return findAndModify(query, update);
    }

    /**
     * O {@code save()} não serve para um documento sem {@code version}: com {@code version == null} ele faz um INSERT (chave
     * duplicada em {@code _id}), e com {@code version == 0} filtra por {@code version: 0}, que não casa com campo ausente.
     * O {@code $inc} automático do {@code findAndModify} cria o campo com 1.
     */
    @Override
    public Optional<Product> updateUnversioned(Product product) {
        Query query = new Query(Criteria.where(Product::getId).is(product.getId())
                .and(Product::getVersion).exists(false));
        Update update = new Update()
                .set(Product::getName, product.getName())
                .set(Product::getSku, product.getSku())
                .set(Product::getPrice, product.getPrice())
                .set(Product::getStock, product.getStock())
                .set(Product::getUpdatedAt, clock.instant());
        return findAndModify(query, update);
    }

    private Optional<Product> findAndModify(Query query, Update update) {
        // O padrão do Mongo é devolver o documento ANTES da alteração. No .NET: ReturnDocument.After.
        FindAndModifyOptions returnNew = FindAndModifyOptions.options().returnNew(true);
        return Optional.ofNullable(mongo.findAndModify(query, update, returnNew, Product.class));
    }
}
