package com.px100.api.services;

import com.px100.api.dto.InventoryResponse;
import com.px100.api.exceptions.InventoryException;
import com.px100.api.models.Inventory;
import com.px100.api.models.SizeStock;
import com.px100.api.repositories.InventoryRepository;
import com.px100.api.repositories.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
    private static final String PRODUCT_ID = "px100-sneaker";

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;

    public InventoryService(
            ProductRepository productRepository,
            InventoryRepository inventoryRepository
    ) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public InventoryResponse getInventory() {
        var product = productRepository.findById(PRODUCT_ID)
                .orElseThrow(() -> new InventoryException(
                        "The configured product is missing."
                ));

        var inventory = inventoryRepository.findByProductId(PRODUCT_ID);

        if (inventory.isEmpty()) {
            throw new InventoryException(
                    "The configured size inventory is missing."
            );
        }

        var sizes = inventory.stream()
                .map(stock -> new SizeStock(
                        stock.sizeCode(),
                        stock.remaining()
                ))
                .toList();

        int initialQuantity = inventory.stream()
                .mapToInt(Inventory::initialQuantity)
                .sum();

        int remaining = inventory.stream()
                .mapToInt(Inventory::remaining)
                .sum();

        return new InventoryResponse(
                product.id(),
                product.name(),
                product.description(),
                product.colorway(),
                product.imageUrl(),
                product.sizeSystem(),
                initialQuantity,
                remaining,
                sizes
        );
    }
}
