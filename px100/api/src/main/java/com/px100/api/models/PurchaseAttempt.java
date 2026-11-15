package com.px100.api.models;

import java.util.UUID;
import java.time.OffsetDateTime;

public record PurchaseAttempt(
        UUID idempotencyKey,
        String productId,
        String sizeCode,
        int quantity,
        PurchaseStatus status,
        UUID purchaseId,
        Integer httpStatus,
        String responseBody,
        OffsetDateTime createdAt,
        OffsetDateTime completedAt

){}