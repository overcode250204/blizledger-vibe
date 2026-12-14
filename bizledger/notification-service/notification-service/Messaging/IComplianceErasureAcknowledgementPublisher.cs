namespace notification_service.Messaging;

public interface IComplianceErasureAcknowledgementPublisher
{
    Task PublishNotificationsErasedAsync(
        Guid tenantId,
        Guid requestId,
        Guid subjectId,
        long deletedNotificationCount,
        CancellationToken cancellationToken);
}
