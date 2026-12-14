using System.Security.Cryptography;
using System.Text.Json;
using MongoDB.Driver;
using notification_service.Data;
using notification_service.Messaging;
using notification_service.Models;
using notification_service.Security;

namespace notification_service.Services.impl;

public sealed class WebhookService : IWebhookService
{
    private static readonly HashSet<string> AllowedEventTypes = new(StringComparer.Ordinal)
    {
        "order.status_changed", "order.approved", "order.cancelled",
        "inventory.low_stock", "inventory.ttl_expiring",
        "payment.succeeded", "payment.failed"
    };

    private readonly MongoDbContext _dbContext;
    private readonly WebhookSecretProtector _secretProtector;
    private readonly WebhookHttpSender _httpSender;

    public WebhookService(
        MongoDbContext dbContext,
        WebhookSecretProtector secretProtector,
        WebhookHttpSender httpSender)
    {
        _dbContext = dbContext;
        _secretProtector = secretProtector;
        _httpSender = httpSender;
    }

    public async Task<IReadOnlyList<WebhookSubscriptionResponse>> GetWebhooksAsync(
        Guid tenantId,
        CancellationToken cancellationToken)
    {
        var subscriptions = await _dbContext.WebhookSubscriptions
            .Find(subscription => subscription.TenantId == tenantId)
            .SortByDescending(subscription => subscription.CreatedAt)
            .Limit(200)
            .ToListAsync(cancellationToken);
        return subscriptions.Select(MapSubscription).ToArray();
    }

    public async Task<CreateWebhookResponse> CreateWebhookAsync(
        Guid tenantId,
        CreateWebhookRequest request,
        CancellationToken cancellationToken)
    {
        if (tenantId == Guid.Empty)
        {
            throw new ArgumentException("A trusted tenant identity is required.");
        }

        if (request.Url is null || !WebhookHttpSender.IsValidPublicHttpsTarget(request.Url, out var target))
        {
            throw new ArgumentException("Webhook URL must be an absolute HTTPS URL without credentials.");
        }

        if (target is null || !await WebhookHttpSender.HasOnlyPublicAddressesAsync(target, cancellationToken))
        {
            throw new ArgumentException("Webhook URL must resolve exclusively to public IP addresses.");
        }

        if (request.EventTypes is null || request.EventTypes.Count is < 1 or > 30)
        {
            throw new ArgumentException("Select between 1 and 30 webhook event types.");
        }

        var eventTypes = request.EventTypes
            .Where(value => !string.IsNullOrWhiteSpace(value))
            .Distinct(StringComparer.Ordinal)
            .ToArray();
        if (eventTypes.Length == 0 || eventTypes.Any(value => !AllowedEventTypes.Contains(value)))
        {
            throw new ArgumentException("One or more webhook event types are unsupported.");
        }

        // DNS is checked again by the pinned connection callback on every new socket,
        // which closes the DNS-rebinding gap between registration and delivery.
        var subscriptionId = Guid.NewGuid();
        var secretBytes = RandomNumberGenerator.GetBytes(32);
        var secret = "whsec_" + Convert.ToBase64String(secretBytes)
            .TrimEnd('=')
            .Replace('+', '-')
            .Replace('/', '_');
        CryptographicOperations.ZeroMemory(secretBytes);

        var subscription = new WebhookSubscription
        {
            Id = subscriptionId,
            TenantId = tenantId,
            WebhookUrl = request.Url,
            SecretCiphertext = _secretProtector.Protect(tenantId, subscriptionId, secret),
            EventTypes = eventTypes.ToList(),
            CreatedAt = DateTime.UtcNow,
            IsActive = true
        };

        await _dbContext.WebhookSubscriptions.InsertOneAsync(
            subscription,
            cancellationToken: cancellationToken);

        var response = MapSubscription(subscription);
        return new CreateWebhookResponse(
            response.Id,
            response.TenantId,
            response.Url,
            response.EventTypes,
            response.Status,
            response.SuccessRate,
            response.LastDeliveryAt,
            response.CreatedAt,
            secret);
    }

    public async Task<bool> DeleteWebhookAsync(Guid id, Guid tenantId, CancellationToken cancellationToken)
    {
        var update = Builders<WebhookSubscription>.Update
            .Set(subscription => subscription.IsActive, false)
            .Set(subscription => subscription.DisabledAt, DateTime.UtcNow);
        var result = await _dbContext.WebhookSubscriptions.UpdateOneAsync(
            subscription => subscription.Id == id && subscription.TenantId == tenantId && subscription.IsActive,
            update,
            cancellationToken: cancellationToken);
        return result.ModifiedCount > 0;
    }

    public async Task<IReadOnlyList<WebhookDeliveryResponse>?> GetDeliveriesAsync(
        Guid id,
        Guid tenantId,
        int page,
        int pageSize,
        CancellationToken cancellationToken)
    {
        var exists = await _dbContext.WebhookSubscriptions.Find(
                subscription => subscription.Id == id && subscription.TenantId == tenantId)
            .AnyAsync(cancellationToken);
        if (!exists)
        {
            return null;
        }

        var logs = await _dbContext.WebhookDeliveryLogs
            .Find(log => log.SubscriptionId == id && log.TenantId == tenantId)
            .SortByDescending(log => log.CreatedAt)
            .Skip(page * pageSize)
            .Limit(pageSize)
            .ToListAsync(cancellationToken);
        return logs.Select(MapDelivery).ToArray();
    }

