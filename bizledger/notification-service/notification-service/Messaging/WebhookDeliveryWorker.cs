using System.Security.Cryptography;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;
using MongoDB.Driver;
using notification_service.Data;
using notification_service.Models;

namespace notification_service.Messaging;

public sealed class WebhookDeliveryWorker : BackgroundService
{
    private const int MaximumAttempts = 8;
    private readonly MongoDbContext _dbContext;
    private readonly WebhookHttpSender _httpSender;
    private readonly ILogger<WebhookDeliveryWorker> _logger;

    public WebhookDeliveryWorker(
        MongoDbContext dbContext,
        WebhookHttpSender httpSender,
        ILogger<WebhookDeliveryWorker> logger)
    {
        _dbContext = dbContext;
        _httpSender = httpSender;
        _logger = logger;
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                var delivery = await ClaimNextAsync(stoppingToken);
                if (delivery is null)
                {
                    await Task.Delay(TimeSpan.FromMilliseconds(750), stoppingToken);
                    continue;
                }

                await ProcessAsync(delivery, stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                break;
            }
            catch (Exception exception)
            {
                _logger.LogError(
                    "Webhook delivery worker iteration failed ({ErrorType}); retrying after a short delay.",
                    exception.GetType().Name);
                await Task.Delay(TimeSpan.FromSeconds(2), stoppingToken);
            }
        }
    }

    private async Task<WebhookDeliveryLog?> ClaimNextAsync(CancellationToken cancellationToken)
    {
        var now = DateTime.UtcNow;
        var dueRetry = Builders<WebhookDeliveryLog>.Filter.And(
            Builders<WebhookDeliveryLog>.Filter.In(
                item => item.Status,
                [WebhookDeliveryStatus.Pending, WebhookDeliveryStatus.Retry]),
            Builders<WebhookDeliveryLog>.Filter.Lte(item => item.NextAttemptAt, now));
        var expiredLease = Builders<WebhookDeliveryLog>.Filter.And(
            Builders<WebhookDeliveryLog>.Filter.Eq(item => item.Status, WebhookDeliveryStatus.InProgress),
            Builders<WebhookDeliveryLog>.Filter.Lte(item => item.LeaseUntil, now));
        var filter = Builders<WebhookDeliveryLog>.Filter.Or(dueRetry, expiredLease);
        var update = Builders<WebhookDeliveryLog>.Update
            .Set(item => item.Status, WebhookDeliveryStatus.InProgress)
            .Set(item => item.LeaseUntil, now.AddMinutes(1))
            .Set(item => item.UpdatedAt, now)
            .Inc(item => item.AttemptCount, 1);
        var options = new FindOneAndUpdateOptions<WebhookDeliveryLog>
        {
            ReturnDocument = ReturnDocument.After,
            Sort = Builders<WebhookDeliveryLog>.Sort.Ascending(item => item.NextAttemptAt)
        };
        return await _dbContext.WebhookDeliveryLogs.FindOneAndUpdateAsync(
            filter,
            update,
            options,
            cancellationToken);
    }

    private async Task ProcessAsync(WebhookDeliveryLog delivery, CancellationToken cancellationToken)
    {
        var subscription = await _dbContext.WebhookSubscriptions.Find(
                item => item.Id == delivery.SubscriptionId
                        && item.TenantId == delivery.TenantId
                        && item.IsActive)
            .FirstOrDefaultAsync(cancellationToken);
        if (subscription is null)
        {
            await FinishWithoutAttemptAsync(delivery, WebhookDeliveryStatus.Cancelled, "subscription_disabled", cancellationToken);
            return;
        }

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

        var now = DateTime.UtcNow;
        var attemptNumber = delivery.AttemptCount;
        var terminalHttpFailure = result.StatusCode is >= 300 and < 500
                                  && result.StatusCode is not 408 and not 429;
        var deadLetter = result.Delivered || terminalHttpFailure || attemptNumber >= MaximumAttempts;
        var nextStatus = result.Delivered
            ? WebhookDeliveryStatus.Succeeded
            : deadLetter
                ? WebhookDeliveryStatus.DeadLetter
                : WebhookDeliveryStatus.Retry;
        var nextAttempt = nextStatus == WebhookDeliveryStatus.Retry
            ? now.Add(GetRetryDelay(attemptNumber))
            : now;

        var logUpdate = Builders<WebhookDeliveryLog>.Update
            .Set(item => item.Status, nextStatus)
            .Set(item => item.HttpStatus, result.StatusCode == 0 ? null : result.StatusCode)
            .Set(item => item.FailureReason, result.FailureReason)
            .Set(item => item.AttemptCount, attemptNumber)
            .Set(item => item.NextAttemptAt, nextAttempt)
            .Set(item => item.LeaseUntil, (DateTime?)null)
            .Set(item => item.UpdatedAt, now);
        await _dbContext.WebhookDeliveryLogs.UpdateOneAsync(
            item => item.Id == delivery.Id && item.Status == WebhookDeliveryStatus.InProgress,
            logUpdate,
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
            item => item.Id == subscription.Id && item.TenantId == delivery.TenantId,
            subscriptionUpdate,
            cancellationToken: cancellationToken);
    }

    private Task FinishWithoutAttemptAsync(
        WebhookDeliveryLog delivery,
        string status,
        string reason,
        CancellationToken cancellationToken)
    {
        var update = Builders<WebhookDeliveryLog>.Update
            .Set(item => item.Status, status)
            .Set(item => item.FailureReason, reason)
            .Set(item => item.LeaseUntil, (DateTime?)null)
            .Set(item => item.UpdatedAt, DateTime.UtcNow);
        return _dbContext.WebhookDeliveryLogs.UpdateOneAsync(
            item => item.Id == delivery.Id && item.Status == WebhookDeliveryStatus.InProgress,
            update,
            cancellationToken: cancellationToken);
    }

    private static TimeSpan GetRetryDelay(int attemptNumber)
    {
        var seconds = Math.Min(21600, 5 * Math.Pow(2, Math.Max(0, attemptNumber - 1)));
        return TimeSpan.FromSeconds(seconds);
    }
}
