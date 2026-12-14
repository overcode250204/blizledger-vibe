using MongoDB.Driver;
using notification_service.Data;
using notification_service.Models;

namespace notification_service.Services.impl
{
    public class NotificationMetricsService : INotificationMetricsService
    {
        private readonly MongoDbContext _dbContext;

        public NotificationMetricsService(MongoDbContext dbContext)
        {
            _dbContext = dbContext;
        }

        public async Task<Dictionary<string, object>> GetDashboardMetricsAsync(Guid tenantId)
        {
            var totalNotifications = await _dbContext.Notifications.CountDocumentsAsync(notification => notification.TenantId == tenantId);
            var unreadCount = await _dbContext.Notifications.CountDocumentsAsync(
                notification => notification.TenantId == tenantId && !notification.IsRead);
            var subscriptionIds = await _dbContext.WebhookSubscriptions
                .Find(subscription => subscription.TenantId == tenantId)
                .Project(subscription => subscription.Id)
                .ToListAsync();

            long totalDeliveries = 0;
            long successfulDeliveries = 0;
            if (subscriptionIds.Count > 0)
            {
                totalDeliveries = await _dbContext.WebhookDeliveryLogs
                    .CountDocumentsAsync(log => subscriptionIds.Contains(log.SubscriptionId));
                successfulDeliveries = await _dbContext.WebhookDeliveryLogs
                    .CountDocumentsAsync(log => subscriptionIds.Contains(log.SubscriptionId)
                                                && log.Status == WebhookDeliveryStatus.Succeeded);
            }

            var successRate = totalDeliveries > 0
                ? (double)successfulDeliveries / totalDeliveries * 100.0
                : 100.0;

            return new Dictionary<string, object>
            {
                ["totalNotifications"] = totalNotifications,
                ["unreadNotifications"] = unreadCount,
                ["readNotifications"] = totalNotifications - unreadCount,
                ["totalWebhooks"] = subscriptionIds.Count,
                ["totalDeliveries"] = totalDeliveries,
                ["webhookSuccessRate"] = Math.Round(successRate, 1)
            };
        }
    }
}
