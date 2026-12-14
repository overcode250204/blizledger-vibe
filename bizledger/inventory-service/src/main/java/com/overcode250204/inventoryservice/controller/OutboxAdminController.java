package com.overcode250204.inventoryservice.controller;

import com.overcode250204.common.messaging.OutboxFailedEventResponse;
import com.overcode250204.common.messaging.OutboxReplayResponse;
import com.overcode250204.common.web.ApiResponse;
import com.overcode250204.inventoryservice.outbox.OutboxEvent;
import com.overcode250204.inventoryservice.outbox.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/outbox")
@RequiredArgsConstructor
public class OutboxAdminController {
    private final OutboxEventRepository repository;

    @GetMapping("/failed")
    @PreAuthorize("hasAuthority('messaging:replay') and hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<OutboxFailedEventResponse>>> listFailed(
            @RequestHeader("X-Tenant-Id") UUID tenantId) {
        List<OutboxFailedEventResponse> events = repository
                .findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, "FAILED", PageRequest.of(0, 100))
                .stream().map(OutboxAdminController::toResponse).toList();
        return ResponseEntity.ok(ApiResponse.success(events));
    }

    @PostMapping("/{eventId}/replay")
    @PreAuthorize("hasAuthority('messaging:replay') and hasAnyRole('OWNER', 'ADMIN')")
    @Transactional
    public ResponseEntity<ApiResponse<OutboxReplayResponse>> replay(
            @RequestHeader("X-Tenant-Id") UUID tenantId,
            @RequestHeader("X-User-Id") UUID actorId,
            @PathVariable String eventId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int changed = repository.replayFailedEvent(eventId, tenantId, actorId, now);
        if (changed != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Failed event not found for this tenant");
        }
        OutboxEvent replayed = repository.findByTenantIdAndEventId(tenantId, eventId).orElseThrow();
        return ResponseEntity.accepted().body(ApiResponse.success("Outbox event queued for replay",
                new OutboxReplayResponse(eventId, replayed.getStatus(), replayed.getReplayCount(), now)));
    }

    private static OutboxFailedEventResponse toResponse(OutboxEvent event) {
        return new OutboxFailedEventResponse(event.getEventId(), event.getEventType(), event.getTopic(),
                event.getRetryCount(), event.getReplayCount(), event.getLastError(), event.getCreatedAt(),
                event.getLastReplayedAt());
    }
}
