using MongoDB.Driver;
using notification_service.Data;
using notification_service.Models;

namespace notification_service.Services.impl
{
    public class NotificationService : INotificationService
    {
        private readonly MongoDbContext _dbContext;

        public NotificationService(MongoDbContext dbContext)
        {
            _dbContext = dbContext;
        }

        public async Task<List<Notification>> GetNotificationsAsync(Guid tenantId)
            => await GetNotificationsAsync(tenantId, Guid.Empty);

        public async Task<List<Notification>> GetNotificationsAsync(Guid tenantId, Guid userId)
        {
            return await _dbContext.Notifications
                .Find(notification => notification.TenantId == tenantId
                                      && (notification.RecipientUserId == null
                                          || notification.RecipientUserId == userId))
                .SortByDescending(notification => notification.CreatedAt)
                .Limit(50)
                .ToListAsync();
        }

        public async Task<bool> MarkAsReadAsync(Guid id, Guid tenantId)
            => await MarkAsReadAsync(id, tenantId, Guid.Empty);

        public async Task<bool> MarkAsReadAsync(Guid id, Guid tenantId, Guid userId)
        {
            var result = await _dbContext.Notifications.UpdateOneAsync(
                notification => notification.Id == id
                                && notification.TenantId == tenantId
                                && (notification.RecipientUserId == null
                                    || notification.RecipientUserId == userId),
                Builders<Notification>.Update.Set(notification => notification.IsRead, true));
            return result.MatchedCount > 0;
        }

        public async Task MarkAllAsReadAsync(Guid tenantId)
            => await MarkAllAsReadAsync(tenantId, Guid.Empty);

        public async Task MarkAllAsReadAsync(Guid tenantId, Guid userId)
        {
            await _dbContext.Notifications.UpdateManyAsync(
                notification => notification.TenantId == tenantId
                                && !notification.IsRead
                                && (notification.RecipientUserId == null
                                    || notification.RecipientUserId == userId),
                Builders<Notification>.Update.Set(notification => notification.IsRead, true));
        }

        public Task<long> GetUnreadCountAsync(Guid tenantId, Guid userId)
        {
            return _dbContext.Notifications.CountDocumentsAsync(notification =>
                notification.TenantId == tenantId
                && !notification.IsRead
                && (notification.RecipientUserId == null
                    || notification.RecipientUserId == userId));
        }
    }
}
