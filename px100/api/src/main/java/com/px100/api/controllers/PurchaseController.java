package com.px100.api.controllers;

import com.px100.api.dto.BuyRequest;
import com.px100.api.exceptions.PurchaseException;
import com.px100.api.services.PurchaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("${api.base-path}")
@Tag(name = "Purchases")
public class PurchaseController {
    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    @PostMapping(
            value = "/buy",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @Operation(
            summary = "Simulate purchasing one pair",
            description = "Use a new UUID for each purchase intent. "
                    + "Reuse the same key and request body when retrying."
    )
    @ApiResponse(responseCode = "201", description = "Purchase confirmed or replayed")
    @ApiResponse(responseCode = "400", description = "Invalid request")
    @ApiResponse(responseCode = "409", description = "Size sold out or key conflict")
    @ApiResponse(responseCode = "503", description = "Temporarily unavailable")
    public ResponseEntity<String> buy(
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody BuyRequest request
    ) {
        var attempt = purchaseService.buy(parseKey(key), request);

        return ResponseEntity
                .status(attempt.httpStatus())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(attempt.responseBody());
    }

    private UUID parseKey(String key) {
        if (!key.matches(
                "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
        )) {
            throw new PurchaseException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REQUEST",
                    "Idempotency-Key must be a valid UUID."
            );
        }

        return UUID.fromString(key);
    }
}
