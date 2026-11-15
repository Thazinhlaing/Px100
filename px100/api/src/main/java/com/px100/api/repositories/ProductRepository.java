package com.px100.api.repositories;

import com.px100.api.models.Product;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/*@Repository registers the class with Spring.
Constructor injection supplies JdbcClient.
        .param() safely binds the product ID.
The lambda converts a database row into a Product record.
Optional<Product> handles the possibility that no product exists.
*/

@Repository
public class ProductRepository {
    private final JdbcClient jdbcClient;

    public ProductRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<Product> findById(String productId) {
        return jdbcClient.sql("""
                SELECT id,
                       name,
                       description,
                       colorway,
                       image_url,
                       size_system
                FROM product
                WHERE id = :productId
                """)
                .param("productId", productId)
                .query((rs, rowNumber) -> new Product(
                        rs.getString("id"),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getString("colorway"),
                        rs.getString("image_url"),
                        rs.getString("size_system")
                ))
                .optional();
    }
}
