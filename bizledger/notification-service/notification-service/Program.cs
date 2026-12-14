using MongoDB.Driver;
using notification_service;
using notification_service.Data;
using notification_service.Messaging;
using notification_service.Models;
using notification_service.Services;
using notification_service.Services.impl;
using notification_service.Security;

var builder = WebApplication.CreateBuilder(args);
var jwtPublicKeys = builder.Configuration["BIZLEDGER_JWT_PUBLIC_KEYS_JSON"]
    ?? builder.Configuration["Authentication:PublicKeysJson"]
    ?? string.Empty;
var jwtIssuer = builder.Configuration["BIZLEDGER_JWT_ISSUER"]
    ?? builder.Configuration["Authentication:Issuer"]
    ?? "bizledger";
var allowedOrigins = builder.Configuration.GetSection("Cors:AllowedOrigins").Get<string[]>() ?? Array.Empty<string>();
if (allowedOrigins.Length == 0 || allowedOrigins.Any(origin =>
        !Uri.TryCreate(origin, UriKind.Absolute, out var uri)
        || uri.Scheme is not ("http" or "https")
        || uri.Host == "*"
        || !string.Equals(origin, uri.GetLeftPart(UriPartial.Authority), StringComparison.OrdinalIgnoreCase)))
{
    throw new InvalidOperationException("Configure one or more explicit Cors:AllowedOrigins values.");
}

// Add services to the container.
// Add controllers & JSON formatting
builder.Services.AddControllers()
    .AddJsonOptions(options =>
    {
        options.JsonSerializerOptions.PropertyNamingPolicy = System.Text.Json.JsonNamingPolicy.CamelCase;
    });
if (builder.Environment.IsEnvironment("Testing"))
{
    builder.Services.AddNotificationJwtAuthentication(jwtPublicKeys, jwtIssuer);
}
else
{
    builder.Services.AddNotificationGatewayAuthentication(
        builder.Configuration["BIZLEDGER_GATEWAY_SHARED_SECRET"] ?? string.Empty);
}
builder.Services.AddAuthorization(options =>
{
    foreach (var permission in new[]
             {
                 "notification:read", "notification:write", "webhook:read", "webhook:manage"
             })
    {
        options.AddPolicy(permission, policy => policy
            .RequireAuthenticatedUser()
            .RequireAssertion(context => NotificationPermission.Has(context.User, permission)));
    }
});
// Learn more about configuring Swagger/OpenAPI at https://aka.ms/aspnetcore/swashbuckle
builder.Services.AddEndpointsApiExplorer();
builder.Services.AddSwaggerGen();

// Add MongoDbContext
var mongoConnectionString = builder.Configuration.GetConnectionString("MongoConnection")
    ?? throw new InvalidOperationException("Mongo connection string not found.");
builder.Services.AddSingleton(new MongoDbContext(mongoConnectionString, "notification_db"));

//Add Services
builder.Services.AddScoped<INotificationService, NotificationService>();
builder.Services.AddScoped<IWebhookService, WebhookService>();
builder.Services.AddSingleton<notification_service.Security.WebhookSecretProtector>();
builder.Services.AddSingleton<notification_service.Messaging.WebhookHttpSender>();
builder.Services.AddSingleton<notification_service.Messaging.IWebhookDeliveryQueue, MongoWebhookDeliveryQueue>();
builder.Services.AddSingleton<
    notification_service.Messaging.IComplianceErasureAcknowledgementPublisher,
    KafkaComplianceErasureAcknowledgementPublisher>();
builder.Services.AddScoped<INotificationMetricsService, NotificationMetricsService>();
builder.Services.AddSingleton<MongoNotificationEventStore>();
builder.Services.AddSingleton<INotificationEventStore>(serviceProvider =>
    serviceProvider.GetRequiredService<MongoNotificationEventStore>());
builder.Services.AddSingleton<INotificationErasureStore>(serviceProvider =>
    serviceProvider.GetRequiredService<MongoNotificationEventStore>());
