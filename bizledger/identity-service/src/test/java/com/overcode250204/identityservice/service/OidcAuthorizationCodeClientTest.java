package com.overcode250204.identityservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.overcode250204.identityservice.exception.InvalidOidcTokenException;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OidcAuthorizationCodeClientTest {
    private HttpServer tokenServer;
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private OidcAuthorizationCodeClient client;

    @BeforeEach
    void setUp() throws Exception {
        tokenServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        tokenServer.createContext("/token", exchange -> {
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"id_token\":\"signed-id-token\"}".getBytes(StandardCharsets.UTF_8);
            try {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseStatus.get(), response.length);
                exchange.getResponseBody().write(response);
            } catch (IOException ignored) {
                // Client-side validation tests may close the connection before the response is written.
            } finally {
                exchange.close();
            }
        });
        tokenServer.start();

        SsoProviderProperties properties = new SsoProviderProperties();
        SsoProviderProperties.Provider provider = new SsoProviderProperties.Provider();
        provider.setEnabled(true);
        provider.setIssuer("https://issuer.example");
        provider.setAudience("bizledger-client");
        provider.setJwksUri("https://issuer.example/jwks");
        provider.setAuthorizationUri("https://issuer.example/authorize");
        provider.setTokenUri("http://127.0.0.1:" + tokenServer.getAddress().getPort() + "/token");
        provider.setClientSecret("backend-only-client-secret");
        provider.setRedirectUri("http://localhost:5173/login");
        properties.setProviders(Map.of("sso-test", provider));
        properties.validateEnabledProviders();
        client = new OidcAuthorizationCodeClient(properties, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        if (tokenServer != null) {
            tokenServer.stop(0);
        }
    }

    @Test
    void exchangesCodeWithServerSecretAndPkceVerifier() {
        String idToken = client.exchange("sso-test", "authorization-code+/=", "v".repeat(43));

        assertEquals("signed-id-token", idToken);
        String form = receivedBody.get();
        assertEquals("authorization_code", parameter(form, "grant_type"));
        assertEquals("authorization-code+/=", parameter(form, "code"));
        assertEquals("bizledger-client", parameter(form, "client_id"));
        assertEquals("backend-only-client-secret", parameter(form, "client_secret"));
        assertEquals("http://localhost:5173/login", parameter(form, "redirect_uri"));
        assertEquals("v".repeat(43), parameter(form, "code_verifier"));
    }

    @Test
    void rejectsMalformedVerifierBeforeCallingProvider() {
        assertThrows(InvalidOidcTokenException.class,
                () -> client.exchange("sso-test", "authorization-code", "too-short"));

        assertNull(receivedBody.get());
    }

    @Test
    void rejectsNonSuccessTokenEndpointResponse() {
        responseStatus.set(400);

        assertThrows(InvalidOidcTokenException.class,
                () -> client.exchange("sso-test", "authorization-code", "v".repeat(43)));
    }

    private static String parameter(String form, String name) {
        for (String parameter : form.split("&")) {
            String[] pair = parameter.split("=", 2);
            if (URLDecoder.decode(pair[0], StandardCharsets.UTF_8).equals(name)) {
                return pair.length == 1 ? "" : URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }
}
