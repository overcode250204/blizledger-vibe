using System.Security.Claims;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace notification_service.Security;

public sealed class GatewayIdentityContextVerifier
{
    public const string HeaderName = "X-BizLedger-Identity";
    private const int MaximumTokenLength = 16_384;
    private const int MaximumClaims = 100;
    private readonly byte[] _secret;

    public GatewayIdentityContextVerifier(string sharedSecret)
    {
        _secret = Encoding.UTF8.GetBytes(sharedSecret ?? string.Empty);
        if (_secret.Length < 32)
        {
            throw new InvalidOperationException("BIZLEDGER_GATEWAY_SHARED_SECRET must contain at least 32 UTF-8 bytes.");
        }
    }

    public ClaimsPrincipal Verify(string? token)
    {
        if (string.IsNullOrWhiteSpace(token) || token.Length > MaximumTokenLength)
        {
            throw new InvalidDataException("Invalid gateway identity context.");
        }

        var separator = token.IndexOf('.');
        if (separator <= 0 || separator != token.LastIndexOf('.') || separator == token.Length - 1)
        {
            throw new InvalidDataException("Invalid gateway identity context.");
        }

        var encodedPayload = token[..separator];
        var suppliedSignature = DecodeBase64Url(token[(separator + 1)..]);
        var expectedSignature = HMACSHA256.HashData(_secret, Encoding.ASCII.GetBytes(encodedPayload));
        if (suppliedSignature.Length != expectedSignature.Length
            || !CryptographicOperations.FixedTimeEquals(suppliedSignature, expectedSignature))
        {
            throw new InvalidDataException("Invalid gateway identity context signature.");
        }

        using var document = JsonDocument.Parse(DecodeBase64Url(encodedPayload));
        var root = document.RootElement;
        if (root.ValueKind != JsonValueKind.Object)
        {
            throw new InvalidDataException("Invalid gateway identity context payload.");
        }

        var userId = ReadRequiredString(root, "userId");
        var tenantId = ReadRequiredString(root, "tenantId");
        var email = ReadRequiredString(root, "email");
        var issuedAt = ReadRequiredInt64(root, "issuedAtEpochSecond");
        if (!Guid.TryParse(userId, out var parsedUserId) || parsedUserId == Guid.Empty
            || !Guid.TryParse(tenantId, out var parsedTenantId) || parsedTenantId == Guid.Empty
            || email.Length > 320)
        {
            throw new InvalidDataException("Gateway identity context has invalid identity claims.");
        }

        var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
        if (issuedAt < now - 60 || issuedAt > now + 5)
        {
            throw new InvalidDataException("Gateway identity context has expired.");
        }

        var roles = ReadClaimArray(root, "roles");
        var permissions = ReadClaimArray(root, "permissions");
        var claims = new List<Claim>
        {
            new("sub", parsedUserId.ToString()),
            new("userId", parsedUserId.ToString()),
            new("tenantId", parsedTenantId.ToString()),
            new("email", email)
        };
        claims.AddRange(roles.Select(role => new Claim("roles", role)));
        claims.AddRange(permissions.Select(permission => new Claim("permissions", permission)));

        return new ClaimsPrincipal(new ClaimsIdentity(claims, NotificationAuthentication.GatewayScheme));
    }

    private static string ReadRequiredString(JsonElement source, string property)
    {
        if (!source.TryGetProperty(property, out var value)
            || value.ValueKind != JsonValueKind.String
            || string.IsNullOrWhiteSpace(value.GetString()))
        {
            throw new InvalidDataException($"Gateway identity context is missing {property}.");
        }

        return value.GetString()!;
    }

    private static long ReadRequiredInt64(JsonElement source, string property)
    {
        if (!source.TryGetProperty(property, out var value)
            || value.ValueKind != JsonValueKind.Number
            || !value.TryGetInt64(out var result)
            || result <= 0)
        {
            throw new InvalidDataException($"Gateway identity context has an invalid {property}.");
        }

        return result;
    }

    private static IReadOnlyList<string> ReadClaimArray(JsonElement source, string property)
    {
        if (!source.TryGetProperty(property, out var value) || value.ValueKind != JsonValueKind.Array)
        {
            throw new InvalidDataException($"Gateway identity context is missing {property}.");
        }

        if (value.GetArrayLength() > MaximumClaims)
        {
            throw new InvalidDataException($"Gateway identity context contains too many {property}.");
        }

        var claims = new List<string>(value.GetArrayLength());
        foreach (var item in value.EnumerateArray())
        {
            if (item.ValueKind != JsonValueKind.String)
            {
                throw new InvalidDataException($"Gateway identity context contains an invalid {property} claim.");
            }

            var claim = item.GetString();
            if (string.IsNullOrWhiteSpace(claim) || claim.Length > 128 || claim.Contains(','))
            {
                throw new InvalidDataException($"Gateway identity context contains an invalid {property} claim.");
            }

            claims.Add(claim);
        }

        return claims;
    }

    private static byte[] DecodeBase64Url(string value)
    {
        if (value.Length == 0 || value.Any(character =>
                !char.IsAsciiLetterOrDigit(character) && character is not ('-' or '_')))
        {
            throw new InvalidDataException("Invalid base64url gateway identity context.");
        }

        var base64 = value.Replace('-', '+').Replace('_', '/');
        base64 += new string('=', (4 - base64.Length % 4) % 4);
        try
        {
            return Convert.FromBase64String(base64);
        }
        catch (FormatException exception)
        {
            throw new InvalidDataException("Invalid base64url gateway identity context.", exception);
        }
    }
}
