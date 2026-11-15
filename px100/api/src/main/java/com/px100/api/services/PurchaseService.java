package com.px100.api.services;


import com.px100.api.dto.BuyRequest;
import com.px100.api.dto.BuyResponse;
import com.px100.api.dto.ErrorResponse;
import com.px100.api.exceptions.PurchaseException;
import com.px100.api.models.PurchaseAttempt;
import com.px100.api.models.PurchaseStatus;
import com.px100.api.repositories.InventoryRepository;
import com.px100.api.repositories.ProductRepository;
import com.px100.api.repositories.PurchaseAttemptRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;
/*
The transaction ties together claiming the key, decrementing stock, and recording the outcome. Any failure before commit rolls everything back. A repeated key with the same payload returns its original outcome without decrementing again.

JsonMapper is supplied by Spring Boot 4’s Jackson integration; no configuration class is needed.
*
 */
@Service
public class PurchaseService {
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final PurchaseAttemptRepository purchaseAttemptRepository;
    private final JsonMapper jsonMapper;

    public PurchaseService(
            ProductRepository productRepository,
            InventoryRepository inventoryRepository,
            PurchaseAttemptRepository purchaseAttemptRepository,
            JsonMapper jsonMapper
    ) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.purchaseAttemptRepository = purchaseAttemptRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            timeout = 10,
            rollbackFor = Exception.class
    )
    public PurchaseAttempt buy(
            UUID idempotencyKey,
            BuyRequest request
    ) {
        validateRequest(idempotencyKey, request);

        var existing = purchaseAttemptRepository.findByKey(idempotencyKey);

        if (existing.isPresent()) {
            return replay(existing.get(), request);
        }

        validateSelection(request);

        boolean claimed = purchaseAttemptRepository.claim(
                idempotencyKey,
                request.productId(),
                request.size(),
                request.quantity()
        );

        if (!claimed) {
            return replay(findRecordedAttempt(idempotencyKey), request);
        }

        var remaining = inventoryRepository.decrementIfAvailable(
                request.productId(),
                request.size()
        );

        if (remaining.isPresent()) {
            UUID purchaseId = UUID.randomUUID();

            var response = new BuyResponse(
                    purchaseId,
                    request.productId(),
                    request.size(),
                    request.quantity(),
                    remaining.get()
            );

            purchaseAttemptRepository.complete(
                    idempotencyKey,
                    PurchaseStatus.SUCCESS,
                    purchaseId,
                    HttpStatus.CREATED.value(),
                    jsonMapper.writeValueAsString(response)
            );
        } else {
            var response = new ErrorResponse(
                    "SIZE_SOLD_OUT",
                    "The selected size is sold out."
            );

            purchaseAttemptRepository.complete(
                    idempotencyKey,
                    PurchaseStatus.SIZE_SOLD_OUT,
                    null,
                    HttpStatus.CONFLICT.value(),
                    jsonMapper.writeValueAsString(response)
            );
        }

        return findRecordedAttempt(idempotencyKey);
    }

    private void validateRequest(
            UUID idempotencyKey,
            BuyRequest request
    ) {
        if (idempotencyKey == null
                || request == null
                || request.productId() == null
                || request.productId().isBlank()
                || request.productId().length() > 100
                || request.size() == null
                || request.size().isBlank()
                || request.size().length() > 20
                || request.quantity() == null
                || request.quantity() != 1) {
            throw new PurchaseException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REQUEST",
                    "Provide a valid product, size, and quantity of one."
            );
        }
    }

    private void validateSelection(BuyRequest request) {
        productRepository.findById(request.productId())
                .orElseThrow(() -> new PurchaseException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PRODUCT",
                        "The requested product does not exist."
                ));

        boolean sizeExists = inventoryRepository
                .findByProductId(request.productId())
                .stream()
                .anyMatch(stock -> stock.sizeCode().equals(request.size()));

        if (!sizeExists) {
            throw new PurchaseException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SIZE",
                    "The selected size does not exist."
            );
        }
    }

    private PurchaseAttempt replay(
            PurchaseAttempt attempt,
            BuyRequest request
    ) {
        boolean sameRequest =
                attempt.productId().equals(request.productId())
                        && attempt.sizeCode().equals(request.size())
                        && attempt.quantity() == request.quantity();

        if (!sameRequest) {
            throw new PurchaseException(
                    HttpStatus.CONFLICT,
                    "IDEMPOTENCY_KEY_CONFLICT",
                    "This key belongs to a different purchase attempt."
            );
        }

        return requireCompleted(attempt);
    }

    private PurchaseAttempt findRecordedAttempt(UUID idempotencyKey) {
        var attempt = purchaseAttemptRepository.findByKey(idempotencyKey)
                .orElseThrow(() -> new PurchaseException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SERVICE_UNAVAILABLE",
                        "Retry using the same purchase key."
                ));

        return requireCompleted(attempt);
    }

    private PurchaseAttempt requireCompleted(PurchaseAttempt attempt) {
        if (attempt.status() == PurchaseStatus.IN_PROGRESS
                || attempt.httpStatus() == null
                || attempt.responseBody() == null) {
            throw new PurchaseException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "SERVICE_UNAVAILABLE",
                    "The purchase outcome is not available yet. Retry with the same key."
            );
        }

        return attempt;
    }
}
