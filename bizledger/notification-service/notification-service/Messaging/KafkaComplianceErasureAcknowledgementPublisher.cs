using Confluent.Kafka;
using System.Text.Json;

namespace notification_service.Messaging;

public sealed class KafkaComplianceErasureAcknowledgementPublisher :
    IComplianceErasureAcknowledgementPublisher,
    IDisposable
{
    private const string Topic = "compliance.events";
    private readonly IProducer<string, string> _producer;

    public KafkaComplianceErasureAcknowledgementPublisher(IConfiguration configuration)
    {
        var bootstrapServers = configuration["Kafka:BootstrapServers"] ?? "localhost:9092";
        _producer = new ProducerBuilder<string, string>(new ProducerConfig
        {
            BootstrapServers = bootstrapServers,
            EnableIdempotence = true,
            Acks = Acks.All
        }).Build();
    }

    public async Task PublishNotificationsErasedAsync(
        Guid tenantId,
        Guid requestId,
        Guid subjectId,
        long deletedNotificationCount,
        CancellationToken cancellationToken)
    {
        var occurredAt = DateTimeOffset.UtcNow;
        var envelope = new
        {
            eventId = Guid.NewGuid().ToString(),
            eventType = "compliance.data-erasure.service-processed",
            eventVersion = 1,
            occurredAt,
            source = "notification-service",
            tenantId = tenantId.ToString(),
            data = new
            {
                requestId = requestId.ToString(),
                subjectId = subjectId.ToString(),
                service = "notifications",
                deletedNotificationCount
            }
        };

        await _producer.ProduceAsync(
            Topic,
            new Message<string, string>
            {
                Key = requestId.ToString(),
                Value = JsonSerializer.Serialize(envelope)
            },
            cancellationToken);
    }

    public void Dispose() => _producer.Dispose();
}
