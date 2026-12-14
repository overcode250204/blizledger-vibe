using System.Security.Cryptography;
using System.Text;

namespace notification_service.Security;

public sealed class WebhookSecretProtector
{
    private readonly byte[] _key;

    public WebhookSecretProtector(IConfiguration configuration)
    {
        var encodedKey = configuration["BIZLEDGER_WEBHOOK_SECRET_ENCRYPTION_KEY"]
                         ?? configuration["Webhooks:SecretEncryptionKey"];
        if (string.IsNullOrWhiteSpace(encodedKey)
            || !Convert.TryFromBase64String(encodedKey, new byte[32], out var bytesWritten)
            || bytesWritten != 32)
        {
            throw new InvalidOperationException(
                "Configure BIZLEDGER_WEBHOOK_SECRET_ENCRYPTION_KEY as a base64-encoded 256-bit key before starting Notification Service.");
        }

        _key = Convert.FromBase64String(encodedKey);
    }

    public string Protect(Guid tenantId, Guid subscriptionId, string secret)
    {
        var nonce = RandomNumberGenerator.GetBytes(12);
        var plaintext = Encoding.UTF8.GetBytes(secret);
        var ciphertext = new byte[plaintext.Length];
        var tag = new byte[16];
        using var aes = new AesGcm(_key, tag.Length);
        aes.Encrypt(nonce, plaintext, ciphertext, tag, BuildAssociatedData(tenantId, subscriptionId));

        var packed = new byte[nonce.Length + tag.Length + ciphertext.Length];
        Buffer.BlockCopy(nonce, 0, packed, 0, nonce.Length);
        Buffer.BlockCopy(tag, 0, packed, nonce.Length, tag.Length);
        Buffer.BlockCopy(ciphertext, 0, packed, nonce.Length + tag.Length, ciphertext.Length);
        CryptographicOperations.ZeroMemory(plaintext);
        return Convert.ToBase64String(packed);
    }

    public string Unprotect(Guid tenantId, Guid subscriptionId, string protectedSecret)
    {
        var packed = Convert.FromBase64String(protectedSecret);
        if (packed.Length < 28)
        {
            throw new CryptographicException("Stored webhook secret is invalid.");
        }

        var nonce = packed.AsSpan(0, 12);
        var tag = packed.AsSpan(12, 16);
        var ciphertext = packed.AsSpan(28);
        var plaintext = new byte[ciphertext.Length];
        using var aes = new AesGcm(_key, tag.Length);
        aes.Decrypt(nonce, ciphertext, tag, plaintext, BuildAssociatedData(tenantId, subscriptionId));
        try
        {
            return Encoding.UTF8.GetString(plaintext);
        }
        finally
        {
            CryptographicOperations.ZeroMemory(plaintext);
        }
    }

    private static byte[] BuildAssociatedData(Guid tenantId, Guid subscriptionId) =>
        Encoding.UTF8.GetBytes($"bizledger:webhook:{tenantId:D}:{subscriptionId:D}");
}