    public async Task<WebhookTestResponse?> TestWebhookAsync(
        Guid id,
        Guid tenantId,
        CancellationToken cancellationToken)
    {
        var subscription = await _dbContext.WebhookSubscriptions.Find(
                item => item.Id == id && item.TenantId == tenantId && item.IsActive)
            .FirstOrDefaultAsync(cancellationToken);
        if (subscription is null)
        {
            return null;
        }

        var eventId = Guid.NewGuid().ToString("D");
        var payload = JsonSerializer.Serialize(new
        {
            eventId,
            eventType = "webhook.test",
            eventVersion = 1,
            occurredAt = DateTime.UtcNow,
            tenantId,
            data = new { message = "BizLedger webhook test delivery." }
        });
        var now = DateTime.UtcNow;
        var delivery = new WebhookDeliveryLog
        {
            SubscriptionId = subscription.Id,
            TenantId = tenantId,
            EventId = eventId,
            EventType = "webhook.test",
            Payload = payload,
            Status = WebhookDeliveryStatus.InProgress,
            IsTest = true,
            AttemptCount = 1,
            LeaseUntil = now.AddMinutes(2),
            CreatedAt = now,
            UpdatedAt = now
        };
        await _dbContext.WebhookDeliveryLogs.InsertOneAsync(delivery, cancellationToken: cancellationToken);

        WebhookAttemptResult result;
        try
        {
            result = await _httpSender.SendAsync(subscription, delivery, cancellationToken);
        }
        catch (OperationCanceledException) when (cancellationToken.IsCancellationRequested)
        {
            throw;
        }
        catch (Exception exception) when (exception is CryptographicException or FormatException)
        {
            result = new WebhookAttemptResult(false, 0, "secret_unavailable", 0);
        }

        await CompleteAttemptAsync(subscription, delivery, result, cancellationToken);
        return new WebhookTestResponse(result.Delivered, result.StatusCode, result.DurationMs);
    }

    private async Task CompleteAttemptAsync(
        WebhookSubscription subscription,
        WebhookDeliveryLog delivery,
        WebhookAttemptResult result,
        CancellationToken cancellationToken)
    {
        var now = DateTime.UtcNow;
        var status = result.Delivered
            ? WebhookDeliveryStatus.Succeeded
            : WebhookDeliveryStatus.DeadLetter;
        var update = Builders<WebhookDeliveryLog>.Update
            .Set(log => log.Status, status)
            .Set(log => log.HttpStatus, result.StatusCode == 0 ? null : result.StatusCode)
            .Set(log => log.FailureReason, result.FailureReason)
            .Set(log => log.LeaseUntil, (DateTime?)null)
            .Set(log => log.NextAttemptAt, now)
            .Set(log => log.UpdatedAt, now);
        await _dbContext.WebhookDeliveryLogs.UpdateOneAsync(
            log => log.Id == delivery.Id && log.TenantId == delivery.TenantId,
            update,
            cancellationToken: cancellationToken);

        var subscriptionUpdate = result.Delivered
            ? Builders<WebhookSubscription>.Update
                .Set(item => item.LastDeliveryAt, now)
                .Set(item => item.LastDeliverySucceeded, true)
                .Set(item => item.ConsecutiveFailures, 0)
                .Inc(item => item.DeliverySuccessCount, 1)
            : Builders<WebhookSubscription>.Update
                .Set(item => item.LastDeliveryAt, now)
                .Set(item => item.LastDeliverySucceeded, false)
                .Inc(item => item.ConsecutiveFailures, 1)
                .Inc(item => item.DeliveryFailureCount, 1);
        await _dbContext.WebhookSubscriptions.UpdateOneAsync(
            item => item.Id == subscription.Id && item.TenantId == subscription.TenantId,
            subscriptionUpdate,
            cancellationToken: cancellationToken);
    }

    internal static WebhookSubscriptionResponse MapSubscription(WebhookSubscription subscription)
    {
        var total = subscription.DeliverySuccessCount + subscription.DeliveryFailureCount;
        var status = !subscription.IsActive
            ? "paused"
            : subscription.ConsecutiveFailures >= 5
                ? "failing"
                : "active";
        var successRate = total == 0
            ? 0
            : Math.Round(subscription.DeliverySuccessCount * 100d / total, 1);
        return new WebhookSubscriptionResponse(
            subscription.Id,
            subscription.TenantId,
            subscription.WebhookUrl,
            subscription.EventTypes,
            status,
            successRate,
            subscription.LastDeliveryAt,
            subscription.CreatedAt);
    }

    private static WebhookDeliveryResponse MapDelivery(WebhookDeliveryLog delivery) => new(
        delivery.Id,
        delivery.SubscriptionId,
        delivery.EventId,
        delivery.EventType,
        delivery.Status,
        delivery.HttpStatus,
        delivery.FailureReason,
        delivery.AttemptCount,
        delivery.Status is WebhookDeliveryStatus.Pending or WebhookDeliveryStatus.Retry
            ? delivery.NextAttemptAt
            : null,
        delivery.IsTest,
        delivery.CreatedAt,
        delivery.UpdatedAt);
}
