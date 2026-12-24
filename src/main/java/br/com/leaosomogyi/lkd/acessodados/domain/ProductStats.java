package br.com.leaosomogyi.lkd.acessodados.domain;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Resultado da agregação de {@code GET /api/products/stats}. Os componentes têm os mesmos nomes que o {@code $project} do
 * pipeline produz; quem casa um com o outro é o mapeamento do Spring Data, em tempo de execução.
 *
 * @param count      total de produtos
 * @param totalStock soma dos estoques ({@code long}: a soma de int32 pode passar de 2^31)
 * @param avgPrice   média dos preços, arredondada a 2 casas NO BANCO; nula com a coleção vazia
 */
public record ProductStats(
        @Schema(example = "53") long count,
        @Schema(example = "5300") long totalStock,
        @Schema(example = "104.95") BigDecimal avgPrice,
        @Schema(example = "10.00") BigDecimal minPrice,
        @Schema(example = "199.90") BigDecimal maxPrice) {

    /** Coleção vazia: o {@code $group} não produz nenhum documento, nem um com zeros. */
    public static final ProductStats EMPTY = new ProductStats(0, 0, null, null, null);
}
