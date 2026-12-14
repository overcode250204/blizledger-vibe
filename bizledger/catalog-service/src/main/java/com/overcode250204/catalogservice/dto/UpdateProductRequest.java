package com.overcode250204.catalogservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record UpdateProductRequest(
        UUID categoryId,
        @NotBlank @Size(max = 100) String sku,
        @NotBlank @Size(max = 300) String name,
        String description,
        @Size(max = 50) String unit,
        @NotNull @PositiveOrZero BigDecimal price,
        @Pattern(regexp = "(?i)[A-Z]{3}") String currency) {
}
