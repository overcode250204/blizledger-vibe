package com.overcode250204.catalogservice.service.impl;

import com.overcode250204.catalogservice.dto.CreateProductRequest;
import com.overcode250204.catalogservice.dto.CreatePricingTierRequest;
import com.overcode250204.catalogservice.dto.ProductResponse;
import com.overcode250204.catalogservice.dto.PricingTierResponse;
import com.overcode250204.catalogservice.dto.UpdateProductRequest;
import com.overcode250204.catalogservice.entity.Product;
import com.overcode250204.catalogservice.entity.ProductPricingTier;
import com.overcode250204.catalogservice.entity.ProductCategory;
import com.overcode250204.catalogservice.outbox.OutboxHelper;
import com.overcode250204.catalogservice.repository.ProductCategoryRepository;
import com.overcode250204.catalogservice.repository.ProductPricingTierRepository;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.catalogservice.service.IProductSearchService;
import com.overcode250204.catalogservice.service.IProductService;
import com.overcode250204.catalogservice.exception.CategoryNotFoundException;
import com.overcode250204.catalogservice.exception.ProductNotFoundException;
import com.overcode250204.catalogservice.exception.PricingTierAlreadyExistsException;
import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.exception.SkuAlreadyExistsException;
import com.overcode250204.common.annotation.AuditLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductService implements IProductService {

    private final ProductRepository productRepository;
    private final ProductCategoryRepository categoryRepository;
    private final OutboxHelper outboxHelper;
    private final IProductSearchService productSearchService;
    private final ProductPricingTierRepository productPricingTierRepository;

    @Value("${spring.application.name}")
    private String applicationName;

    @Override
    @Transactional(readOnly = true)
    public List<ProductResponse> getProducts(UUID tenantId) {
        return productRepository.findByTenantId(tenantId)
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "products", key = "#tenantId.toString() + ':' + #id.toString()", unless = "#result == null")
    public ProductResponse getProductById(UUID tenantId, UUID id) {
        log.info("Fetching product {} directly from database", id);
        return productRepository.findByIdAndTenantId(id, tenantId)
                .map(this::mapToResponse)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_CREATED", resource = "product")
    public ProductResponse createProduct(UUID tenantId, CreateProductRequest request) {
        String sku = normalizeSku(request.sku());
        if (productRepository.existsByTenantIdAndSku(tenantId, sku)) {
            throw new SkuAlreadyExistsException(sku);
        }

        UUID categoryId = validateCategory(tenantId, request.categoryId());

        Product product = Product.builder()
                .tenantId(tenantId)
                .categoryId(categoryId)
                .sku(sku)
                .name(request.name().trim())
                .description(request.description())
                .unit(request.unit())
                .price(request.price())
                .currency(request.currency() != null ? request.currency().trim().toUpperCase() : "VND")
                .active(true)
                .build();

        Product saved = productRepository.save(product);

        // ── Sync to Elasticsearch (fire-and-forget) ───────────────────────────
        productSearchService.sync(saved);

        // Transactional Outbox Event publish
        saveOutboxEvent(tenantId, "catalog.product.created", saved.getId(), Map.of(
                "productId", saved.getId().toString(),
                "sku", saved.getSku(),
                "name", saved.getName(),
                "price", saved.getPrice().doubleValue(),
                "currency", saved.getCurrency(),
                "tenantId", tenantId.toString()));

        return mapToResponse(saved);
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_UPDATED", resource = "product")
    @CacheEvict(value = "products", key = "#tenantId.toString() + ':' + #id.toString()", beforeInvocation = true)
    public ProductResponse updateProduct(UUID tenantId, UUID id, UpdateProductRequest request) {
        Product product = productRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ProductNotFoundException(id));
        String sku = normalizeSku(request.sku());
        if (productRepository.existsByTenantIdAndSkuAndIdNot(tenantId, sku, id)) {
            throw new SkuAlreadyExistsException(sku);
        }

        product.setCategoryId(validateCategory(tenantId, request.categoryId()));
        product.setSku(sku);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setUnit(request.unit() == null ? null : request.unit().trim());
        product.setPrice(request.price());
        if (request.currency() != null) {
            product.setCurrency(request.currency().trim().toUpperCase());
        }

        Product saved = productRepository.save(product);
        syncAndPublish(tenantId, saved, "catalog.product.updated");
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_DEACTIVATED", resource = "product")
    @CacheEvict(value = "products", key = "#tenantId.toString() + ':' + #id.toString()", beforeInvocation = true)
    public ProductResponse deactivateProduct(UUID tenantId, UUID id) {
        return setProductActive(tenantId, id, false);
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_ACTIVATED", resource = "product")
    @CacheEvict(value = "products", key = "#tenantId.toString() + ':' + #id.toString()", beforeInvocation = true)
    public ProductResponse activateProduct(UUID tenantId, UUID id) {
        return setProductActive(tenantId, id, true);
    }

    private ProductResponse setProductActive(UUID tenantId, UUID id, boolean active) {
        Product product = productRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ProductNotFoundException(id));

        product.setActive(active);
        Product saved = productRepository.save(product);
        syncAndPublish(tenantId, saved, active ? "catalog.product.activated" : "catalog.product.deactivated");
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_PRICING_TIER_CREATED", resource = "product")
    public PricingTierResponse addPricingTier(UUID tenantId, UUID productId, CreatePricingTierRequest request) {
        if (request.minQuantity() < 1 || request.unitPrice() == null || request.unitPrice().signum() < 0) {
            throw new InvalidCatalogInputException("Minimum quantity must be positive and unit price cannot be negative");
        }
        Product product = productRepository.findByIdAndTenantId(productId, tenantId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
        if (productPricingTierRepository.existsByTenantIdAndProductIdAndMinQuantity(
                tenantId, productId, request.minQuantity())) {
            throw new PricingTierAlreadyExistsException(request.minQuantity());
        }

        ProductPricingTier tier = ProductPricingTier.builder()
                .tenantId(tenantId)
                .productId(productId)
                .minQuantity(request.minQuantity())
                .unitPrice(request.unitPrice())
                .build();
        ProductPricingTier saved = productPricingTierRepository.save(tier);
        productSearchService.sync(product);
        saveOutboxEvent(tenantId, "catalog.product.pricing-tier-created", productId, Map.of(
                "productId", productId.toString(),
                "pricingTierId", saved.getId().toString(),
                "minQuantity", saved.getMinQuantity(),
                "unitPrice", saved.getUnitPrice(),
                "tenantId", tenantId.toString()));
        return mapToPricingTierResponse(saved);
    }

    private void saveOutboxEvent(UUID tenantId, String eventType, UUID entityId, Map<String, Object> data) {
        outboxHelper.saveEvent("catalog.events", eventType, applicationName, tenantId, data);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> calculatePrice(UUID tenantId, UUID id, int qty) {
        if (qty < 1) {
            throw new InvalidCatalogInputException("Quantity must be greater than zero");
        }
        ProductResponse product = getProductById(tenantId, id);
        List<ProductPricingTier> tiers = productPricingTierRepository.findByTenantIdAndProductId(tenantId, id);

        BigDecimal unitPrice = product.price();
        String tierLabel = "Base Price";

        Optional<ProductPricingTier> activeTier = tiers.stream()
                .filter(t -> qty >= t.getMinQuantity())
                .max(Comparator.comparingInt(ProductPricingTier::getMinQuantity));

        if (activeTier.isPresent()) {
            unitPrice = activeTier.get().getUnitPrice();
            tierLabel = "Qty >= " + activeTier.get().getMinQuantity();
        }

        BigDecimal total = unitPrice.multiply(BigDecimal.valueOf(qty));
        return Map.of(
                "unitPrice", unitPrice,
                "total", total,
                "tier", tierLabel);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> autocomplete(UUID tenantId, String q) {
        if (q == null || q.isBlank()) return List.of();
        return productRepository.findAutocompleteSuggestions(
                tenantId, q.trim(), org.springframework.data.domain.PageRequest.of(0, 10));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getRecommendations(UUID tenantId, UUID id) {
        Product source = productRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ProductNotFoundException(id));
        List<Product> candidates = new ArrayList<>(source.getCategoryId() == null
                ? productRepository.findTop5ByTenantIdAndActiveTrueAndIdNotOrderByUpdatedAtDesc(tenantId, id)
                : productRepository.findTop5ByTenantIdAndCategoryIdAndActiveTrueAndIdNotOrderByUpdatedAtDesc(
                        tenantId, source.getCategoryId(), id));
        if (candidates.size() < 5) {
            var recommendedIds = candidates.stream().map(Product::getId).collect(Collectors.toSet());
            recommendedIds.add(id);
            productRepository.findTop5ByTenantIdAndActiveTrueAndIdNotOrderByUpdatedAtDesc(tenantId, id).stream()
                    .filter(product -> !recommendedIds.contains(product.getId()))
                    .limit(5 - candidates.size())
                    .forEach(candidates::add);
        }
        return candidates.stream().map(product -> Map.<String, Object>of(
                "id", product.getId().toString(),
                "name", product.getName(),
                "sku", product.getSku(),
                "price", product.getPrice(),
                "currency", product.getCurrency())).toList();
    }

    @Override
    @Transactional
    @AuditLog(action = "PRODUCT_STATUS_UPDATED", resource = "product")
    @CacheEvict(value = "products", key = "#tenantId.toString() + ':' + #id.toString()", beforeInvocation = true)
    public ProductResponse updateStatus(UUID tenantId, UUID id, String status) {
        if (!"active".equalsIgnoreCase(status) && !"inactive".equalsIgnoreCase(status)) {
            throw new InvalidCatalogInputException("Product status must be active or inactive");
        }
        return setProductActive(tenantId, id, "active".equalsIgnoreCase(status));
    }

    private UUID validateCategory(UUID tenantId, UUID categoryId) {
        if (categoryId == null) {
            return null;
        }
        return categoryRepository.findByIdAndTenantId(categoryId, tenantId)
                .filter(ProductCategory::isActive)
                .map(ProductCategory::getId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
    }

    private String normalizeSku(String sku) {
        return sku.trim().toUpperCase();
    }

    private void syncAndPublish(UUID tenantId, Product product, String eventType) {
        productSearchService.sync(product);
        saveOutboxEvent(tenantId, eventType, product.getId(), Map.of(
                "productId", product.getId().toString(),
                "sku", product.getSku(),
                "name", product.getName(),
                "price", product.getPrice(),
                "currency", product.getCurrency(),
                "tenantId", tenantId.toString()));
    }

    private PricingTierResponse mapToPricingTierResponse(ProductPricingTier tier) {
        return new PricingTierResponse(tier.getId(), tier.getTenantId(), tier.getProductId(),
                tier.getMinQuantity(), tier.getUnitPrice(), tier.getCreatedAt(), tier.getUpdatedAt());
    }

    private ProductResponse mapToResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getTenantId(),
                product.getCategoryId(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getUnit(),
                product.getPrice(),
                product.getCurrency(),
                product.isActive(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }
}
