using System.IdentityModel.Tokens.Jwt;
using System.Security.Cryptography;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Options;
using Microsoft.IdentityModel.Tokens;
using notification_service.Security;
using Xunit;

namespace notification_service_tests;

public class NotificationAuthenticationTests
{
    private const string Issuer = "bizledger-test";
    private const string Audience = "bizledger-api";

    [Fact]
    public void RegistersRs256ValidationWithPublicKeysIssuerAudienceAndLifetime()
    {
        using var provider = CreateProvider();
        var options = provider.GetRequiredService<IOptionsMonitor<JwtBearerOptions>>()
            .Get(JwtBearerDefaults.AuthenticationScheme);
        var now = DateTime.UtcNow;
        var token = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5), Guid.NewGuid());
        var principal = new JwtSecurityTokenHandler().ValidateToken(token, options.TokenValidationParameters, out var validated);

        Assert.Equal("OWNER", principal.FindFirst("roles")?.Value);
        Assert.Equal(Issuer, options.TokenValidationParameters.ValidIssuer);
        Assert.Equal(Audience, options.TokenValidationParameters.ValidAudience);
        Assert.True(options.TokenValidationParameters.ValidateLifetime);
        Assert.Equal([SecurityAlgorithms.RsaSha256], options.TokenValidationParameters.ValidAlgorithms);
        Assert.Equal(JwtTestMaterial.ActiveKid, ((JwtSecurityToken)validated).Header.Kid);
    }

    [Fact]
    public void RejectsUnknownKidInvalidSignatureWrongIssuerAndExpiredTokens()
    {
        using var provider = CreateProvider();
        var options = provider.GetRequiredService<IOptionsMonitor<JwtBearerOptions>>()
            .Get(JwtBearerDefaults.AuthenticationScheme);
        var handler = new JwtSecurityTokenHandler();
        var now = DateTime.UtcNow;
        var unknownKid = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid(), kid: "unknown-key");
        var invalidSignature = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid(), signingKey: JwtTestMaterial.OtherPrivateKey);
        var wrongIssuer = JwtTestMaterial.CreateToken("untrusted-issuer", now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid());
        var expired = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-5), now.AddMinutes(-2), Guid.NewGuid());

        Assert.Throws<SecurityTokenSignatureKeyNotFoundException>(() =>
            handler.ValidateToken(unknownKid, options.TokenValidationParameters, out _));
        Assert.Throws<SecurityTokenInvalidSignatureException>(() =>
            handler.ValidateToken(invalidSignature, options.TokenValidationParameters, out _));
        Assert.Throws<SecurityTokenInvalidIssuerException>(() =>
            handler.ValidateToken(wrongIssuer, options.TokenValidationParameters, out _));
        Assert.Throws<SecurityTokenExpiredException>(() =>
            handler.ValidateToken(expired, options.TokenValidationParameters, out _));
    }

    [Fact]
    public void RejectsWrongAudienceUnsupportedAlgorithmAndLegacyHs256Tokens()
    {
        using var provider = CreateProvider();
        var parameters = provider.GetRequiredService<IOptionsMonitor<JwtBearerOptions>>()
            .Get(JwtBearerDefaults.AuthenticationScheme).TokenValidationParameters;
        var handler = new JwtSecurityTokenHandler();
        var now = DateTime.UtcNow;
        var wrongAudience = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid(), audience: "other-api");
        var hs256 = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid(), algorithm: SecurityAlgorithms.HmacSha256);

        Assert.Throws<SecurityTokenInvalidAudienceException>(() =>
            handler.ValidateToken(wrongAudience, parameters, out _));
        Assert.Throws<SecurityTokenException>(() => handler.ValidateToken(hs256, parameters, out _));
    }

    [Fact]
    public void PreviousPublicKeyRemainsValidDuringRotationAndRingContainsNoPrivateMaterial()
    {
        using var provider = CreateProvider();
        var parameters = provider.GetRequiredService<IOptionsMonitor<JwtBearerOptions>>()
            .Get(JwtBearerDefaults.AuthenticationScheme).TokenValidationParameters;
        var now = DateTime.UtcNow;
        var previousToken = JwtTestMaterial.CreateToken(Issuer, now.AddMinutes(-1), now.AddMinutes(5),
            Guid.NewGuid(), kid: JwtTestMaterial.PreviousKid);
        var principal = new JwtSecurityTokenHandler().ValidateToken(previousToken, parameters, out _);
        Assert.NotNull(principal.FindFirst("tenantId"));

        var ring = new JwtPublicKeyRing(JwtTestMaterial.PublicKeysJson);
        var resolved = Assert.Single(ring.Resolve(JwtTestMaterial.ActiveKid)) as RsaSecurityKey;
        Assert.NotNull(resolved);
        Assert.Throws<CryptographicException>(() => resolved!.Rsa!.ExportParameters(true));
    }

    [Fact]
    public async Task QueryAccessTokenIsReadOnlyForNotificationHubPath()
    {
        using var provider = CreateProvider();
        var options = provider.GetRequiredService<IOptionsMonitor<JwtBearerOptions>>()
            .Get(JwtBearerDefaults.AuthenticationScheme);
        var scheme = new AuthenticationScheme(
            JwtBearerDefaults.AuthenticationScheme,
            JwtBearerDefaults.AuthenticationScheme,
            typeof(JwtBearerHandler));

        var hubContext = new MessageReceivedContext(
            CreateHttpContext("/hubs/notifications/negotiate"), scheme, options);
        await options.Events.OnMessageReceived(hubContext);
        Assert.Equal("socket-token", hubContext.Token);

        var apiContext = new MessageReceivedContext(
            CreateHttpContext("/api/notifications"), scheme, options);
        await options.Events.OnMessageReceived(apiContext);
        Assert.Null(apiContext.Token);
    }

    [Fact]
    public void RequiresConfiguredRsaPublicVerificationKeys()
    {
        var services = new ServiceCollection();
        Assert.Throws<InvalidOperationException>(() =>
            services.AddNotificationJwtAuthentication("", Issuer));
    }

    private static ServiceProvider CreateProvider()
    {
        var services = new ServiceCollection();
        services.AddLogging();
        services.AddNotificationJwtAuthentication(JwtTestMaterial.PublicKeysJson, Issuer);
        return services.BuildServiceProvider();
    }

    private static DefaultHttpContext CreateHttpContext(string path)
    {
        var context = new DefaultHttpContext();
        context.Request.Path = path;
        context.Request.QueryString = new QueryString("?access_token=socket-token");
        return context;
    }
}
