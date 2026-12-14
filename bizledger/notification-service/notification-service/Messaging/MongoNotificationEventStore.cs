using MongoDB.Driver;
using notification_service.Data;
using notification_service.Models;

namespace notification_service.Messaging;

public sealed class MongoNotificationEventStore : INotificationEventStore, INotificationErasureStore
{
    private readonly MongoDbContext _dbContext;

    public MongoNotificationEventStore(MongoDbContext dbContext)
    {
        _dbContext = dbContext;
    }

    public Task<bool> IsProcessedAsync(string eventId, CancellationToken cancellationToken)
    {
        return _dbContext.InboxEvents
            .Find(item => item.EventId == eventId)
            .AnyAsync(cancellationToken);
    }

    public async Task UpsertNotificationAsync(Notification notification, CancellationToken cancellationToken)
    {
        await _dbContext.Notifications.ReplaceOneAsync(
            item => item.EventId == notification.EventId,
            notification,
            new ReplaceOptions { IsUpsert = true },
            cancellationToken);
    }

    public async Task<long> DeleteRecipientNotificationsAsync(
        Guid tenantId,
        Guid recipientUserId,
        CancellationToken cancellationToken)
    {
        var result = await _dbContext.Notifications.DeleteManyAsync(
            item => item.TenantId == tenantId && item.RecipientUserId == recipientUserId,
            cancellationToken);
        return result.DeletedCount;
    }

    public async Task MarkProcessedAsync(string eventId, string eventType, CancellationToken cancellationToken)
    {
        await _dbContext.InboxEvents.InsertOneAsync(
            new InboxEvent
            {
                EventId = eventId,
                EventType = eventType,
                ProcessedAt = DateTime.UtcNow
            },
            cancellationToken: cancellationToken);
    }
}
