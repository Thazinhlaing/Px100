package com.px100.api.models;

public record Inventory(
        String productId,
        String sizeCode,
        int initialQuantity,
        int remaining
){}