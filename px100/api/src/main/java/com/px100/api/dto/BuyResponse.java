package com.px100.api.dto;

import java.util.UUID;

public record BuyResponse (
        UUID purchaseId,
        String productId,
        String size,
        int quantity,
        int sizeRemainingAfterPurchase
)
{
}
