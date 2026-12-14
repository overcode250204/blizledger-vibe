package com.overcode250204.catalogservice.service.impl;

import com.overcode250204.catalogservice.document.ProductDocument;
import com.overcode250204.catalogservice.dto.SearchReindexResult;
import com.overcode250204.catalogservice.elasticsearch.ProductSearchRepository;
import com.overcode250204.catalogservice.entity.Product;
import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.catalogservice.repository.ProductPricingTierRepository;
import com.overcode250204.catalogservice.service.IProductSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.elasticsearch.core.query.Criteria;
import org.springframework.data.elasticsearch.core.query.CriteriaQuery;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductSearchService implements IProductSearchService {
    private static final int REINDEX_PAGE_SIZE = 500;

    private final ProductSearchRepository searchRepository;
    private final ElasticsearchOperations elasticsearchOperations;
    private final ProductPricingTierRepository pricingTierRepository;
    private final ProductRepository productRepository;

    @Override
    public void sync(Product product) {
        try {
            ProductDocument document = toDocument(product);
            searchRepository.save(document);
            log.debug("[ProductSearch] Synced product id={} status={} tiers={}",
                    product.getId(), document.getStatus(), document.getPricingTiers().size());
        } catch (Exception e) {
            log.warn("[ProductSearch] Failed to sync product {} to Elasticsearch", product.getId(), e);
        }
    }

    @Override
    public SearchReindexResult reindexTenant(UUID tenantId, String type) {
        if (!Set.of("full", "incremental").contains(type)) {
            throw new InvalidCatalogInputException("type must be 'full' or 'incremental'");
        }
        long startedAt = System.nanoTime();
        Map<String, ProductDocument> existingById = new HashMap<>();
        int indexedPageNumber = 0;
        Page<ProductDocument> indexedPage;
        do {
            indexedPage = searchRepository.findByTenantId(
                    tenantId.toString(), PageRequest.of(indexedPageNumber++, REINDEX_PAGE_SIZE));
            indexedPage.getContent().forEach(document -> existingById.put(document.getId(), document));
        } while (!indexedPage.isLast());

        int indexedCount = 0;
        int productPageNumber = 0;
        Page<Product> productPage;
        do {
            productPage = productRepository.findByTenantId(tenantId,
                    PageRequest.of(productPageNumber++, REINDEX_PAGE_SIZE, Sort.by("id").ascending()));
            List<ProductDocument> changedDocuments = new ArrayList<>();
            for (Product product : productPage.getContent()) {
                ProductDocument current = toDocument(product);
                ProductDocument indexed = existingById.remove(current.getId());
                if ("full".equals(type) || !sameContent(indexed, current)) {
                    changedDocuments.add(current);
                }
            }
            if (!changedDocuments.isEmpty()) {
                // Reindex failures propagate so the endpoint cannot report false success.
                searchRepository.saveAll(changedDocuments);
                indexedCount += changedDocuments.size();
            }
        } while (!productPage.isLast());

        List<ProductDocument> staleDocuments = new ArrayList<>(existingById.values());
        if (!staleDocuments.isEmpty()) {
            searchRepository.deleteAll(staleDocuments);
        }
        long durationMillis = (System.nanoTime() - startedAt) / 1_000_000;
        return new SearchReindexResult(
                UUID.randomUUID().toString(), type, "completed", indexedCount, staleDocuments.size(), durationMillis);
    }

    @Override
    public List<ProductDocument> search(
            String tenantId,
            String q,
            String categoryId,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Pageable pageable) {
        return search(tenantId, q, categoryId, null, minPrice, maxPrice, pageable);
    }

    @Override
    public List<ProductDocument> search(
            String tenantId,
            String q,
            String categoryId,
            String status,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Pageable pageable) {

        // Always filter by tenant and active-only products
        Criteria criteria = new Criteria("tenant_id").is(tenantId)
                .and(new Criteria("is_active").is(true));

        // Full-text match across name and description
        if (q != null && !q.isBlank()) {
            Criteria textCriteria = new Criteria("name").contains(q)
                    .or(new Criteria("description").contains(q))
                    .or(new Criteria("sku").is(q));
            criteria = criteria.and(textCriteria);
        }

        // Exact category filter
        if (categoryId != null && !categoryId.isBlank() && !categoryId.equalsIgnoreCase("all"))  {
            criteria = criteria.and(new Criteria("category_id").is(categoryId));
        }

        if (status != null && !status.isBlank() && !status.equalsIgnoreCase("all")) {
            criteria = criteria.and(new Criteria("status").is(status.toLowerCase(java.util.Locale.ROOT)));
        }

        // Price range
        if (minPrice != null) {
            criteria = criteria.and(new Criteria("base_price").greaterThanEqual(minPrice.doubleValue()));
        }
        if (maxPrice != null) {
            criteria = criteria.and(new Criteria("base_price").lessThanEqual(maxPrice.doubleValue()));
        }

        CriteriaQuery query = new CriteriaQuery(criteria).setPageable(pageable);
        SearchHits<ProductDocument> hits = elasticsearchOperations.search(query, ProductDocument.class);

        log.debug("[ProductSearch] Found {} results | tenantId={} q={}", hits.getTotalHits(), tenantId, q);
        return hits.stream().map(SearchHit::getContent).toList();
    }

    ProductDocument toDocument(Product product) {
        List<ProductDocument.PricingTierDocument> tierDocuments = pricingTierRepository
                .findByTenantIdAndProductId(product.getTenantId(), product.getId())
                .stream()
                .map(tier -> ProductDocument.PricingTierDocument.builder()
                        .id(tier.getId().toString())
                        .minQty(tier.getMinQuantity())
                        .unitPrice(tier.getUnitPrice())
                        .label("Qty >= " + tier.getMinQuantity())
                        .build())
                .collect(Collectors.toList());
        String status = product.isActive() ? "active" : "inactive";
        return ProductDocument.builder()
                .id(product.getId().toString())
                .tenantId(product.getTenantId().toString())
                .categoryId(product.getCategoryId() == null ? null : product.getCategoryId().toString())
                .sku(product.getSku())
                .name(product.getName())
                .description(product.getDescription())
                .unit(product.getUnit())
                .basePrice(product.getPrice())
                .currency(product.getCurrency())
                .active(product.isActive())
                .status(status)
                .pricingTiers(tierDocuments)
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }

    boolean sameContent(ProductDocument left, ProductDocument right) {
        return left != null
                && Objects.equals(left.getTenantId(), right.getTenantId())
                && Objects.equals(left.getCategoryId(), right.getCategoryId())
                && Objects.equals(left.getSku(), right.getSku())
                && Objects.equals(left.getName(), right.getName())
                && Objects.equals(left.getDescription(), right.getDescription())
                && Objects.equals(left.getUnit(), right.getUnit())
                && sameAmount(left.getBasePrice(), right.getBasePrice())
                && Objects.equals(left.getCurrency(), right.getCurrency())
                && left.isActive() == right.isActive()
                && Objects.equals(left.getStatus(), right.getStatus())
                && sameTime(left.getCreatedAt(), right.getCreatedAt())
                && sameTime(left.getUpdatedAt(), right.getUpdatedAt())
                && tierSignature(left.getPricingTiers()).equals(tierSignature(right.getPricingTiers()));
    }

    private boolean sameAmount(BigDecimal left, BigDecimal right) {
        return left == null ? right == null : right != null && left.compareTo(right) == 0;
    }

    private boolean sameTime(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }

    private Map<String, String> tierSignature(List<ProductDocument.PricingTierDocument> tiers) {
        if (tiers == null || tiers.isEmpty()) return Map.of();
        Map<String, String> signature = new TreeMap<>();
        for (ProductDocument.PricingTierDocument tier : tiers) {
            String unitPrice = tier.getUnitPrice() == null
                    ? ""
                    : tier.getUnitPrice().stripTrailingZeros().toPlainString();
            signature.put(tier.getId(), tier.getMinQty() + ":" + unitPrice + ":" + tier.getLabel());
        }
        return signature;
    }
}
