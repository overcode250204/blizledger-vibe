using System.Reflection;
using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.AspNetCore.SignalR;
using notification_service;
using Xunit;

namespace notification_service_tests;

public class NotificationHubTenantTests
{
    [Fact]
    public async Task Connect_AddsOnlyAuthenticatedTenantClaimToCanonicalGroup()
    {
        var tenantId = Guid.NewGuid();
        var principal = new ClaimsPrincipal(new ClaimsIdentity(
        [new Claim("tenant_id", tenantId.ToString("D").ToUpperInvariant())], "test"));
        var context = new FakeHubCallerContext(principal);
        var groups = new RecordingGroupManager();
        var hub = new NotificationHub { Context = context, Groups = groups };

        await hub.OnConnectedAsync();

        Assert.False(context.Aborted);
        Assert.Equal([("connection-1", tenantId.ToString("D"))], groups.AddedGroups);
    }

    [Theory]
    [InlineData(null)]
    [InlineData("not-a-tenant")]
    [InlineData("00000000-0000-0000-0000-000000000000")]
    public async Task Connect_AbortsWhenTenantClaimIsMissingOrInvalid(string? tenantId)
    {
        var claims = tenantId is null ? Array.Empty<Claim>() : [new Claim("tenantId", tenantId)];
        var context = new FakeHubCallerContext(new ClaimsPrincipal(new ClaimsIdentity(claims, "test")));
        var groups = new RecordingGroupManager();
        var hub = new NotificationHub { Context = context, Groups = groups };

        await hub.OnConnectedAsync();

        Assert.True(context.Aborted);
        Assert.Empty(groups.AddedGroups);
    }

    [Fact]
    public void HubRequiresAuthentication()
    {
        Assert.NotNull(typeof(NotificationHub).GetCustomAttribute<AuthorizeAttribute>());
    }

    private sealed class RecordingGroupManager : IGroupManager
    {
        public List<(string ConnectionId, string GroupName)> AddedGroups { get; } = [];

        public Task AddToGroupAsync(string connectionId, string groupName, CancellationToken cancellationToken = default)
        {
            AddedGroups.Add((connectionId, groupName));
            return Task.CompletedTask;
        }

        public Task RemoveFromGroupAsync(string connectionId, string groupName, CancellationToken cancellationToken = default)
            => Task.CompletedTask;
    }

    private sealed class FakeHubCallerContext(ClaimsPrincipal user) : HubCallerContext
    {
        public bool Aborted { get; private set; }
        public override string ConnectionId => "connection-1";
        public override string? UserIdentifier => user.FindFirst(ClaimTypes.NameIdentifier)?.Value;
        public override ClaimsPrincipal? User => user;
        public override IDictionary<object, object?> Items { get; } = new Dictionary<object, object?>();
        public override IFeatureCollection Features { get; } = new FeatureCollection();
        public override CancellationToken ConnectionAborted => CancellationToken.None;

        public override void Abort() => Aborted = true;
    }
}
