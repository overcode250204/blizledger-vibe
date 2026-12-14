using Confluent.Kafka;
using System.Text.Json;

namespace notification_service.Messaging;

public sealed class KafkaConsumerService : BackgroundService
{
    private static readonly string[] Topics = ["order.events", "inventory.events", "payment.events", "compliance.events"];
    private readonly NotificationEventProcessor _eventProcessor;
    private readonly ILogger<KafkaConsumerService> _logger;
    private readonly string _bootstrapServers;
    private const string GroupId = "notification-group";

    public KafkaConsumerService(
        NotificationEventProcessor eventProcessor,
        ILogger<KafkaConsumerService> logger,
        IConfiguration configuration)
    {
        _eventProcessor = eventProcessor;
        _logger = logger;
        _bootstrapServers = configuration["Kafka:BootstrapServers"] ?? "localhost:9092";
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        await Task.Yield();

        var config = new ConsumerConfig
        {
            BootstrapServers = _bootstrapServers,
            GroupId = GroupId,
            AutoOffsetReset = AutoOffsetReset.Earliest,
            EnableAutoCommit = false
        };

        using var consumer = new ConsumerBuilder<string, string>(config).Build();
        consumer.Subscribe(Topics);

        _logger.LogInformation("[Kafka Consumer] Subscribed to topics: {Topics}", string.Join(", ", Topics));

        ConsumeResult<string, string>? pendingResult = null;
        try
        {
            while (!stoppingToken.IsCancellationRequested)
            {
                if (pendingResult is null)
                {
                    try
                    {
                        pendingResult = consumer.Consume(TimeSpan.FromMilliseconds(500));
                    }
                    catch (ConsumeException exception)
                    {
                        _logger.LogError(exception, "Kafka consumption exception");
                        await Task.Delay(TimeSpan.FromSeconds(2), stoppingToken);
                        continue;
                    }

                    if (pendingResult is null)
                    {
                        continue;
                    }
                }

                try
                {
                    var envelope = JsonSerializer.Deserialize<EventEnvelope>(pendingResult.Message.Value)
                                   ?? throw new InvalidDataException("Kafka event payload was JSON null.");

                    await _eventProcessor.ProcessAsync(envelope, pendingResult.Topic, stoppingToken);
                    consumer.Commit(pendingResult);
                    pendingResult = null;
                }
                catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
                {
                    break;
                }
                catch (Exception exception)
                {
                    // Keep this exact record pending. Consuming and committing a later
                    // offset would acknowledge this failed message and lose it.
                    var failedRecord = pendingResult;
                    if (failedRecord is null)
                    {
                        throw;
                    }

                    _logger.LogError(
                        exception,
                        "Failed to process Kafka record {Topic}[{Partition}]@{Offset}; its offset remains uncommitted and will be retried.",
                        failedRecord.Topic,
                        failedRecord.Partition.Value,
                        failedRecord.Offset.Value);
                    await Task.Delay(TimeSpan.FromSeconds(2), stoppingToken);
                }
            }
        }
        finally
        {
            consumer.Close();
        }
    }
}
