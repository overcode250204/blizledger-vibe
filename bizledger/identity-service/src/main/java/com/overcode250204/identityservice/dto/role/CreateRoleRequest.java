package com.overcode250204.identityservice.dto.role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateRoleRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(min = 2, max = 64)
        @Pattern(regexp = "[A-Za-z][A-Za-z0-9_-]*", message = "Code must start with a letter and contain only letters, digits, _ or -")
        String code) {
}
