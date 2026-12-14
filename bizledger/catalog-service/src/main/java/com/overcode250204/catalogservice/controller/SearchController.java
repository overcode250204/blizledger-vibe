package com.overcode250204.catalogservice.controller;

import com.overcode250204.catalogservice.exception.InvalidCatalogInputException;
import com.overcode250204.catalogservice.dto.SearchClickRequest;
import com.overcode250204.catalogservice.dto.SearchReindexJobResponse;
import com.overcode250204.catalogservice.service.IProductSearchService;
import com.overcode250204.catalogservice.service.SearchAnalyticsService;
import com.overcode250204.catalogservice.service.SearchReindexJobService;
import com.overcode250204.common.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SearchController {
    private static final Set<String> REINDEX_TYPES = Set.of("full", "incremental");

    private final SearchAnalyticsService searchAnalyticsService;
    private final SearchReindexJobService reindexJobService;

    @GetMapping("/analytics")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getSearchAnalytics(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        return ResponseEntity.ok(ApiResponse.success(searchAnalyticsService.getAnalytics(tenantId)));
    }

    @PostMapping("/clicks")
    @PreAuthorize("hasAuthority('product:read')")
    public ResponseEntity<Void> recordSearchClick(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @Valid @RequestBody SearchClickRequest request) {
        searchAnalyticsService.recordClick(tenantId, request.searchEventId(), request.productId());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @PostMapping("/reindex")
    @PreAuthorize("hasAuthority('product:write') and hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<ApiResponse<SearchReindexJobResponse>> triggerReindex(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestParam String type) {
        if (!REINDEX_TYPES.contains(type)) {
            throw new InvalidCatalogInputException("type must be 'full' or 'incremental'");
        }
        SearchReindexJobResponse result = reindexJobService.create(tenantId, type);
        return ResponseEntity.accepted().body(ApiResponse.success("Search reindex job queued", result));
    }

    @GetMapping("/reindex/jobs/{jobId}")
    @PreAuthorize("hasAuthority('product:write') and hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<ApiResponse<SearchReindexJobResponse>> getReindexJob(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.success(reindexJobService.get(tenantId, jobId)));
    }

    @PostMapping("/reindex/jobs/{jobId}/resume")
    @PreAuthorize("hasAuthority('product:write') and hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<ApiResponse<SearchReindexJobResponse>> resumeReindexJob(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @PathVariable UUID jobId) {
        return ResponseEntity.accepted().body(ApiResponse.success("Search reindex job resumed",
                reindexJobService.resume(tenantId, jobId)));
    }
}
