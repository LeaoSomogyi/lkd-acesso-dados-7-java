package br.com.leaosomogyi.lkd.acessodados.repository;

import java.math.BigDecimal;

/**
 * Filtros opcionais da busca ({@code null} = sem filtro). Repare nos tipos: o {@code Criteria.gte(Object)} aceita qualquer
 * coisa, então é esta assinatura que garante que o preço é um {@link BigDecimal}.
 *
 * @param q       trecho do nome, sem diferenciar maiúsculas
 * @param inStock {@code true} = estoque maior que zero; {@code false} = estoque zerado
 */
public record ProductFilter(String q, BigDecimal minPrice, BigDecimal maxPrice, Boolean inStock) {

    public static final ProductFilter NONE = new ProductFilter(null, null, null, null);
}
