package com.overcode250204.identityservice.controller;

import com.overcode250204.identityservice.dto.apikey.ApiKeyAuthenticationResponse;
import com.overcode250204.identityservice.exception.InvalidApiKeyException;
import com.overcode250204.identityservice.service.IApiKeyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/internal/auth/api-keys")
@RequiredArgsConstructor
public class InternalApiKeyController {
    private final IApiKeyService apiKeyService;

    @Value("${bizledger.gateway.shared-secret:}")
    private String gatewayInternalSecret;

    @PostMapping("/validate")
    public ResponseEntity<ApiKeyAuthenticationResponse> validate(
            @RequestHeader(name = "X-BizLedger-Gateway-Internal", required = false) String suppliedSecret,
            @Valid @RequestBody ValidateApiKeyRequest request) {
        if (gatewayInternalSecret == null || gatewayInternalSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Gateway internal authentication is not configured");
        }
        if (suppliedSecret == null || !MessageDigest.isEqual(
                gatewayInternalSecret.getBytes(StandardCharsets.UTF_8),
                suppliedSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gateway authentication required");
        }
        try {
            return ResponseEntity.ok(apiKeyService.validateApiKey(request.apiKey()));
        } catch (InvalidApiKeyException invalid) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid API key");
        }
    }

    public record ValidateApiKeyRequest(@NotBlank @Size(max = 128) String apiKey) { }
}