builder.Services.AddSingleton<INotificationEventPublisher, SignalRNotificationEventPublisher>();
builder.Services.AddSingleton<NotificationEventProcessor>();

builder.Services.AddSignalR();
// Add Kafka Consumer background worker
builder.Services.AddHostedService<KafkaConsumerService>();
if (!builder.Environment.IsEnvironment("Testing"))
{
    builder.Services.AddHostedService<WebhookDeliveryWorker>();
}

// CORS is restricted to explicitly configured UI origins.
builder.Services.AddCors(options =>
{
    options.AddDefaultPolicy(policy =>
    {
        policy.WithOrigins(allowedOrigins)
              .AllowAnyHeader()
              .AllowAnyMethod()
              .AllowCredentials();
    });
});

var app = builder.Build();

// Ensure MongoDB Indexes are created on Startup
if (!app.Environment.IsEnvironment("Testing"))
{
    using var scope = app.Services.CreateScope();
    try
    {
        var db = scope.ServiceProvider.GetRequiredService<MongoDbContext>();

        // Remove legacy plaintext webhook secrets and disable those subscriptions until
        // their owners recreate them. Required indexes make queue delivery replay-safe.
        var legacySecrets = Builders<MongoDB.Bson.BsonDocument>.Filter.Exists("Secret", true);
        var legacyCleanup = await db.RawWebhookSubscriptions.UpdateManyAsync(
            legacySecrets,
            Builders<MongoDB.Bson.BsonDocument>.Update
                .Unset("Secret")
                .Set("IsActive", false)
                .Set("DisabledAt", DateTime.UtcNow));
        if (legacyCleanup.ModifiedCount > 0)
        {
            app.Logger.LogWarning(
                "Disabled {Count} legacy webhook subscriptions after removing plaintext secrets; owners must recreate them.",
                legacyCleanup.ModifiedCount);
        }

        var legacyEventTypeFilter = Builders<MongoDB.Bson.BsonDocument>.Filter.Type(
            "EventTypes",
            MongoDB.Bson.BsonType.String);
        var legacySubscriptions = await db.RawWebhookSubscriptions
            .Find(legacyEventTypeFilter)
            .ToListAsync();
        foreach (var legacySubscription in legacySubscriptions)
        {
            var values = legacySubscription.TryGetValue("EventTypes", out var legacyValue)
                         && legacyValue.IsString
                ? legacyValue.AsString.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
                : Array.Empty<string>();
            var migratedEventTypes = new MongoDB.Bson.BsonArray();
            foreach (var value in values)
            {
                migratedEventTypes.Add(new MongoDB.Bson.BsonString(value));
            }

            await db.RawWebhookSubscriptions.UpdateOneAsync(
                Builders<MongoDB.Bson.BsonDocument>.Filter.Eq("_id", legacySubscription["_id"]),
                Builders<MongoDB.Bson.BsonDocument>.Update
                    .Set("EventTypes", migratedEventTypes)
                    .Set("IsActive", false)
                    .Set("DisabledAt", DateTime.UtcNow));
        }

        var subscriptionKeys = Builders<WebhookSubscription>.IndexKeys
            .Ascending(item => item.TenantId)
            .Descending(item => item.CreatedAt);
        await db.WebhookSubscriptions.Indexes.CreateOneAsync(new CreateIndexModel<WebhookSubscription>(
            subscriptionKeys,
            new CreateIndexOptions { Name = "ix_webhook_subscriptions_tenant_created" }));

        var deliveryIdempotencyKeys = Builders<WebhookDeliveryLog>.IndexKeys
            .Ascending(item => item.SubscriptionId)
            .Ascending(item => item.EventId);
        await db.WebhookDeliveryLogs.Indexes.CreateOneAsync(new CreateIndexModel<WebhookDeliveryLog>(
            deliveryIdempotencyKeys,
            new CreateIndexOptions { Unique = true, Name = "ux_webhook_delivery_subscription_event" }));

        var deliveryHistoryKeys = Builders<WebhookDeliveryLog>.IndexKeys
            .Ascending(item => item.TenantId)
            .Ascending(item => item.SubscriptionId)
            .Descending(item => item.CreatedAt);
        await db.WebhookDeliveryLogs.Indexes.CreateOneAsync(new CreateIndexModel<WebhookDeliveryLog>(
            deliveryHistoryKeys,
            new CreateIndexOptions { Name = "ix_webhook_delivery_tenant_subscription_created" }));

        var deliveryDueKeys = Builders<WebhookDeliveryLog>.IndexKeys
            .Ascending(item => item.Status)
            .Ascending(item => item.NextAttemptAt);
        await db.WebhookDeliveryLogs.Indexes.CreateOneAsync(new CreateIndexModel<WebhookDeliveryLog>(
            deliveryDueKeys,
            new CreateIndexOptions { Name = "ix_webhook_delivery_status_due" }));

        // Create unique index on InboxEvent.EventId
        var indexKeys = Builders<InboxEvent>.IndexKeys.Ascending(e => e.EventId);
        var indexModel = new CreateIndexModel<InboxEvent>(indexKeys, new CreateIndexOptions { Unique = true });
        db.InboxEvents.Indexes.CreateOne(indexModel);

        // Create index on Notification.TenantId and compound Index.IsRead
        var tenantKey = Builders<Notification>.IndexKeys.Ascending(n => n.TenantId);
        db.Notifications.Indexes.CreateOne(new CreateIndexModel<Notification>(tenantKey));

        var tenantReadKeys = Builders<Notification>.IndexKeys.Combine(
            Builders<Notification>.IndexKeys.Ascending(n => n.TenantId),
            Builders<Notification>.IndexKeys.Ascending(n => n.IsRead)
        );
        db.Notifications.Indexes.CreateOne(new CreateIndexModel<Notification>(tenantReadKeys));

        var notificationRecipientKeys = Builders<Notification>.IndexKeys
            .Ascending(n => n.TenantId)
            .Ascending(n => n.RecipientUserId)
            .Descending(n => n.CreatedAt);
        db.Notifications.Indexes.CreateOne(new CreateIndexModel<Notification>(
            notificationRecipientKeys,
            new CreateIndexOptions { Name = "ix_notifications_tenant_recipient_created" }));

        var unreadRecipientKeys = Builders<Notification>.IndexKeys
            .Ascending(n => n.TenantId)
            .Ascending(n => n.RecipientUserId)
            .Ascending(n => n.IsRead);
        db.Notifications.Indexes.CreateOne(new CreateIndexModel<Notification>(
            unreadRecipientKeys,
            new CreateIndexOptions { Name = "ix_notifications_tenant_recipient_read" }));

        var notificationEventIdKeys = Builders<Notification>.IndexKeys.Ascending(n => n.EventId);
        var notificationEventIdFilter = Builders<Notification>.Filter.Exists(n => n.EventId, true);
        db.Notifications.Indexes.CreateOne(new CreateIndexModel<Notification>(
            notificationEventIdKeys,
            new CreateIndexOptions<Notification>
            {
                Unique = true,
                PartialFilterExpression = notificationEventIdFilter,
                Name = "ux_notifications_event_id"
            }));

        Console.WriteLine("[DB Bootstrap] MongoDB notification databases indexes initialized successfully.");
    }
    catch (Exception ex)
    {
        app.Logger.LogCritical(ex, "Failed to initialize required Mongo indexes or clean legacy webhook secrets.");
        throw;
    }
}
app.UseCors();

// Configure the HTTP request pipeline.
if (app.Environment.IsDevelopment())
{
    app.UseSwagger();
    app.UseSwaggerUI();
}

app.UseHttpsRedirection();

app.UseAuthentication();
app.UseAuthorization();

app.MapGet("/healthz", () => Results.Ok(new { status = "ok" }));

// Map SignalR Hub
app.MapHub<NotificationHub>("/hubs/notifications").RequireAuthorization();

app.MapControllers().RequireAuthorization();

app.Run();

public partial class Program { }
