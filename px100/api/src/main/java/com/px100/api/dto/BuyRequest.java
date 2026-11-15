package com.px100.api.dto;

import jakarta.validation.constraints.*;

public record BuyRequest(
        @NotBlank
        @Size(max=100)
        String productId,
        @NotBlank
        @Size(max=20)
        String size,
        @NotNull
        @Min(1)
        @Max(1)
        Integer quantity
) {

}
