package com.overcode250204.catalogservice.service;

import com.overcode250204.catalogservice.dto.CreatePricingTierRequest;
import com.overcode250204.catalogservice.dto.ProductResponse;
import com.overcode250204.catalogservice.dto.UpdateProductRequest;
import com.overcode250204.catalogservice.entity.Product;
import com.overcode250204.catalogservice.entity.ProductCategory;
import com.overcode250204.catalogservice.entity.ProductPricingTier;
import com.overcode250204.catalogservice.exception.CategoryNotFoundException;
import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.exception.PricingTierAlreadyExistsException;
import com.overcode250204.catalogservice.outbox.OutboxHelper;
import com.overcode250204.catalogservice.repository.ProductCategoryRepository;
import com.overcode250204.catalogservice.repository.ProductPricingTierRepository;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.catalogservice.service.impl.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductCategoryRepository categoryRepository;
    @Mock
    private OutboxHelper outboxHelper;
    @Mock
    private IProductSearchService productSearchService;
    @Mock
    private ProductPricingTierRepository productPricingTierRepository;
    @InjectMocks
    private ProductService productService;

    @Test
    void updateProductNormalizesSkuAndPublishesUpdate() {
        Product product = product();
        UUID categoryId = UUID.randomUUID();
        ProductCategory category = ProductCategory.builder()
                .id(categoryId).tenantId(tenantId).active(true).build();
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product));
        when(productRepository.existsByTenantIdAndSkuAndIdNot(tenantId, "NEW-SKU", productId)).thenReturn(false);
        when(categoryRepository.findByIdAndTenantId(categoryId, tenantId)).thenReturn(Optional.of(category));
        when(productRepository.save(product)).thenReturn(product);

        ProductResponse result = productService.updateProduct(tenantId, productId,
                new UpdateProductRequest(categoryId, " new-sku ", " New Product ", "description", " each ",
                        new BigDecimal("12.50"), "usd"));

        assertEquals("NEW-SKU", result.sku());
        assertEquals("New Product", result.name());
        assertEquals("USD", result.currency());
        assertEquals(categoryId, result.categoryId());
        verify(productSearchService).sync(product);
        verify(outboxHelper).saveEvent(eq("catalog.events"), eq("catalog.product.updated"),
                any(), eq(tenantId), anyMap());
    }

    @Test
    void updateProductRejectsCategoryOwnedByAnotherTenant() {
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product()));
        when(productRepository.existsByTenantIdAndSkuAndIdNot(tenantId, "SKU-1", productId)).thenReturn(false);
        when(categoryRepository.findByIdAndTenantId(any(), eq(tenantId))).thenReturn(Optional.empty());

        assertThrows(CategoryNotFoundException.class, () -> productService.updateProduct(tenantId, productId,
                new UpdateProductRequest(UUID.randomUUID(), "SKU-1", "Name", null, null,
                        BigDecimal.ONE, "USD")));
        verify(productRepository, never()).save(any());
        verifyNoInteractions(outboxHelper, productSearchService);
    }

    @Test
    void activationChangesTenantOwnedProductAndPublishesEvent() {
        Product product = product();
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product));
        when(productRepository.save(product)).thenReturn(product);

        ProductResponse result = productService.activateProduct(tenantId, productId);

        assertTrue(result.active());
        verify(outboxHelper).saveEvent(eq("catalog.events"), eq("catalog.product.activated"),
                any(), eq(tenantId), anyMap());
    }

    @Test
    void addPricingTierPersistsTenantScopedTierAndPublishesEvent() {
        Product product = product();
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product));
        when(productPricingTierRepository.existsByTenantIdAndProductIdAndMinQuantity(tenantId, productId, 10))
                .thenReturn(false);
        when(productPricingTierRepository.save(any(ProductPricingTier.class))).thenAnswer(invocation -> {
            ProductPricingTier tier = invocation.getArgument(0);
            tier.setId(UUID.randomUUID());
            tier.setCreatedAt(OffsetDateTime.now());
            return tier;
        });

        var result = productService.addPricingTier(tenantId, productId,
                new CreatePricingTierRequest(10, new BigDecimal("8.25")));

        assertEquals(tenantId, result.tenantId());
        assertEquals(productId, result.productId());
        assertEquals(10, result.minQuantity());
        assertEquals(new BigDecimal("8.25"), result.unitPrice());
        verify(productSearchService).sync(product);
        verify(outboxHelper).saveEvent(eq("catalog.events"), eq("catalog.product.pricing-tier-created"),
                any(), eq(tenantId), anyMap());
    }

    @Test
    void addPricingTierRejectsDuplicateQuantity() {
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product()));
        when(productPricingTierRepository.existsByTenantIdAndProductIdAndMinQuantity(tenantId, productId, 10))
                .thenReturn(true);

        assertThrows(PricingTierAlreadyExistsException.class, () -> productService.addPricingTier(tenantId,
                productId, new CreatePricingTierRequest(10, BigDecimal.ONE)));
        verify(productPricingTierRepository, never()).save(any());
    }

    @Test
    void calculatePriceRejectsZeroOrNegativeQuantity() {
        assertThrows(InvalidCatalogInputException.class, () -> productService.calculatePrice(tenantId, productId, 0));
        verifyNoInteractions(productRepository, productPricingTierRepository);
    }

    @Test
    void calculatePriceUsesHighestMatchingTenantPricingTier() {
        when(productRepository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product()));
        when(productPricingTierRepository.findByTenantIdAndProductId(tenantId, productId)).thenReturn(List.of(
                ProductPricingTier.builder().tenantId(tenantId).productId(productId).minQuantity(5)
                        .unitPrice(new BigDecimal("9.00")).build(),
                ProductPricingTier.builder().tenantId(tenantId).productId(productId).minQuantity(10)
                        .unitPrice(new BigDecimal("8.25")).build()));

        Map<String, Object> result = productService.calculatePrice(tenantId, productId, 12);

        assertEquals(new BigDecimal("8.25"), result.get("unitPrice"));
        assertEquals(new BigDecimal("99.00"), result.get("total"));
        assertEquals("Qty >= 10", result.get("tier"));
    }

    private Product product() {
        return Product.builder()
                .id(productId)
                .tenantId(tenantId)
                .sku("SKU-1")
                .name("Product")
                .price(new BigDecimal("10.00"))
                .currency("VND")
                .active(false)
                .build();
    }
}
