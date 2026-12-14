using Microsoft.Extensions.Logging;
using notification_service.Models;
using notification_service.Security;
using System.Text.Json;

namespace notification_service.Messaging;

public sealed class NotificationEventProcessor
{
    private readonly INotificationEventStore _eventStore;
    private readonly INotificationEventPublisher _eventPublisher;
    private readonly IWebhookDeliveryQueue _webhookDeliveryQueue;
    private readonly INotificationErasureStore _notificationErasureStore;
    private readonly IComplianceErasureAcknowledgementPublisher _erasureAcknowledgementPublisher;
    private readonly ILogger<NotificationEventProcessor> _logger;

    // Retain the direct-construction seam used by existing notification processor callers.
    // The application DI container selects the full constructor with durable queues and acknowledgements.
    public NotificationEventProcessor(
        INotificationEventStore eventStore,
        INotificationEventPublisher eventPublisher,
        ILogger<NotificationEventProcessor> logger)
        : this(
            eventStore,
            eventPublisher,
            new NoopWebhookDeliveryQueue(),
            new NoopNotificationErasureStore(),
            new NoopComplianceErasureAcknowledgementPublisher(),
            logger)
    {
    }

    public NotificationEventProcessor(
        INotificationEventStore eventStore,
        INotificationEventPublisher eventPublisher,
        IWebhookDeliveryQueue webhookDeliveryQueue,
        ILogger<NotificationEventProcessor> logger)
        : this(
            eventStore,
            eventPublisher,
            webhookDeliveryQueue,
            new NoopNotificationErasureStore(),
            new NoopComplianceErasureAcknowledgementPublisher(),
            logger)
    {
    }

    public NotificationEventProcessor(
        INotificationEventStore eventStore,
        INotificationEventPublisher eventPublisher,
        IWebhookDeliveryQueue webhookDeliveryQueue,
        IComplianceErasureAcknowledgementPublisher erasureAcknowledgementPublisher,
        ILogger<NotificationEventProcessor> logger)
        : this(
            eventStore,
            eventPublisher,
            webhookDeliveryQueue,
            new NoopNotificationErasureStore(),
            erasureAcknowledgementPublisher,
            logger)
    {
    }

    public NotificationEventProcessor(
        INotificationEventStore eventStore,
        INotificationEventPublisher eventPublisher,
        IWebhookDeliveryQueue webhookDeliveryQueue,
        INotificationErasureStore notificationErasureStore,
        IComplianceErasureAcknowledgementPublisher erasureAcknowledgementPublisher,
        ILogger<NotificationEventProcessor> logger)
    {
        _eventStore = eventStore;
        _eventPublisher = eventPublisher;
        _webhookDeliveryQueue = webhookDeliveryQueue;
        _notificationErasureStore = notificationErasureStore;
        _erasureAcknowledgementPublisher = erasureAcknowledgementPublisher;
        _logger = logger;
    }

    public async Task ProcessAsync(
        EventEnvelope envelope,
        string originTopic,
        CancellationToken cancellationToken)
    {
        if (!Guid.TryParse(envelope.EventId, out var notificationId) || notificationId == Guid.Empty)
        {
            throw new InvalidOperationException("Kafka event must have a valid UUID eventId.");
        }

        if (!NotificationTenantGroupName.TryNormalize(envelope.TenantId, out var tenantGroupName))
        {
            throw new InvalidOperationException($"Event {envelope.EventId} has an invalid tenant ID.");
        }

        if (await _eventStore.IsProcessedAsync(envelope.EventId, cancellationToken))
        {
            _logger.LogWarning("[Inbox] Event {EventId} previously processed. Deduplicating.", envelope.EventId);
            return;
        }

        if (envelope.EventType == "compliance.data-erasure.requested")
        {
            await ProcessDataErasureAsync(envelope, tenantGroupName, cancellationToken);
            return;
        }

        if (envelope.EventType.StartsWith("compliance.data-erasure.", StringComparison.Ordinal))
        {
            // Acknowledgements are consumed by Identity. Never fan compliance events
            // back out as notifications or webhook deliveries.
            await _eventStore.MarkProcessedAsync(envelope.EventId, envelope.EventType, cancellationToken);
            return;
        }

        _logger.LogInformation(
            "Processing event {EventId} of type {EventType} from topic {Topic}.",
            envelope.EventId,
            envelope.EventType,
            originTopic);

        var message = BuildNotificationMessage(envelope);
        if (!string.IsNullOrEmpty(message))
        {
            var notification = new Notification
            {
                Id = notificationId,
                EventId = envelope.EventId,
                TenantId = Guid.Parse(tenantGroupName),
                RecipientUserId = GetRecipientUserId(envelope),
                EventType = envelope.EventType,
                Message = message,
                IsRead = false,
                CreatedAt = DateTime.UtcNow
            };

            // Persist by event ID before publishing. Replays replace the same record,
            // so a failed SignalR send cannot lose the notification or create duplicates.
            await _eventStore.UpsertNotificationAsync(notification, cancellationToken);
            await _eventPublisher.PublishAsync(tenantGroupName, notification, cancellationToken);
        }

        // Enqueue webhook deliveries durably before marking the inbox event complete.
        // The queue uses (subscription,event) uniqueness, so Kafka redelivery is safe.
        await _webhookDeliveryQueue.EnqueueAsync(envelope, cancellationToken);

        // Mark the inbox only after durable side effects succeed. A failure before this
        // point leaves the Kafka offset uncommitted and allows a safe replay.
        await _eventStore.MarkProcessedAsync(envelope.EventId, envelope.EventType, cancellationToken);
    }

