package com.overcode250204.identityservice.properties;

import java.util.LinkedHashMap;
import java.util.Map;
import java.net.URI;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bizledger.sso")
public class SsoProviderProperties {
    private Map<String, Provider> providers = new LinkedHashMap<>();

    @PostConstruct
    public void validateEnabledProviders() {
        providers.forEach((providerId, provider) -> {
            if (provider != null && provider.isEnabled()
                    && (isBlank(provider.getIssuer())
                    || isBlank(provider.getAudience())
                    || isBlank(provider.getJwksUri()))) {
                throw new IllegalStateException(
                        "Enabled SSO provider " + providerId + " is missing issuer, audience, or JWKS URI");
            }
            if (provider != null && provider.isEnabled()) {
                validateCodeFlowConfiguration(providerId, provider);
            }
        });
    }

    public Map<String, Provider> getProviders() {
        return providers;
    }

    public void setProviders(Map<String, Provider> providers) {
        this.providers = providers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(providers);
    }

    public Provider requireEnabledProvider(String providerId) {
        Provider provider = providers.get(providerId);
        if (provider == null || !provider.isEnabled()) {
            throw new IllegalArgumentException("SSO provider is not enabled");
        }
        if (isBlank(provider.getIssuer()) || isBlank(provider.getAudience()) || isBlank(provider.getJwksUri())) {
            throw new IllegalStateException("Enabled SSO provider is missing required configuration");
        }
        return provider;
    }

    public Provider requireCodeFlowProvider(String providerId) {
        Provider provider = requireEnabledProvider(providerId);
        validateCodeFlowConfiguration(providerId, provider);
        return provider;
    }

    public boolean isEnabled(String providerId) {
        Provider provider = providers.get(providerId);
        return provider != null && provider.isEnabled()
                && !isBlank(provider.getIssuer())
                && !isBlank(provider.getAudience())
                && !isBlank(provider.getJwksUri())
                && !isBlank(provider.getAuthorizationUri())
                && !isBlank(provider.getTokenUri())
                && !isBlank(provider.getClientSecret())
                && !isBlank(provider.getRedirectUri());
    }

    private static void validateCodeFlowConfiguration(String providerId, Provider provider) {
        if (isBlank(provider.getAuthorizationUri()) || isBlank(provider.getTokenUri())
                || isBlank(provider.getClientSecret()) || isBlank(provider.getRedirectUri())) {
            throw new IllegalStateException(
                    "Enabled SSO provider " + providerId + " is missing authorization-code configuration");
        }
        validateHttpsOrLoopback(provider.getAuthorizationUri(), "authorization URI");
        validateHttpsOrLoopback(provider.getTokenUri(), "token URI");
        validateHttpsOrLoopback(provider.getRedirectUri(), "redirect URI");
    }

    private static void validateHttpsOrLoopback(String value, String field) {
        final URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("SSO " + field + " is invalid");
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        boolean loopback = "localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host)
                || "[::1]".equals(host)
                || "::1".equals(host);
        boolean permittedScheme = "https".equalsIgnoreCase(scheme)
                || ("http".equalsIgnoreCase(scheme) && loopback);
        if (!permittedScheme || host == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalStateException("SSO " + field + " must use HTTPS (HTTP is allowed for loopback only)");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public static class Provider {
        private boolean enabled;
        private String issuer;
        private String audience;
        private String jwksUri;
        private String authorizationUri;
        private String tokenUri;
        private String clientSecret;
        private String redirectUri;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public String getAudience() {
            return audience;
        }

        public void setAudience(String audience) {
            this.audience = audience;
        }

        public String getJwksUri() {
            return jwksUri;
        }

        public void setJwksUri(String jwksUri) {
            this.jwksUri = jwksUri;
        }

        public String getAuthorizationUri() {
            return authorizationUri;
        }

        public void setAuthorizationUri(String authorizationUri) {
            this.authorizationUri = authorizationUri;
        }

        public String getTokenUri() {
            return tokenUri;
        }

        public void setTokenUri(String tokenUri) {
            this.tokenUri = tokenUri;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public String getRedirectUri() {
            return redirectUri;
        }

        public void setRedirectUri(String redirectUri) {
            this.redirectUri = redirectUri;
        }
    }
}
