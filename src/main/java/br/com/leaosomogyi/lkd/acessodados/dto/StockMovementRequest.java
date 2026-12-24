package br.com.leaosomogyi.lkd.acessodados.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Corpo de {@code POST /api/products/{id}/stock-movements}. Zero vale: não muda o estoque, só incrementa a versão. */
public record StockMovementRequest(

        @Schema(example = "-3", description = "Quanto somar ao estoque (negativo = saída)")
        @NotNull(message = "delta is required")
        @Min(value = -1000, message = "delta must be between -1000 and 1000")
        @Max(value = 1000, message = "delta must be between -1000 and 1000")
        Integer delta) {
}
