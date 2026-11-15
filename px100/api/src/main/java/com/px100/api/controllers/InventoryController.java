package com.px100.api.controllers;

import com.px100.api.dto.InventoryResponse;
import com.px100.api.services.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${api.base-path}")
@Tag(name = "Inventory")
public class InventoryController {
    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/inventory")
    @Operation(
            summary = "Get sneaker inventory",
            description = "Returns product details and stock by size. "
                    + "Availability does not reserve a pair."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Inventory retrieved successfully"
    )
    @ApiResponse(
            responseCode = "503",
            description = "Inventory is temporarily unavailable"
    )
    public ResponseEntity<InventoryResponse> getInventory() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(inventoryService.getInventory());
    }
}
