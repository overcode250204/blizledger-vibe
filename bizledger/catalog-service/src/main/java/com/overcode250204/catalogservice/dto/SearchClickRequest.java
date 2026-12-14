package com.overcode250204.catalogservice.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SearchClickRequest(@NotNull UUID searchEventId, @NotNull UUID productId) { }
