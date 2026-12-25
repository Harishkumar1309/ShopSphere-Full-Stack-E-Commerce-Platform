package com.cart.ecom_proj.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CheckoutItemRequest(
        @NotNull @Min(1) Integer productId,
        @NotNull @Min(1) Integer quantity
) {
}
