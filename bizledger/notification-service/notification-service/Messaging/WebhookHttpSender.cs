using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using notification_service.Models;
using notification_service.Security;

namespace notification_service.Messaging;

public sealed record WebhookAttemptResult(bool Delivered, int StatusCode, string? FailureReason, long DurationMs);

public sealed class WebhookHttpSender : IDisposable
{
    private readonly HttpClient _client;
    private readonly WebhookSecretProtector _secretProtector;

    public WebhookHttpSender(WebhookSecretProtector secretProtector)
    {
        _secretProtector = secretProtector;
        var handler = new SocketsHttpHandler
        {
            AllowAutoRedirect = false,
            UseProxy = false,
            ConnectTimeout = TimeSpan.FromSeconds(5),
            PooledConnectionLifetime = TimeSpan.FromMinutes(2),
            ConnectCallback = ConnectToPublicAddressAsync
        };
        _client = new HttpClient(handler) { Timeout = TimeSpan.FromSeconds(12) };
    }

    public async Task<WebhookAttemptResult> SendAsync(
        WebhookSubscription subscription,
        WebhookDeliveryLog delivery,
        CancellationToken cancellationToken)
    {
        var stopwatch = Stopwatch.StartNew();
        if (!IsValidPublicHttpsTarget(subscription.WebhookUrl, out var target)
            || target is null
            || !await HasOnlyPublicAddressesAsync(target, cancellationToken))
        {
            return new WebhookAttemptResult(false, 0, "unsafe_destination", stopwatch.ElapsedMilliseconds);
        }

        var payload = Encoding.UTF8.GetBytes(delivery.Payload);
        if (payload.Length > 256 * 1024)
        {
            return new WebhookAttemptResult(false, 0, "payload_too_large", stopwatch.ElapsedMilliseconds);
        }

        var secret = _secretProtector.Unprotect(subscription.TenantId, subscription.Id, subscription.SecretCiphertext);
        using var request = new HttpRequestMessage(HttpMethod.Post, target)
        {
            Content = new ByteArrayContent(payload)
        };
        request.Content.Headers.ContentType = new System.Net.Http.Headers.MediaTypeHeaderValue("application/json");
        request.Headers.TryAddWithoutValidation("X-BizLedger-Event", delivery.EventType);
        request.Headers.TryAddWithoutValidation("X-BizLedger-Event-Id", delivery.EventId);
        request.Headers.TryAddWithoutValidation("X-BizLedger-Delivery-Id", delivery.Id.ToString("D"));
        request.Headers.TryAddWithoutValidation("Idempotency-Key", delivery.EventId);
        request.Headers.TryAddWithoutValidation("X-BizLedger-Timestamp", DateTimeOffset.UtcNow.ToUnixTimeSeconds().ToString());

        var signingKey = Encoding.UTF8.GetBytes(secret);
        var signature = HMACSHA256.HashData(signingKey, payload);
        CryptographicOperations.ZeroMemory(signingKey);
        request.Headers.TryAddWithoutValidation("X-BizLedger-Signature", $"sha256={Convert.ToHexString(signature).ToLowerInvariant()}");

        try
        {
            using var response = await _client.SendAsync(
                request,
                HttpCompletionOption.ResponseHeadersRead,
                cancellationToken);
            stopwatch.Stop();
            var status = (int)response.StatusCode;
            return response.IsSuccessStatusCode
                ? new WebhookAttemptResult(true, status, null, stopwatch.ElapsedMilliseconds)
                : new WebhookAttemptResult(false, status, $"http_{status}", stopwatch.ElapsedMilliseconds);
        }
        catch (OperationCanceledException) when (!cancellationToken.IsCancellationRequested)
        {
            stopwatch.Stop();
            return new WebhookAttemptResult(false, 0, "timeout", stopwatch.ElapsedMilliseconds);
        }
        catch (WebhookTargetRejectedException)
        {
            stopwatch.Stop();
            return new WebhookAttemptResult(false, 0, "unsafe_destination", stopwatch.ElapsedMilliseconds);
        }
        catch (HttpRequestException)
        {
            stopwatch.Stop();
            return new WebhookAttemptResult(false, 0, "connection_failed", stopwatch.ElapsedMilliseconds);
        }
    }

