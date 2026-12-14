namespace notification_service.Messaging;

public interface IWebhookDeliveryQueue
{
    Task EnqueueAsync(EventEnvelope envelope, CancellationToken cancellationToken);
}
