using System.Text.Json;
using Microsoft.Extensions.Logging.Abstractions;
using notification_service.Messaging;
using notification_service.Models;
using Xunit;

namespace notification_service_tests;

public sealed class NotificationEventProcessorTests
{
    [Fact]
    public async Task PersistsPublishesThenMarksInbox()
    {
        var store = new InMemoryNotificationEventStore();
        var publisher = new RecordingNotificationEventPublisher(store.Operations);
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("order.approved", "{\"orderId\":\"order-42\"}");

        await processor.ProcessAsync(envelope, "order.events", CancellationToken.None);

        Assert.Equal(["inbox-check", "notification-upsert", "signalr-publish", "inbox-mark"], store.Operations);
        var notification = Assert.Single(store.Notifications.Values);
        Assert.Equal(Guid.Parse(envelope.EventId), notification.Id);
        Assert.Equal(envelope.EventId, notification.EventId);
        Assert.Equal(Guid.Parse(envelope.TenantId), notification.TenantId);
        Assert.Contains("order-42", notification.Message);
        Assert.Contains(Guid.Parse(envelope.TenantId).ToString("D"), publisher.Groups);
    }

    [Fact]
    public async Task PublishFailureLeavesInboxUnmarkedAndReplayReusesNotificationId()
    {
        var store = new InMemoryNotificationEventStore();
        var publisher = new RecordingNotificationEventPublisher(store.Operations) { FailNextPublish = true };
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("order.approved", "{\"orderId\":\"order-42\"}");

        await Assert.ThrowsAsync<IOException>(() =>
            processor.ProcessAsync(envelope, "order.events", CancellationToken.None));

        Assert.Empty(store.ProcessedEventIds);
        var firstNotificationId = Assert.Single(store.Notifications.Values).Id;

        await processor.ProcessAsync(envelope, "order.events", CancellationToken.None);

        Assert.Contains(envelope.EventId, store.ProcessedEventIds);
        Assert.Single(store.Notifications);
        Assert.Equal([firstNotificationId, firstNotificationId], publisher.NotificationIds);
    }

    [Fact]
    public async Task DuplicateInboxEventDoesNotUpsertOrPublishAgain()
    {
        var store = new InMemoryNotificationEventStore();
        var publisher = new RecordingNotificationEventPublisher(store.Operations);
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("order.approved", "{\"orderId\":\"order-42\"}");
        store.ProcessedEventIds.Add(envelope.EventId);

        await processor.ProcessAsync(envelope, "order.events", CancellationToken.None);

        Assert.Equal(["inbox-check"], store.Operations);
        Assert.Empty(store.Notifications);
        Assert.Empty(publisher.NotificationIds);
    }

    [Fact]
    public async Task InvalidEventOrTenantIdentityFailsBeforePersistence()
    {
        var store = new InMemoryNotificationEventStore();
        var publisher = new RecordingNotificationEventPublisher(store.Operations);
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("order.approved", "{\"orderId\":\"order-42\"}");
        envelope.EventId = "not-a-uuid";

        await Assert.ThrowsAsync<InvalidOperationException>(() =>
            processor.ProcessAsync(envelope, "order.events", CancellationToken.None));
        Assert.Empty(store.Operations);

        envelope.EventId = Guid.NewGuid().ToString("D");
        envelope.TenantId = "not-a-tenant-uuid";

        await Assert.ThrowsAsync<InvalidOperationException>(() =>
            processor.ProcessAsync(envelope, "order.events", CancellationToken.None));
        Assert.Empty(store.Operations);
    }

    [Fact]
    public async Task UnmappedEventIsMarkedProcessedWithoutCreatingNotification()
    {
        var store = new InMemoryNotificationEventStore();
        var publisher = new RecordingNotificationEventPublisher(store.Operations);
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("catalog.product_updated", "{}");

        await processor.ProcessAsync(envelope, "catalog.events", CancellationToken.None);

        Assert.Equal(["inbox-check", "inbox-mark"], store.Operations);
        Assert.Contains(envelope.EventId, store.ProcessedEventIds);
        Assert.Empty(store.Notifications);
        Assert.Empty(publisher.NotificationIds);
    }

    [Fact]
    public async Task InboxWriteFailureCanReplayWithoutDuplicatingPersistedNotification()
    {
        var store = new InMemoryNotificationEventStore { FailNextInboxMark = true };
        var publisher = new RecordingNotificationEventPublisher(store.Operations);
        var processor = CreateProcessor(store, publisher);
        var envelope = CreateEnvelope("order.approved", "{\"orderId\":\"order-42\"}");

        await Assert.ThrowsAsync<IOException>(() =>
            processor.ProcessAsync(envelope, "order.events", CancellationToken.None));
        var firstNotificationId = Assert.Single(store.Notifications.Values).Id;
        Assert.Empty(store.ProcessedEventIds);

        await processor.ProcessAsync(envelope, "order.events", CancellationToken.None);

        Assert.Single(store.Notifications);
        Assert.Contains(envelope.EventId, store.ProcessedEventIds);
        Assert.Equal([firstNotificationId, firstNotificationId], publisher.NotificationIds);
    }

    private static NotificationEventProcessor CreateProcessor(
        INotificationEventStore store,
        INotificationEventPublisher publisher)
    {
        return new NotificationEventProcessor(store, publisher, NullLogger<NotificationEventProcessor>.Instance);
    }

    private static EventEnvelope CreateEnvelope(string eventType, string dataJson)
    {
        using var document = JsonDocument.Parse(dataJson);
        return new EventEnvelope
        {
            EventId = Guid.NewGuid().ToString("D"),
            EventType = eventType,
            TenantId = Guid.NewGuid().ToString("D"),
            Data = document.RootElement.Clone()
        };
    }

    private sealed class InMemoryNotificationEventStore : INotificationEventStore
    {
        public HashSet<string> ProcessedEventIds { get; } = [];
        public Dictionary<string, Notification> Notifications { get; } = [];
        public List<string> Operations { get; } = [];
        public bool FailNextInboxMark { get; set; }

        public Task<bool> IsProcessedAsync(string eventId, CancellationToken cancellationToken)
        {
            Operations.Add("inbox-check");
            return Task.FromResult(ProcessedEventIds.Contains(eventId));
        }

        public Task UpsertNotificationAsync(Notification notification, CancellationToken cancellationToken)
        {
            Operations.Add("notification-upsert");
            Notifications[notification.EventId] = notification;
            return Task.CompletedTask;
        }

        public Task MarkProcessedAsync(string eventId, string eventType, CancellationToken cancellationToken)
        {
            Operations.Add("inbox-mark");
            if (FailNextInboxMark)
            {
                FailNextInboxMark = false;
                throw new IOException("Simulated inbox write failure.");
            }

            ProcessedEventIds.Add(eventId);
            return Task.CompletedTask;
        }
    }

    private sealed class RecordingNotificationEventPublisher : INotificationEventPublisher
    {
        private readonly List<string> _operations;

        public RecordingNotificationEventPublisher(List<string> operations)
        {
            _operations = operations;
        }

        public List<string> Groups { get; } = [];
        public List<Guid> NotificationIds { get; } = [];
        public bool FailNextPublish { get; set; }

        public Task PublishAsync(
            string tenantGroupName,
            Notification notification,
            CancellationToken cancellationToken)
        {
            _operations.Add("signalr-publish");
            Groups.Add(tenantGroupName);
            NotificationIds.Add(notification.Id);
            if (FailNextPublish)
            {
                FailNextPublish = false;
                throw new IOException("Simulated SignalR publish failure.");
            }

            return Task.CompletedTask;
        }
    }
}
