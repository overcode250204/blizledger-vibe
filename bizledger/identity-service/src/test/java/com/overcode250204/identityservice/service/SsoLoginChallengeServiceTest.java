package com.overcode250204.identityservice.service;

import com.overcode250204.identityservice.entity.SsoLoginChallenge;
import com.overcode250204.identityservice.exception.InvalidSsoChallengeException;
import com.overcode250204.identityservice.properties.SsoProviderProperties;
import com.overcode250204.identityservice.repository.SsoLoginChallengeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SsoLoginChallengeServiceTest {
    private static final Pattern SHA_256_HEX = Pattern.compile("[a-f0-9]{64}");

    @Mock
    private SsoLoginChallengeRepository repository;

    @Test
    void issuesHighEntropyOneTimeStateAndNonceWithServerConfiguredClientDetails() {
        when(repository.save(any(SsoLoginChallenge.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = new SsoLoginChallengeService(repository, properties()).issue("sso-test");

        assertEquals(43, response.state().length());
        assertEquals(43, response.nonce().length());
        assertNotEquals(response.state(), response.nonce());
        assertEquals("public-client-id", response.clientId());
        assertEquals("https://issuer.example/authorize", response.authorizationUri());
        assertEquals("https://app.example/login", response.redirectUri());

        ArgumentCaptor<SsoLoginChallenge> saved = ArgumentCaptor.forClass(SsoLoginChallenge.class);
        verify(repository).save(saved.capture());
        assertTrue(SHA_256_HEX.matcher(saved.getValue().getStateHash()).matches());
        assertTrue(SHA_256_HEX.matcher(saved.getValue().getNonceHash()).matches());
        assertFalse(saved.getValue().getStateHash().equals(response.state()));
        assertFalse(saved.getValue().getNonceHash().equals(response.nonce()));
    }

    @Test
    void consumesStateAndNonceAsHashesAndRejectsReplay() {
        SsoLoginChallengeService service = new SsoLoginChallengeService(repository, properties());
        when(repository.consumeChallenge(eq("sso-test"), anyString(), anyString(), any()))
                .thenReturn(1, 0);

        service.consume("sso-test", "state-value", "nonce-value");
        ArgumentCaptor<String> stateHash = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> nonceHash = ArgumentCaptor.forClass(String.class);
        verify(repository).consumeChallenge(eq("sso-test"), stateHash.capture(), nonceHash.capture(), any());
        assertTrue(SHA_256_HEX.matcher(stateHash.getValue()).matches());
        assertTrue(SHA_256_HEX.matcher(nonceHash.getValue()).matches());

        org.junit.jupiter.api.Assertions.assertThrows(InvalidSsoChallengeException.class,
                () -> service.consume("sso-test", "state-value", "nonce-value"));
    }

    private static SsoProviderProperties properties() {
        SsoProviderProperties properties = new SsoProviderProperties();
        SsoProviderProperties.Provider provider = new SsoProviderProperties.Provider();
        provider.setEnabled(true);
        provider.setIssuer("https://issuer.example");
        provider.setAudience("public-client-id");
        provider.setJwksUri("https://issuer.example/jwks");
        provider.setAuthorizationUri("https://issuer.example/authorize");
        provider.setTokenUri("https://issuer.example/token");
        provider.setClientSecret("server-only-secret");
        provider.setRedirectUri("https://app.example/login");
        properties.setProviders(Map.of("sso-test", provider));
        return properties;
    }
}
