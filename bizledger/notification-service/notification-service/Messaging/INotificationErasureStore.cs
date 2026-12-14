namespace notification_service.Messaging;

public interface INotificationErasureStore
{
    Task<long> DeleteRecipientNotificationsAsync(
        Guid tenantId,
        Guid recipientUserId,
        CancellationToken cancellationToken);
}
