package com.overcode250204.orderservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record OrderApprovalEntry(int level, UUID approverUserId, String approverRole, OffsetDateTime approvedAt) { }
