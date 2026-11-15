package com.px100.api.repositories;

import com.px100.api.models.Inventory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class InventoryRepository {
    private final JdbcClient jdbcClient;

    public InventoryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<Inventory> findByProductId(String productId) {
        return jdbcClient.sql("""
                SELECT product_id,
                       size_code,
                       initial_quantity,
                       remaining
                FROM inventory
                WHERE product_id = :productId
                ORDER BY size_code::numeric
                """)
                .param("productId", productId)
                .query((rs, rowNumber) -> new Inventory(
                        rs.getString("product_id"),
                        rs.getString("size_code"),
                        rs.getInt("initial_quantity"),
                        rs.getInt("remaining")
                ))
                .list();
    }

    public Optional<Integer> decrementIfAvailable(
            String productId,
            String sizeCode
    ) {
        return jdbcClient.sql("""
                UPDATE inventory
                SET remaining = remaining - 1
                WHERE product_id = :productId
                  AND size_code = :sizeCode
                  AND remaining > 0
                RETURNING remaining
                """)
                .param("productId", productId)
                .param("sizeCode", sizeCode)
                .query(Integer.class)
                .optional();
    }
}
