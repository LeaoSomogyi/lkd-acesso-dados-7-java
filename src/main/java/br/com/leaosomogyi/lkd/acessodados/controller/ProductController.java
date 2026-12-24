package br.com.leaosomogyi.lkd.acessodados.controller;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import br.com.leaosomogyi.lkd.acessodados.config.OpenApiConfig;
import br.com.leaosomogyi.lkd.acessodados.domain.ProductStats;
import br.com.leaosomogyi.lkd.acessodados.dto.ProductRequest;
import br.com.leaosomogyi.lkd.acessodados.dto.ProductResponse;
import br.com.leaosomogyi.lkd.acessodados.dto.ProductUpdateRequest;
import br.com.leaosomogyi.lkd.acessodados.dto.StockMovementRequest;
import br.com.leaosomogyi.lkd.acessodados.repository.ProductFilter;
import br.com.leaosomogyi.lkd.acessodados.service.ProductService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Catálogo de produtos. O {@link Pageable} chega pronto da query string: o {@code PageableHandlerMethodArgumentResolver} lê
 * {@code page}, {@code size} e {@code sort}, aplica o padrão e o teto ({@code spring.data.web.pageable.max-page-size}) e
 * nunca responde 400: valor estranho vira o padrão. No .NET, o {@code PageRequestParser} escreve essas regras à mão.
 * <p>
 * As rotas literais ({@code /search}, {@code /stats}...) convivem com {@code /{id}}: o segmento literal sempre vence a
 * variável, em qualquer ordem de declaração.
 * <p>
 * Não coloque {@code @Validated} na classe: ele tira do MVC a validação dos parâmetros, e o 400 vira 500 (post #6).
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    // ------------------------------------------------------------------------------------ leitura

    @GetMapping
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "sort por um campo fora da lista",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public PagedModel<ProductResponse> list(
            // O springdoc lê o @ParameterObject e documenta page, size e sort; sem ele, apareceria um objeto "pageable".
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.findAll(pageable);
    }

    @GetMapping("/search")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Parâmetro inválido (extensão errors)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public PagedModel<ProductResponse> search(
            @RequestParam(name = "q", required = false)
            @Size(max = 100, message = "q must have at most 100 characters")
            String q,

            @RequestParam(name = "minPrice", required = false)
            @DecimalMin(value = "0", message = "minPrice must be greater than or equal to 0")
            BigDecimal minPrice,

            @RequestParam(name = "maxPrice", required = false)
            @DecimalMin(value = "0", message = "maxPrice must be greater than or equal to 0")
            BigDecimal maxPrice,

            @RequestParam(name = "inStock", required = false)
            Boolean inStock,

            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.search(new ProductFilter(q, minPrice, maxPrice, inStock), pageable);
    }

    @GetMapping("/by-sku/{sku}")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Nenhum produto com este SKU",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ProductResponse getBySku(@PathVariable("sku") String sku) {
        return service.findBySku(sku);
    }

    /** Até 20 produtos com estoque ABAIXO de {@code threshold}, do menor estoque para o maior. */
    @GetMapping("/low-stock")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "threshold fora de [0, 100000]",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public List<ProductResponse> lowStock(
            @RequestParam(name = "threshold", defaultValue = "5")
            @Min(value = 0, message = "threshold must be between 0 and 100000")
            @Max(value = 100000, message = "threshold must be between 0 and 100000")
            int threshold) {
        return service.findLowStock(threshold);
    }

    @GetMapping("/stats")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public ProductStats stats() {
        return service.stats();
    }

    @GetMapping("/{id}")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Produto inexistente (ou id que não é um ObjectId)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ProductResponse get(@PathVariable("id") String id) {
        return service.findById(id);
    }

    // ------------------------------------------------------------------------------------ escrita

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.API_KEY_SCHEME)
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos (extensão errors) ou JSON inválido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Header X-Api-Key ausente ou errado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "SKU já existe (extensão sku)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductRequest request) {
        ProductResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.API_KEY_SCHEME)
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Campos inválidos (extensão errors) ou JSON inválido",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Header X-Api-Key ausente ou errado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Produto inexistente",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A versão mudou (extensão expectedVersion) ou o SKU é de outro produto (extensão sku)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ProductResponse update(@PathVariable("id") String id, @Valid @RequestBody ProductUpdateRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/stock-movements")
    @SecurityRequirement(name = OpenApiConfig.API_KEY_SCHEME)
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "delta ausente ou fora de [-1000, 1000]",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Header X-Api-Key ausente ou errado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Produto inexistente",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "O estoque sairia de 0..100000 (extensões stock e delta)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ProductResponse moveStock(@PathVariable("id") String id, @Valid @RequestBody StockMovementRequest request) {
        return service.moveStock(id, request.delta());
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.API_KEY_SCHEME)
    @ApiResponse(responseCode = "204", description = "No Content")
    @ApiResponse(responseCode = "401", description = "Header X-Api-Key ausente ou errado",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Produto inexistente",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> delete(@PathVariable("id") String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
