package com.overcode250204.reportingservice.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record DashboardResponse(
        List<CurrencyAmount> revenueToday,
        List<RevenueTrendPoint> revenueTrend,
        List<OrderStatusCount> ordersByStatus,
        Long lowStockCount,
        Long pendingApprovals,
        Long activeReservations,
        Long p95LatencyMs,
        Long tracesLast24h,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate from,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate to,
        @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime dataAsOf,
        List<String> unavailableMetrics) {
}
