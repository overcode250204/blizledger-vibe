namespace notification_service.Models;

public sealed class WebhookSubscription
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public Guid TenantId { get; set; }
    public string WebhookUrl { get; set; } = string.Empty;
    public string SecretCiphertext { get; set; } = string.Empty;
    public List<string> EventTypes { get; set; } = [];
    public bool IsActive { get; set; } = true;
    public DateTime CreatedAt { get; set; } = DateTime.UtcNow;
    public DateTime? DisabledAt { get; set; }
    public DateTime? LastDeliveryAt { get; set; }
    public bool? LastDeliverySucceeded { get; set; }
    public long DeliverySuccessCount { get; set; }
    public long DeliveryFailureCount { get; set; }
    public int ConsecutiveFailures { get; set; }
}