    public static bool IsValidPublicHttpsTarget(string value, out Uri? target)
    {
        target = null;
        if (!Uri.TryCreate(value, UriKind.Absolute, out var parsed)
            || !string.Equals(parsed.Scheme, Uri.UriSchemeHttps, StringComparison.OrdinalIgnoreCase)
            || string.IsNullOrWhiteSpace(parsed.Host)
            || !string.IsNullOrEmpty(parsed.UserInfo)
            || parsed.IsDefaultPort is false && parsed.Port is < 1 or > 65535
            || parsed.HostNameType == UriHostNameType.Unknown
            || parsed.Host.EndsWith(".localhost", StringComparison.OrdinalIgnoreCase)
            || parsed.Host.EndsWith(".local", StringComparison.OrdinalIgnoreCase)
            || parsed.Host.EndsWith(".internal", StringComparison.OrdinalIgnoreCase)
            || parsed.Host.EndsWith(".test", StringComparison.OrdinalIgnoreCase)
            || parsed.Host.IndexOf('.') < 0 && parsed.HostNameType == UriHostNameType.Dns)
        {
            return false;
        }

        target = parsed;
        return true;
    }

    public void Dispose() => _client.Dispose();

    public static async Task<bool> HasOnlyPublicAddressesAsync(Uri target, CancellationToken cancellationToken)
    {
        try
        {
            var addresses = IPAddress.TryParse(target.Host, out var directAddress)
                ? [directAddress]
                : await Dns.GetHostAddressesAsync(target.DnsSafeHost, cancellationToken);
            return addresses.Length > 0 && addresses.All(IsPublicAddress);
        }
        catch (SocketException)
        {
            return false;
        }
    }

    private static async ValueTask<Stream> ConnectToPublicAddressAsync(
        SocketsHttpConnectionContext context,
        CancellationToken cancellationToken)
    {
        IPAddress[] addresses;
        try
        {
            addresses = IPAddress.TryParse(context.DnsEndPoint.Host, out var directAddress)
                ? [directAddress]
                : await Dns.GetHostAddressesAsync(context.DnsEndPoint.Host, cancellationToken);
        }
        catch (SocketException exception)
        {
            throw new HttpRequestException("Webhook host lookup failed.", exception);
        }

        if (addresses.Length == 0 || addresses.Any(address => !IsPublicAddress(address)))
        {
            throw new WebhookTargetRejectedException();
        }

        Exception? lastException = null;
        foreach (var address in addresses)
        {
            var socket = new Socket(address.AddressFamily, SocketType.Stream, ProtocolType.Tcp)
            {
                NoDelay = true
            };
            try
            {
                await socket.ConnectAsync(new IPEndPoint(address, context.DnsEndPoint.Port), cancellationToken);
                return new NetworkStream(socket, ownsSocket: true);
            }
            catch (SocketException exception)
            {
                lastException = exception;
                socket.Dispose();
            }
            catch
            {
                socket.Dispose();
                throw;
            }
        }

        throw new HttpRequestException("Webhook destination could not be reached.", lastException);
    }

    private static bool IsPublicAddress(IPAddress address)
    {
        if (address.IsIPv4MappedToIPv6)
        {
            return IsPublicAddress(address.MapToIPv4());
        }

        if (IPAddress.IsLoopback(address) || address.Equals(IPAddress.Any) || address.Equals(IPAddress.IPv6Any)
            || address.IsIPv6LinkLocal || address.IsIPv6Multicast)
        {
            return false;
        }

        var bytes = address.GetAddressBytes();
        if (address.AddressFamily == AddressFamily.InterNetworkV6)
        {
            // Only globally routable 2000::/3 is accepted; exclude transition and documentation ranges.
            return (bytes[0] & 0xE0) == 0x20
                   && !(bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x0D && bytes[3] == 0xB8)
                   && !(bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x00 && bytes[3] == 0x02)
                   && !(bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x00
                        && ((bytes[3] & 0xF0) is 0x10 or 0x20))
                   && !(bytes[0] == 0x20 && bytes[1] == 0x02)
                   && !(bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x00 && bytes[3] == 0x00);
        }

        if (address.AddressFamily != AddressFamily.InterNetwork)
        {
            return false;
        }

        return !(bytes[0] == 0)
               && bytes[0] != 10
               && bytes[0] != 127
               && !(bytes[0] == 169 && bytes[1] == 254)
               && !(bytes[0] == 172 && bytes[1] is >= 16 and <= 31)
               && !(bytes[0] == 192 && bytes[1] == 168)
               && !(bytes[0] == 100 && bytes[1] is >= 64 and <= 127)
               && !(bytes[0] == 192 && bytes[1] == 0 && bytes[2] == 0)
               && !(bytes[0] == 192 && bytes[1] == 0 && bytes[2] == 2)
               && !(bytes[0] == 192 && bytes[1] == 88 && bytes[2] == 99)
               && !(bytes[0] == 198 && bytes[1] is 18 or 19)
               && !(bytes[0] == 198 && bytes[1] == 51 && bytes[2] == 100)
               && !(bytes[0] == 203 && bytes[1] == 0 && bytes[2] == 113)
               && bytes[0] < 224;
    }

    private sealed class WebhookTargetRejectedException : Exception
    {
    }
}
