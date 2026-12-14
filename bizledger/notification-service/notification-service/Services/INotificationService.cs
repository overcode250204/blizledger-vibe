using notification_service.Models;

namespace notification_service.Services
{
    public interface INotificationService
    {
        Task<List<Notification>> GetNotificationsAsync(Guid tenantId);
        Task<List<Notification>> GetNotificationsAsync(Guid tenantId, Guid userId) =>
            GetNotificationsAsync(tenantId);
        Task<bool> MarkAsReadAsync(Guid id, Guid tenantId);
        Task<bool> MarkAsReadAsync(Guid id, Guid tenantId, Guid userId) =>
            MarkAsReadAsync(id, tenantId);
        Task MarkAllAsReadAsync(Guid tenantId);
        Task MarkAllAsReadAsync(Guid tenantId, Guid userId) => MarkAllAsReadAsync(tenantId);

        async Task<long> GetUnreadCountAsync(Guid tenantId, Guid userId)
        {
            var notifications = await GetNotificationsAsync(tenantId, userId);
            return notifications.LongCount(notification => !notification.IsRead);
        }

        Task<List<Notification>> GetRealtimeSnapshotAsync(Guid tenantId, Guid userId) =>
            GetNotificationsAsync(tenantId, userId);
    }
}
