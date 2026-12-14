using System.IdentityModel.Tokens.Jwt;
using System.Net;
using System.Security.Claims;
using System.Text.Json;
using Microsoft.AspNetCore.Http.Connections;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.AspNetCore.SignalR;
using Microsoft.AspNetCore.SignalR.Client;
using Microsoft.AspNetCore.TestHost;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Hosting;
using notification_service.Messaging;
using notification_service.Models;
using notification_service.Services;
using Xunit;

namespace notification_service_tests;

public sealed class NotificationHttpPipelineTests
{
    private const string Issuer = "bizledger-test";
    private const string Audience = "bizledger-api";

    [Fact]
    public async Task NotificationsApiRejectsRequestsWithoutBearerToken()
    {
        using var factory = new NotificationApiFactory();
        using var client = factory.CreateClient();

        var response = await client.GetAsync("/api/v1/notifications");

        Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
        Assert.Null(factory.NotificationService.LastTenantId);
    }

    [Fact]
    public async Task NotificationsApiUsesSignedTenantClaimAndIgnoresTenantHeader()
    {
        using var factory = new NotificationApiFactory();
        using var client = factory.CreateClient();
        var tokenTenantId = Guid.NewGuid();
        var spoofedHeaderTenantId = Guid.NewGuid();
        client.DefaultRequestHeaders.Authorization =
            new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", CreateToken(tokenTenantId));
        client.DefaultRequestHeaders.Add("X-Tenant-Id", spoofedHeaderTenantId.ToString("D"));

        var response = await client.GetAsync("/api/v1/notifications");

        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Equal(tokenTenantId, factory.NotificationService.LastTenantId);
        Assert.NotEqual(spoofedHeaderTenantId, factory.NotificationService.LastTenantId);
    }

    [Fact]
    public async Task NotificationsApiForbidsAuthenticatedTokenWithoutTenantClaim()
    {
        using var factory = new NotificationApiFactory();
        using var client = factory.CreateClient();
        client.DefaultRequestHeaders.Authorization =
            new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", CreateToken(null));

        var response = await client.GetAsync("/api/v1/notifications");

        Assert.Equal(HttpStatusCode.Forbidden, response.StatusCode);
        Assert.Null(factory.NotificationService.LastTenantId);
    }

    [Fact]
    public async Task QueryTokenIsAcceptedForSignalRNegotiateButNotForRestApi()
    {
        using var factory = new NotificationApiFactory();
        using var client = factory.CreateClient();
        var token = CreateToken(Guid.NewGuid());

        var anonymousNegotiateResponse = await client.PostAsync(
            "/hubs/notifications/negotiate?negotiateVersion=1",
            content: null);
        var apiResponse = await client.GetAsync($"/api/v1/notifications?access_token={Uri.EscapeDataString(token)}");
        var negotiateResponse = await client.PostAsync(
            $"/hubs/notifications/negotiate?negotiateVersion=1&access_token={Uri.EscapeDataString(token)}",
            content: null);

        Assert.Equal(HttpStatusCode.Unauthorized, anonymousNegotiateResponse.StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, apiResponse.StatusCode);
        Assert.Equal(HttpStatusCode.OK, negotiateResponse.StatusCode);
    }

    [Fact]
    public async Task CorsAllowsConfiguredOriginAndDoesNotEchoUnconfiguredOrigin()
    {
        using var factory = new NotificationApiFactory();
        using var client = factory.CreateClient();

        using var allowedRequest = CreatePreflightRequest("http://localhost:5173");
        using var allowedResponse = await client.SendAsync(allowedRequest);
        Assert.Equal(HttpStatusCode.NoContent, allowedResponse.StatusCode);
        Assert.Equal("http://localhost:5173", Assert.Single(
            allowedResponse.Headers.GetValues("Access-Control-Allow-Origin")));
        Assert.Equal("true", Assert.Single(
            allowedResponse.Headers.GetValues("Access-Control-Allow-Credentials")));

        using var deniedRequest = CreatePreflightRequest("https://attacker.example");
        using var deniedResponse = await client.SendAsync(deniedRequest);
        Assert.Equal(HttpStatusCode.NoContent, deniedResponse.StatusCode);
        Assert.False(deniedResponse.Headers.Contains("Access-Control-Allow-Origin"));
    }

