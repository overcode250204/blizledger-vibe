namespace notification_service.Models;

public sealed record CreateWebhookRequest(string Url, IReadOnlyList<string> EventTypes);

public sealed record WebhookSubscriptionResponse(
    Guid Id,
    Guid TenantId,
    string Url,
    IReadOnlyList<string> EventTypes,
    string Status,
    double SuccessRate,
    DateTime? LastDeliveryAt,
    DateTime CreatedAt);

public sealed record CreateWebhookResponse(
    Guid Id,
    Guid TenantId,
    string Url,
    IReadOnlyList<string> EventTypes,
    string Status,
    double SuccessRate,
    DateTime? LastDeliveryAt,
    DateTime CreatedAt,
    string Secret);

public sealed record WebhookDeliveryResponse(
    Guid Id,
    Guid SubscriptionId,
    string EventId,
    string EventType,
    string Status,
    int? HttpStatus,
    string? FailureReason,
    int AttemptCount,
    DateTime? NextAttemptAt,
    bool IsTest,
    DateTime CreatedAt,
    DateTime UpdatedAt);

public sealed record WebhookTestResponse(bool Delivered, int StatusCode, long DurationMs);
