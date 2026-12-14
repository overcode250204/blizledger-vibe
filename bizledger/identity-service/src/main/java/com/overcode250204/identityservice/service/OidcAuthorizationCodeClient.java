package com.overcode250204.identityservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.exception.InvalidOidcTokenException;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.overcode250204.identityservice.properties.SsoProviderProperties.Provider;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;

@Component
public class OidcAuthorizationCodeClient {
    private static final int MAX_RESPONSE_BYTES = 65_536;
    private static final Pattern CODE_VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");

    private final SsoProviderProperties providerProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OidcAuthorizationCodeClient(SsoProviderProperties providerProperties, ObjectMapper objectMapper) {
        this.providerProperties = providerProperties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public String exchange(String providerId, String code, String codeVerifier) {
        if (code == null || code.isBlank() || code.length() > 4096
                || codeVerifier == null || !CODE_VERIFIER.matcher(codeVerifier).matches()) {
            throw new InvalidOidcTokenException();
        }

        Provider provider = providerProperties.requireCodeFlowProvider(providerId);
        URI tokenUri = URI.create(provider.getTokenUri());
        String form = "grant_type=authorization_code"
                + "&code=" + encode(code)
                + "&client_id=" + encode(provider.getAudience())
                + "&client_secret=" + encode(provider.getClientSecret())
                + "&redirect_uri=" + encode(provider.getRedirectUri())
                + "&code_verifier=" + encode(codeVerifier);

        HttpRequest request = HttpRequest.newBuilder(tokenUri)
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                response.body().close();
                throw new InvalidOidcTokenException();
            }
            byte[] body;
            try (InputStream stream = response.body()) {
                body = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            if (body.length > MAX_RESPONSE_BYTES) {
                throw new InvalidOidcTokenException();
            }
            JsonNode tokenResponse = objectMapper.readTree(body);
            JsonNode idToken = tokenResponse == null ? null : tokenResponse.get("id_token");
            if (idToken == null || !idToken.isTextual() || idToken.asText().isBlank()) {
                throw new InvalidOidcTokenException();
            }
            return idToken.asText();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new InvalidOidcTokenException();
        } catch (InvalidOidcTokenException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new InvalidOidcTokenException();
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
