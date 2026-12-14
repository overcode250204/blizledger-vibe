using notification_service.Models;

namespace notification_service.Messaging;

public interface INotificationEventPublisher
{
    Task PublishAsync(string tenantGroupName, Notification notification, CancellationToken cancellationToken);
}