    [Fact]
    public async Task SignalRWebSocketBroadcastReachesOnlyTheMatchingTenantGroup()
    {
        using var factory = new NotificationApiFactory();
        var tenantA = Guid.NewGuid();
        var tenantB = Guid.NewGuid();
        var receivedByA = new TaskCompletionSource<JsonElement>(TaskCreationOptions.RunContinuationsAsynchronously);
        var receivedByB = new TaskCompletionSource<JsonElement>(TaskCreationOptions.RunContinuationsAsynchronously);
        await using var connectionA = CreateHubConnection(factory, tenantA);
        await using var connectionB = CreateHubConnection(factory, tenantB);
        connectionA.On<JsonElement>("ReceiveNotification", payload => receivedByA.TrySetResult(payload));
        connectionB.On<JsonElement>("ReceiveNotification", payload => receivedByB.TrySetResult(payload));

        await Task.WhenAll(connectionA.StartAsync(), connectionB.StartAsync());

        var hubContext = factory.Services.GetRequiredService<IHubContext<notification_service.NotificationHub>>();
        await hubContext.Clients.Group(tenantA.ToString("D")).SendAsync("ReceiveNotification", new
        {
            tenantId = tenantA,
            message = "tenant A only"
        });

        var payloadForA = await receivedByA.Task.WaitAsync(TimeSpan.FromSeconds(3));
        Assert.Equal(tenantA, payloadForA.GetProperty("tenantId").GetGuid());
        Assert.Equal("tenant A only", payloadForA.GetProperty("message").GetString());
        await Assert.ThrowsAsync<TimeoutException>(async () =>
            await receivedByB.Task.WaitAsync(TimeSpan.FromMilliseconds(300)));
    }

    private static string CreateToken(Guid? tenantId)
    {
        return JwtTestMaterial.CreateToken(Issuer, DateTime.UtcNow.AddMinutes(-1),
            DateTime.UtcNow.AddMinutes(5), tenantId);
    }

    private static HubConnection CreateHubConnection(NotificationApiFactory factory, Guid tenantId)
    {
        var token = CreateToken(tenantId);
        return new HubConnectionBuilder()
            .WithUrl("http://localhost/hubs/notifications", options =>
            {
                options.Transports = HttpTransportType.WebSockets;
                options.AccessTokenProvider = () => Task.FromResult<string?>(token);
                options.HttpMessageHandlerFactory = _ => factory.Server.CreateHandler();
                options.WebSocketFactory = async (context, cancellationToken) =>
                {
                    var webSocketClient = factory.Server.CreateWebSocketClient();
                    webSocketClient.ConfigureRequest = request =>
                    {
                        foreach (var header in context.Options.Headers)
                        {
                            request.Headers[header.Key] = header.Value;
                        }
                    };
                    var socketUri = new UriBuilder(context.Uri);
                    var query = socketUri.Query.TrimStart('?');
                    var accessToken = await context.Options.AccessTokenProvider!()
                                      ?? throw new InvalidOperationException("Test SignalR client has no access token.");
                    socketUri.Query = string.Join('&', new[]
                    {
                        query,
                        $"access_token={Uri.EscapeDataString(accessToken)}"
                    }.Where(value => !string.IsNullOrEmpty(value)));
                    return await webSocketClient.ConnectAsync(socketUri.Uri, cancellationToken);
                };
            })
            .Build();
    }

    private static HttpRequestMessage CreatePreflightRequest(string origin)
    {
        var request = new HttpRequestMessage(HttpMethod.Options, "/api/v1/notifications");
        request.Headers.TryAddWithoutValidation("Origin", origin);
        request.Headers.TryAddWithoutValidation("Access-Control-Request-Method", "GET");
        return request;
    }

    private sealed class NotificationApiFactory : WebApplicationFactory<Program>
    {
        public RecordingNotificationService NotificationService { get; } = new();

        protected override void ConfigureWebHost(IWebHostBuilder builder)
        {
            builder.UseEnvironment("Testing");
            builder.ConfigureTestServices(services =>
            {
                foreach (var descriptor in services.Where(descriptor =>
                             descriptor.ServiceType == typeof(IHostedService)
                             && descriptor.ImplementationType == typeof(KafkaConsumerService)).ToArray())
                {
                    services.Remove(descriptor);
                }

                services.RemoveAll<INotificationService>();
                services.AddSingleton<INotificationService>(NotificationService);
            });
        }

        protected override IHost CreateHost(IHostBuilder builder)
        {
            builder.ConfigureHostConfiguration(configuration =>
            {
                configuration.AddInMemoryCollection(new Dictionary<string, string?>
                {
                    ["BIZLEDGER_JWT_PUBLIC_KEYS_JSON"] = JwtTestMaterial.PublicKeysJson,
                    ["BIZLEDGER_JWT_ISSUER"] = Issuer,
                    ["ConnectionStrings:MongoConnection"] = "mongodb://localhost:27017",
                    ["Cors:AllowedOrigins:0"] = "http://localhost:5173"
                });
            });
            return base.CreateHost(builder);
        }
    }

    private sealed class RecordingNotificationService : INotificationService
    {
        public Guid? LastTenantId { get; private set; }

        public Task<List<Notification>> GetNotificationsAsync(Guid tenantId)
        {
            LastTenantId = tenantId;
            return Task.FromResult(new List<Notification>());
        }

        public Task<bool> MarkAsReadAsync(Guid id, Guid tenantId)
        {
            LastTenantId = tenantId;
            return Task.FromResult(false);
        }

        public Task MarkAllAsReadAsync(Guid tenantId)
        {
            LastTenantId = tenantId;
            return Task.CompletedTask;
        }
    }
}