    private async Task ProcessDataErasureAsync(
        EventEnvelope envelope,
        string tenantId,
        CancellationToken cancellationToken)
    {
        if (!string.Equals(envelope.Source, "identity-service", StringComparison.Ordinal))
        {
            throw new InvalidDataException("Data erasure requests must originate from Identity.");
        }

        if (envelope.Data.ValueKind != JsonValueKind.Object
            || !envelope.Data.TryGetProperty("requestId", out var requestValue)
            || requestValue.ValueKind != JsonValueKind.String
            || !Guid.TryParse(requestValue.GetString(), out var requestId)
            || requestId == Guid.Empty
            || !envelope.Data.TryGetProperty("subjectId", out var subjectValue)
            || subjectValue.ValueKind != JsonValueKind.String
            || !Guid.TryParse(subjectValue.GetString(), out var subjectId)
            || subjectId == Guid.Empty
            || !Guid.TryParse(tenantId, out var tenantGuid)
            || tenantGuid == Guid.Empty)
        {
            throw new InvalidDataException("Data erasure request is missing a valid request, subject, or tenant ID.");
        }

        // Only recipient-bound notifications can be attributed to this subject.
        // Tenant-wide notifications are retained because they are shared records.
        var deletedCount = await _notificationErasureStore.DeleteRecipientNotificationsAsync(
            tenantGuid,
            subjectId,
            cancellationToken);

        await _erasureAcknowledgementPublisher.PublishNotificationsErasedAsync(
            tenantGuid,
            requestId,
            subjectId,
            deletedCount,
            cancellationToken);

        await _eventStore.MarkProcessedAsync(envelope.EventId, envelope.EventType, cancellationToken);
    }

    private string BuildNotificationMessage(EventEnvelope envelope)
    {
        try
        {
            return envelope.EventType switch
            {
                "order.approved" => $"Đơn hàng {envelope.Data.GetProperty("orderId").GetString()} đã được phê duyệt thành công.",
                "order.cancelled" => $"Đơn hàng {envelope.Data.GetProperty("orderId").GetString()} đã bị huỷ. Lý do: {envelope.Data.GetProperty("reason").GetString()}",
                "payment.succeeded" => $"Thanh toán hóa đơn cho đơn hàng {envelope.Data.GetProperty("orderId").GetString()} đã được xác nhận thành công.",
                "payment.failed" => $"Thanh toán hóa đơn cho đơn hàng {envelope.Data.GetProperty("orderId").GetString()} thất bại.",
                "inventory.low_stock" => $"Sản phẩm {envelope.Data.GetProperty("sku").GetString()} đang ở mức tồn kho thấp (< {envelope.Data.GetProperty("threshold").GetInt32()}).",
                "invoice.created" => $"Hoá đơn mới {envelope.Data.GetProperty("invoiceId").GetString()} cho đơn hàng {envelope.Data.GetProperty("orderId").GetString()} đã được xuất bản.",
                _ => string.Empty
            };
        }
        catch (Exception exception)
        {
            _logger.LogWarning(exception, "Could not map fields for notification type: {Type}", envelope.EventType);
            return $"Sự kiện {envelope.EventType} đã xảy ra.";
        }
    }

    private static Guid? GetRecipientUserId(EventEnvelope envelope)
    {
        if (!string.IsNullOrWhiteSpace(envelope.RecipientUserId))
        {
            if (Guid.TryParse(envelope.RecipientUserId, out var envelopeRecipientId)
                && envelopeRecipientId != Guid.Empty)
            {
                return envelopeRecipientId;
            }

            throw new InvalidDataException("Kafka event has an invalid recipientUserId.");
        }

        var data = envelope.Data;
        if (data.ValueKind != JsonValueKind.Object)
        {
            return null;
        }

        foreach (var propertyName in new[] { "recipientUserId" })
        {
            if (!data.TryGetProperty(propertyName, out var value))
            {
                continue;
            }

            if (value.ValueKind == JsonValueKind.String
                && Guid.TryParse(value.GetString(), out var userId)
                && userId != Guid.Empty)
            {
                return userId;
            }

            throw new InvalidDataException($"Kafka event has an invalid {propertyName} recipient.");
        }

        return null;
    }

    private sealed class NoopWebhookDeliveryQueue : IWebhookDeliveryQueue
    {
        public Task EnqueueAsync(EventEnvelope envelope, CancellationToken cancellationToken) => Task.CompletedTask;
    }

    private sealed class NoopNotificationErasureStore : INotificationErasureStore
    {
        public Task<long> DeleteRecipientNotificationsAsync(
            Guid tenantId,
            Guid recipientUserId,
            CancellationToken cancellationToken) => Task.FromResult(0L);
    }

    private sealed class NoopComplianceErasureAcknowledgementPublisher : IComplianceErasureAcknowledgementPublisher
    {
        public Task PublishNotificationsErasedAsync(
            Guid tenantId,
            Guid requestId,
            Guid subjectId,
            long deletedNotificationCount,
            CancellationToken cancellationToken) => Task.CompletedTask;
    }
}
