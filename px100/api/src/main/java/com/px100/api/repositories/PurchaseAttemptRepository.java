package com.px100.api.repositories;

import com.px100.api.models.PurchaseAttempt;
import com.px100.api.models.PurchaseStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PurchaseAttemptRepository {
    private final JdbcClient jdbcClient;

    public PurchaseAttemptRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<PurchaseAttempt> findByKey(UUID idempotencyKey) {
        return jdbcClient.sql("""
                SELECT idempotency_key,
                       product_id,
                       size_code,
                       quantity,
                       status,
                       purchase_id,
                       http_status,
                       response_body,
                       created_at,
                       completed_at
                FROM purchase_attempt
                WHERE idempotency_key = :idempotencyKey
                """)
                .param("idempotencyKey", idempotencyKey)
                .query((rs, rowNumber) -> new PurchaseAttempt(
                        rs.getObject("idempotency_key", UUID.class),
                        rs.getString("product_id"),
                        rs.getString("size_code"),
                        rs.getInt("quantity"),
                        PurchaseStatus.valueOf(rs.getString("status")),
                        rs.getObject("purchase_id", UUID.class),
                        rs.getObject("http_status", Integer.class),
                        rs.getString("response_body"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        rs.getObject("completed_at", OffsetDateTime.class)
                ))
                .optional();
    }

    public boolean claim(
            UUID idempotencyKey,
            String productId,
            String sizeCode,
            int quantity
    ) {
        return jdbcClient.sql("""
                INSERT INTO purchase_attempt (
                    idempotency_key,
                    product_id,
                    size_code,
                    quantity,
                    status
                )
                VALUES (
                    :idempotencyKey,
                    :productId,
                    :sizeCode,
                    :quantity,
                    'IN_PROGRESS'
                )
                ON CONFLICT (idempotency_key) DO NOTHING
                RETURNING idempotency_key
                """)
                .param("idempotencyKey", idempotencyKey)
                .param("productId", productId)
                .param("sizeCode", sizeCode)
                .param("quantity", quantity)
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public void complete(
            UUID idempotencyKey,
            PurchaseStatus status,
            UUID purchaseId,
            int httpStatus,
            String responseBody
    ) {
        if (status != PurchaseStatus.SUCCESS
                && status != PurchaseStatus.SIZE_SOLD_OUT) {
            throw new IllegalArgumentException(
                    "A purchase attempt must finish with a terminal status."
            );
        }

        int updatedRows = jdbcClient.sql("""
                UPDATE purchase_attempt
                SET status = :status,
                    purchase_id = :purchaseId,
                    http_status = :httpStatus,
                    response_body = CAST(:responseBody AS jsonb),
                    completed_at = CURRENT_TIMESTAMP
                WHERE idempotency_key = :idempotencyKey
                  AND status = 'IN_PROGRESS'
                """)
                .param("status", status.name())
                .param("purchaseId", purchaseId, Types.OTHER)
                .param("httpStatus", httpStatus)
                .param("responseBody", responseBody)
                .param("idempotencyKey", idempotencyKey)
                .update();

        if (updatedRows != 1) {
            throw new IllegalStateException(
                    "The purchase attempt could not be completed."
            );
        }
    }
}
