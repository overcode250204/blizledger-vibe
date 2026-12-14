using System.Security.Cryptography;
using System.Text.Json;
using Microsoft.IdentityModel.Tokens;

namespace notification_service.Security;

/// <summary>Public-only RS256 verification keys. Identity retains the signing private key.</summary>
public sealed class JwtPublicKeyRing
{
    private readonly IReadOnlyDictionary<string, SecurityKey> _keys;

    public JwtPublicKeyRing(string encodedKeysJson)
    {
        if (string.IsNullOrWhiteSpace(encodedKeysJson))
        {
            throw new InvalidOperationException("BIZLEDGER_JWT_PUBLIC_KEYS_JSON must be configured.");
        }

        Dictionary<string, string>? encodedKeys;
        try
        {
            encodedKeys = JsonSerializer.Deserialize<Dictionary<string, string>>(encodedKeysJson);
        }
        catch (JsonException exception)
        {
            throw new InvalidOperationException("BIZLEDGER_JWT_PUBLIC_KEYS_JSON is malformed.", exception);
        }

        if (encodedKeys is null || encodedKeys.Count == 0)
        {
            throw new InvalidOperationException("Configure at least one JWT public verification key.");
        }

        var keys = new Dictionary<string, SecurityKey>(StringComparer.Ordinal);
        foreach (var (kid, encodedKey) in encodedKeys)
        {
            if (string.IsNullOrWhiteSpace(kid) || kid.Length > 128 || string.IsNullOrWhiteSpace(encodedKey))
            {
                throw new InvalidOperationException("JWT public key entries require a valid kid and key value.");
            }

            var rsa = RSA.Create();
            try
            {
                var der = Convert.FromBase64String(encodedKey);
                rsa.ImportSubjectPublicKeyInfo(der, out var bytesRead);
                if (bytesRead != der.Length || rsa.KeySize < 2048)
                {
                    throw new InvalidOperationException("JWT public keys must be RSA SPKI keys of at least 2048 bits.");
                }

                keys.Add(kid, new RsaSecurityKey(rsa) { KeyId = kid });
            }
            catch
            {
                rsa.Dispose();
                throw;
            }
        }

        _keys = keys;
    }

    public IEnumerable<SecurityKey> Resolve(string? kid) =>
        !string.IsNullOrWhiteSpace(kid) && _keys.TryGetValue(kid, out var key)
            ? [key]
            : Array.Empty<SecurityKey>();

    public int Count => _keys.Count;
}
