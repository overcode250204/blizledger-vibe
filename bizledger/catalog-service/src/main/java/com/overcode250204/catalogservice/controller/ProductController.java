package com.overcode250204.catalogservice.controller;

import com.overcode250204.catalogservice.document.ProductDocument;
import com.overcode250204.catalogservice.dto.CreateProductRequest;
import com.overcode250204.catalogservice.dto.CreatePricingTierRequest;
import com.overcode250204.catalogservice.dto.ProductResponse;
import com.overcode250204.catalogservice.dto.PricingTierResponse;
import com.overcode250204.catalogservice.dto.SearchReindexResult;
import com.overcode250204.catalogservice.dto.UpdateProductRequest;
import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.service.IProductSearchService;
import com.overcode250204.catalogservice.service.IProductService;
import com.overcode250204.catalogservice.service.SearchAnalyticsService;
import com.overcode250204.common.web.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.validation.annotation.Validated;

import org.springframework.security.access.prepost.PreAuthorize;
import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
@Validated
@Tag(name = "Products", description = "Product catalog management and Elasticsearch-powered full-text search")
public class ProductController {

    private final IProductService productService;
    private final IProductSearchService productSearchService;
    private final SearchAnalyticsService searchAnalyticsService;

    @GetMapping
    @PreAuthorize("hasAuthority('product:read')")
    @Operation(summary = "List products (PostgreSQL)", description = "Flat list of products owned by the tenant, including inactive listings.")
    public ResponseEntity<ApiResponse<List<ProductResponse>>> getProducts(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        List<ProductResponse> products = productService.getProducts(tenantId);
        return ResponseEntity.ok(ApiResponse.success(products));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<ProductResponse>> getProductById(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id) {
        ProductResponse product = productService.getProductById(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success(product));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('product:read')")
    @Operation(summary = "Full-text search (Elasticsearch)", description = "Search products using Elasticsearch. Supports text queries on name/description/sku and filters on category and price range.")
    public ResponseEntity<ApiResponse<List<ProductDocument>>> searchProducts(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam(required = false) @Size(max = 256) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            Pageable pageable) {

        List<ProductDocument> results = productSearchService.search(
                tenantId.toString(), q, category, status, minPrice, maxPrice, pageable);
        UUID searchEventId = searchAnalyticsService.recordSearch(
                tenantId, q, results.stream().map(ProductDocument::getId).toList());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (searchEventId != null) {
            response.header("X-Search-Event-Id", searchEventId.toString());
        }
        return response.body(ApiResponse.success(results));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('product:write')")
    @Operation(summary = "Create product", description = "Creates a new product and syncs to Elasticsearch index.")
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @Valid @RequestBody CreateProductRequest request) {
        ProductResponse created = productService.createProduct(tenantId, request);
        return ResponseEntity.ok(ApiResponse.success("Product created successfully", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('product:write')")
    @Operation(summary = "Update product", description = "Updates tenant-owned product metadata and publishes a catalog event.")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateProductRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Product updated successfully",
                productService.updateProduct(tenantId, id, request)));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('product:write')")
    public ResponseEntity<ApiResponse<ProductResponse>> activateProduct(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Product activated successfully",
                productService.activateProduct(tenantId, id)));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('product:write')")
    public ResponseEntity<ApiResponse<ProductResponse>> deactivateProduct(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Product deactivated successfully",
                productService.deactivateProduct(tenantId, id)));
    }

    @PostMapping("/{id}/pricing-tiers")
    @PreAuthorize("hasAuthority('product:write')")
    public ResponseEntity<ApiResponse<PricingTierResponse>> addPricingTier(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id,
            @Valid @RequestBody CreatePricingTierRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Pricing tier created successfully",
                productService.addPricingTier(tenantId, id, request)));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('product:write')")
    @Operation(summary = "Update product status", description = "Updates a product's status and syncs state to Elasticsearch.")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProductStatus(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id,
            @RequestBody Map<String, String> body) {
        String status = body.get("status");
        ProductResponse updated = productService.updateStatus(tenantId, id, status);
        return ResponseEntity.ok(ApiResponse.success("Product status updated successfully", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('product:write')")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id) {
        productService.deactivateProduct(tenantId, id);
        return ResponseEntity.ok(ApiResponse.noContent("Product deactivated successfully"));
    }

    @GetMapping({"/{id}/calculate-price", "/{id}/price"})
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> calculatePrice(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id,
            @RequestParam @Min(1) int qty) {
        return ResponseEntity.ok(ApiResponse.success(productService.calculatePrice(tenantId, id, qty)));
    }

    @GetMapping("/autocomplete")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<List<String>>> autocomplete(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam String q) {
        return ResponseEntity.ok(ApiResponse.success(productService.autocomplete(tenantId, q)));
    }

    @GetMapping("/{id}/recommendations")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getRecommendations(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(productService.getRecommendations(tenantId, id)));
    }

    @GetMapping("/search-analytics")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getSearchAnalytics(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(searchAnalyticsService.getAnalytics(tenantId)));
    }

    @PostMapping("/reindex")
    @PreAuthorize("hasAuthority('product:write') and hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<ApiResponse<SearchReindexResult>> triggerReindex(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam String type) {
        if (!Set.of("full", "incremental").contains(type)) {
            throw new InvalidCatalogInputException("type must be 'full' or 'incremental'");
        }
        return ResponseEntity.ok(ApiResponse.success("Search index synchronized successfully",
                productSearchService.reindexTenant(tenantId, type)));
    }
}
