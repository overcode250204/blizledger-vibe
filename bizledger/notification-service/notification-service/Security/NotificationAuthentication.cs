using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.IdentityModel.Tokens;

namespace notification_service.Security;

public static class NotificationAuthentication
{
    public const string GatewayScheme = "BizLedgerGateway";

    public static IServiceCollection AddNotificationGatewayAuthentication(
        this IServiceCollection services,
        string sharedSecret)
    {
        var verifier = new GatewayIdentityContextVerifier(sharedSecret);
        services.AddSingleton(verifier);
        services
            .AddAuthentication(GatewayScheme)
            .AddScheme<AuthenticationSchemeOptions, GatewayIdentityContextAuthenticationHandler>(
                GatewayScheme,
                _ => { });
        return services;
    }

    // Retained for isolated JWT-validator checks and the in-memory test host. Deployed
    // environments use the short-lived signed gateway context above.
    public static IServiceCollection AddNotificationJwtAuthentication(
        this IServiceCollection services,
        string publicKeysJson,
        string jwtIssuer)
    {
        if (string.IsNullOrWhiteSpace(jwtIssuer))
        {
            throw new InvalidOperationException("BIZLEDGER_JWT_ISSUER must be configured.");
        }

        var keyRing = new JwtPublicKeyRing(publicKeysJson);

        services
            .AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
            .AddJwtBearer(options =>
            {
                options.MapInboundClaims = false;
                options.TokenValidationParameters = new TokenValidationParameters
                {
                    ValidateIssuerSigningKey = true,
                    IssuerSigningKeyResolver = (_, _, kid, _) => keyRing.Resolve(kid),
                    ValidateIssuer = true,
                    ValidIssuer = jwtIssuer,
                    ValidateAudience = true,
                    ValidAudience = "bizledger-api",
                    ValidateLifetime = true,
                    RequireExpirationTime = true,
                    RequireSignedTokens = true,
                    ValidAlgorithms = [SecurityAlgorithms.RsaSha256],
                    ClockSkew = TimeSpan.FromSeconds(30)
                };
                options.Events = new JwtBearerEvents
                {
                    OnTokenValidated = context =>
                    {
                        var principal = context.Principal;
                        var subject = principal?.FindFirst("sub")?.Value;
                        var userId = principal?.FindFirst("userId")?.Value;
                        if (principal is null
                            || !HasNonEmptyClaim(principal, "sub")
                            || !HasNonEmptyClaim(principal, "userId")
                            || !HasNonEmptyClaim(principal, "email")
                            || !HasNonEmptyClaim(principal, "sid")
                            || !HasNonEmptyClaim(principal, "roles")
                            || !HasNonEmptyClaim(principal, "permissions")
                            || !string.Equals(subject, userId, StringComparison.Ordinal))
                        {
                            context.Fail("The access token is missing required identity claims.");
                        }

                        return Task.CompletedTask;
                    },
                    OnMessageReceived = context =>
                    {
                        var accessToken = context.Request.Query["access_token"];
                        if (!string.IsNullOrEmpty(accessToken)
                            && context.HttpContext.Request.Path.StartsWithSegments("/hubs/notifications"))
                        {
                            context.Token = accessToken;
                        }

                        return Task.CompletedTask;
                    }
                };
            });

        return services;
    }

    private static bool HasNonEmptyClaim(System.Security.Claims.ClaimsPrincipal principal, string name) =>
        principal.FindFirst(name) is { Value.Length: > 0 };
}
