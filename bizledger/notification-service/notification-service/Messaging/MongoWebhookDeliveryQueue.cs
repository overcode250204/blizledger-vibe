using MongoDB.Driver;
using notification_service.Data;
using notification_service.Models;

namespace notification_service.Messaging;

public sealed class MongoWebhookDeliveryQueue : IWebhookDeliveryQueue
{
    private readonly MongoDbContext _dbContext;

    public MongoWebhookDeliveryQueue(MongoDbContext dbContext) => _dbContext = dbContext;

    public async Task EnqueueAsync(EventEnvelope envelope, CancellationToken cancellationToken)
    {
        if (!Guid.TryParse(envelope.TenantId, out var tenantId) || tenantId == Guid.Empty
            || string.IsNullOrWhiteSpace(envelope.EventId)
            || string.IsNullOrWhiteSpace(envelope.EventType))
        {
            throw new InvalidDataException("Webhook event is missing a valid tenant, event ID or event type.");
        }

        var subscriptions = await _dbContext.WebhookSubscriptions
            .Find(subscription => subscription.TenantId == tenantId
                                  && subscription.IsActive
                                  && subscription.EventTypes.Contains(envelope.EventType))
            .ToListAsync(cancellationToken);
        if (subscriptions.Count == 0)
        {
            return;
        }

        var payload = System.Text.Json.JsonSerializer.Serialize(envelope);
        if (System.Text.Encoding.UTF8.GetByteCount(payload) > 256 * 1024)
        {
            throw new InvalidDataException("Webhook payload exceeds the 256 KiB delivery limit.");
        }

        var now = DateTime.UtcNow;
        var collection = _dbContext.WebhookDeliveryLogs;
        foreach (var subscription in subscriptions)
        {
            var delivery = new WebhookDeliveryLog
            {
                SubscriptionId = subscription.Id,
                TenantId = tenantId,
                EventId = envelope.EventId,
                EventType = envelope.EventType,
                Payload = payload,
                Status = WebhookDeliveryStatus.Pending,
                NextAttemptAt = now,
                CreatedAt = now,
                UpdatedAt = now
            };
            var filter = Builders<WebhookDeliveryLog>.Filter.And(
                Builders<WebhookDeliveryLog>.Filter.Eq(item => item.SubscriptionId, subscription.Id),
                Builders<WebhookDeliveryLog>.Filter.Eq(item => item.EventId, envelope.EventId));
            var update = Builders<WebhookDeliveryLog>.Update
                .SetOnInsert(item => item.Id, delivery.Id)
                .SetOnInsert(item => item.SubscriptionId, delivery.SubscriptionId)
                .SetOnInsert(item => item.TenantId, delivery.TenantId)
                .SetOnInsert(item => item.EventId, delivery.EventId)
                .SetOnInsert(item => item.EventType, delivery.EventType)
                .SetOnInsert(item => item.Payload, delivery.Payload)
                .SetOnInsert(item => item.Status, delivery.Status)
                .SetOnInsert(item => item.HttpStatus, delivery.HttpStatus)
                .SetOnInsert(item => item.FailureReason, delivery.FailureReason)
                .SetOnInsert(item => item.AttemptCount, delivery.AttemptCount)
                .SetOnInsert(item => item.NextAttemptAt, delivery.NextAttemptAt)
                .SetOnInsert(item => item.LeaseUntil, delivery.LeaseUntil)
                .SetOnInsert(item => item.IsTest, delivery.IsTest)
                .SetOnInsert(item => item.CreatedAt, delivery.CreatedAt)
                .SetOnInsert(item => item.UpdatedAt, delivery.UpdatedAt);
            await collection.UpdateOneAsync(
                filter,
                update,
                new UpdateOptions { IsUpsert = true },
                cancellationToken);
        }
    }
}
