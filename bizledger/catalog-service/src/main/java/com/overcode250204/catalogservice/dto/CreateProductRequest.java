package com.overcode250204.catalogservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateProductRequest(UUID categoryId,
                                   @NotBlank(message = "SKU is required") @Size(max = 100) String sku,
                                   @NotBlank(message = "Product name is required") @Size(max = 300) String name,
                                   String description,
                                   @Size(max = 50) String unit,
                                   @NotNull(message = "Price is required") @PositiveOrZero(message = "Price must be positive or zero") BigDecimal price,
                                   @Pattern(regexp = "(?i)[A-Z]{3}", message = "Currency must be a three-letter code") String currency) {
}
