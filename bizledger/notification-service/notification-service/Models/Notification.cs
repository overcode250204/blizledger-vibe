namespace notification_service.Models
{
    public class Notification
    {
        public Guid Id { get; set; } = Guid.NewGuid();

        public string EventId { get; set; } = string.Empty;

        public Guid TenantId { get; set; }

        public Guid? RecipientUserId { get; set; }

        public string EventType { get; set; } = string.Empty;

        public string Message { get; set; } = string.Empty;

        public bool IsRead { get; set; } = false;

        public DateTime CreatedAt { get; set; } = DateTime.UtcNow;
    }
}
