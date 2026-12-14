using Microsoft.AspNetCore.SignalR;
using notification_service.Models;
using notification_service.Security;

namespace notification_service.Messaging;

public sealed class SignalRNotificationEventPublisher : INotificationEventPublisher
{
    private readonly IHubContext<NotificationHub> _hubContext;

    public SignalRNotificationEventPublisher(IHubContext<NotificationHub> hubContext)
    {
        _hubContext = hubContext;
    }

    public Task PublishAsync(
        string tenantGroupName,
        Notification notification,
        CancellationToken cancellationToken)
    {
        var targetGroup = notification.RecipientUserId is Guid recipientUserId
            ? NotificationTenantGroupName.ForUser(notification.TenantId, recipientUserId)
            : tenantGroupName;
        return _hubContext.Clients.Group(targetGroup).SendAsync(
            "ReceiveNotification",
            new
            {
                id = notification.Id,
                eventType = notification.EventType,
                message = notification.Message,
                createdAt = notification.CreatedAt
            },
            cancellationToken);
    }
}
