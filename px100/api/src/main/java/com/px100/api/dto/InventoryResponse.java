package com.px100.api.dto;
import com.px100.api.models.SizeStock;

import java.util.List;

public record InventoryResponse(
        String productId,
        String name,
        String description,
        String colorway,
        String imageUrl,
        String sizeSystem,
        int initialQuantity,
        int remaining,
        List<SizeStock> sizes
) {
    public InventoryResponse {
        sizes = List.copyOf(sizes);
    }
}