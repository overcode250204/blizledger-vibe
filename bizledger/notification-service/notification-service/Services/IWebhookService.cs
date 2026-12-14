using notification_service.Models;

namespace notification_service.Services;

public interface IWebhookService
{
    Task<IReadOnlyList<WebhookSubscriptionResponse>> GetWebhooksAsync(Guid tenantId, CancellationToken cancellationToken);
    Task<CreateWebhookResponse> CreateWebhookAsync(Guid tenantId, CreateWebhookRequest request, CancellationToken cancellationToken);
    Task<bool> DeleteWebhookAsync(Guid id, Guid tenantId, CancellationToken cancellationToken);
    Task<IReadOnlyList<WebhookDeliveryResponse>?> GetDeliveriesAsync(
        Guid id,
        Guid tenantId,
        int page,
        int pageSize,
        CancellationToken cancellationToken);
    Task<WebhookTestResponse?> TestWebhookAsync(Guid id, Guid tenantId, CancellationToken cancellationToken);
}
