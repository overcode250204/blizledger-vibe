namespace notification_service.Models
{
    public sealed record NotificationResponse(
        Guid Id,
        string EventType,
        string Message,
        bool IsRead,
        DateTime CreatedAt);

public sealed record NotificationRealtimeResponse(string Type, string Payload, DateTime Ts);
}
