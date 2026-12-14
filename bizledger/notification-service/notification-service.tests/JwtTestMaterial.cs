using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using System.Security.Cryptography;
using System.Text.Json;
using Microsoft.IdentityModel.Tokens;

namespace notification_service_tests;

internal static class JwtTestMaterial
{
    internal const string ActiveKid = "notification-test-2026-01";
    internal const string PreviousKid = "notification-test-2025-12";
    internal static RSA ActivePrivateKey { get; } = CreateRsa();
    internal static RSA PreviousPrivateKey { get; } = CreateRsa();
    internal static RSA OtherPrivateKey { get; } = CreateRsa();
    internal static string PublicKeysJson { get; } = JsonSerializer.Serialize(new Dictionary<string, string>
    {
        [ActiveKid] = Convert.ToBase64String(ActivePrivateKey.ExportSubjectPublicKeyInfo()),
        [PreviousKid] = Convert.ToBase64String(PreviousPrivateKey.ExportSubjectPublicKeyInfo())
    });

    internal static string CreateToken(
        string issuer,
        DateTime notBefore,
        DateTime expires,
        Guid? tenantId = null,
        string kid = ActiveKid,
        RSA? signingKey = null,
        string algorithm = SecurityAlgorithms.RsaSha256,
        string audience = "bizledger-api")
    {
        var key = signingKey ?? (kid == PreviousKid ? PreviousPrivateKey : ActivePrivateKey);
        SecurityKey securityKey = algorithm == SecurityAlgorithms.HmacSha256
            ? new SymmetricSecurityKey(new byte[32])
            : new RsaSecurityKey(key);
        var signingCredentials = new SigningCredentials(securityKey, algorithm);
        var userId = Guid.NewGuid().ToString("D");
        var sid = Guid.NewGuid().ToString("D");
        var payload = new JwtPayload(issuer, audience,
            [new Claim("sub", userId), new Claim("userId", userId),
             new Claim("email", "user@example.test"), new Claim("sid", sid)],
            notBefore, expires)
        {
            ["roles"] = new[] { "OWNER" },
            ["permissions"] = new[] { "notification:read" }
        };
        if (tenantId.HasValue)
        {
            payload["tenantId"] = tenantId.Value.ToString("D");
        }

        var header = new JwtHeader(signingCredentials) { ["kid"] = kid };
        return new JwtSecurityTokenHandler().WriteToken(new JwtSecurityToken(header, payload));
    }

    private static RSA CreateRsa()
    {
        var rsa = RSA.Create();
        rsa.KeySize = 2048;
        return rsa;
    }
}
