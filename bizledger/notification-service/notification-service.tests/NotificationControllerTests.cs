using System.Reflection;
using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using notification_service.Controllers;
using notification_service.Models;
using notification_service.Services;
using Xunit;

namespace notification_service_tests;

public class NotificationControllerTests
{
    [Fact]
    public async Task ListUsesAuthenticatedTenantClaimAndMapsResponse()
    {
        var tenantId = Guid.NewGuid();
        var notification = new Notification
        {
            Id = Guid.NewGuid(),
            TenantId = tenantId,
            EventType = "payment.succeeded",
            Message = "Payment completed",
            IsRead = false,
            CreatedAt = DateTime.UtcNow
        };
        var service = new FakeNotificationService { Notifications = [notification] };
        var controller = CreateController(service, tenantId, Guid.NewGuid());

        var action = await controller.GetNotifications();

        var response = Assert.IsType<NotificationResponse>(Assert.Single(
            Assert.IsAssignableFrom<IReadOnlyList<NotificationResponse>>(
                Assert.IsType<OkObjectResult>(action.Result).Value)));
        Assert.Equal(tenantId, service.LastTenantId);
        Assert.Equal(notification.Id, response.Id);
        Assert.Equal("payment.succeeded", response.EventType);
        Assert.False(response.IsRead);
    }

    [Fact]
    public async Task MarkAsReadIsTenantScopedAndReturnsNoContent()
    {
        var tenantId = Guid.NewGuid();
        var notificationId = Guid.NewGuid();
        var service = new FakeNotificationService { MarkAsReadResult = true };
        var controller = CreateController(service, tenantId, Guid.NewGuid());

        var action = await controller.MarkAsRead(notificationId);

        Assert.IsType<NoContentResult>(action);
        Assert.Equal(notificationId, service.LastNotificationId);
        Assert.Equal(tenantId, service.LastTenantId);
    }

    [Fact]
    public async Task MarkAsReadReturnsNotFoundWhenNotificationIsOutsideTenant()
    {
        var service = new FakeNotificationService { MarkAsReadResult = false };
        var controller = CreateController(service, Guid.NewGuid(), Guid.NewGuid());

        var action = await controller.MarkAsRead(Guid.NewGuid());

        Assert.IsType<NotFoundResult>(action);
    }

    [Fact]
    public async Task InvalidTenantClaimIsForbiddenWithoutCallingService()
    {
        var service = new FakeNotificationService();
        var controller = CreateController(service, null, Guid.NewGuid());

        var action = await controller.GetNotifications();

        Assert.IsType<ForbidResult>(action.Result);
        Assert.Null(service.LastTenantId);
    }

    [Fact]
    public async Task MarkAllAsReadUsesAuthenticatedTenant()
    {
        var tenantId = Guid.NewGuid();
        var service = new FakeNotificationService();
        var controller = CreateController(service, tenantId, Guid.NewGuid());

        var action = await controller.MarkAllAsRead();

        Assert.IsType<NoContentResult>(action);
        Assert.Equal(tenantId, service.LastTenantId);
    }

    [Fact]
    public void ApiIsAuthenticatedAndExposesPostReadAndReadAllRoutes()
    {
        var controllerType = typeof(NotificationController);
        Assert.NotNull(controllerType.GetCustomAttribute<AuthorizeAttribute>());
        Assert.Contains(controllerType.GetMethods().SelectMany(method => method.GetCustomAttributes<HttpPostAttribute>()),
            attribute => attribute.Template == "{id:guid}/read");
        Assert.Contains(controllerType.GetMethods().SelectMany(method => method.GetCustomAttributes<HttpPostAttribute>()),
            attribute => attribute.Template == "read-all");
    }

    private static NotificationController CreateController(
        FakeNotificationService service,
        Guid? tenantClaim,
        Guid headerTenant)
    {
        var claims = tenantClaim.HasValue
            ? new[] { new Claim("tenantId", tenantClaim.Value.ToString("D")) }
            : Array.Empty<Claim>();
        var controller = new NotificationController(service)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext
                {
                    User = new ClaimsPrincipal(new ClaimsIdentity(claims, "test"))
                }
            }
        };
        controller.HttpContext.Request.Headers["X-Tenant-Id"] = headerTenant.ToString("D");
        return controller;
    }

    private sealed class FakeNotificationService : INotificationService
    {
        public List<Notification> Notifications { get; init; } = [];
        public bool MarkAsReadResult { get; init; }
        public Guid? LastTenantId { get; private set; }
        public Guid? LastNotificationId { get; private set; }

        public Task<List<Notification>> GetNotificationsAsync(Guid tenantId)
        {
            LastTenantId = tenantId;
            return Task.FromResult(Notifications);
        }

        public Task<bool> MarkAsReadAsync(Guid id, Guid tenantId)
        {
            LastNotificationId = id;
            LastTenantId = tenantId;
            return Task.FromResult(MarkAsReadResult);
        }

        public Task MarkAllAsReadAsync(Guid tenantId)
        {
            LastTenantId = tenantId;
            return Task.CompletedTask;
        }
    }
}
