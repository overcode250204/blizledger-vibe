using notification_service.Models;

namespace notification_service.Messaging;

public interface INotificationEventStore
{
    Task<bool> IsProcessedAsync(string eventId, CancellationToken cancellationToken);

    Task UpsertNotificationAsync(Notification notification, CancellationToken cancellationToken);

    Task MarkProcessedAsync(string eventId, string eventType, CancellationToken cancellationToken);
}
