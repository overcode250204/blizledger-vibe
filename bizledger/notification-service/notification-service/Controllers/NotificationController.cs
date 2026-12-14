using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using notification_service.Models;
using notification_service.Services;

namespace notification_service.Controllers
{
    [ApiController]
    [Authorize]
    [Route("api/v1/notifications")]
    public sealed class NotificationController : ControllerBase
    {
        private readonly INotificationService _notificationService;

        public NotificationController(INotificationService notificationService)
        {
            _notificationService = notificationService;
        }

        [HttpGet]
        [Authorize(Policy = "notification:read")]
        public async Task<ActionResult<IReadOnlyList<NotificationResponse>>> GetNotifications()
        {
            if (!TryGetTrustedIdentity(out var tenantId, out var userId))
            {
                return Forbid();
            }

            var notifications = await _notificationService.GetNotificationsAsync(tenantId, userId);
            var response = notifications
                .Select(notification => new NotificationResponse(
                    notification.Id,
                    notification.EventType,
                    notification.Message,
                    notification.IsRead,
                    notification.CreatedAt))
                .ToArray();
            return Ok(response);
        }

        [HttpPost("{id:guid}/read")]
        [Authorize(Policy = "notification:write")]
        public async Task<IActionResult> MarkAsRead(Guid id)
        {
            if (!TryGetTrustedIdentity(out var tenantId, out var userId))
            {
                return Forbid();
            }

            return await _notificationService.MarkAsReadAsync(id, tenantId, userId)
                ? NoContent()
                : NotFound();
        }

        [HttpPost("read-all")]
        [Authorize(Policy = "notification:write")]
        public async Task<IActionResult> MarkAllAsRead()
        {
            if (!TryGetTrustedIdentity(out var tenantId, out var userId))
            {
                return Forbid();
            }

            await _notificationService.MarkAllAsReadAsync(tenantId, userId);
            return NoContent();
        }

        [HttpGet("unread-count")]
        [Authorize(Policy = "notification:read")]
        public async Task<ActionResult<object>> GetUnreadCount()
        {
            if (!TryGetTrustedIdentity(out var tenantId, out var userId))
            {
                return Forbid();
            }

            var unreadCount = await _notificationService.GetUnreadCountAsync(tenantId, userId);
            return Ok(new { unreadCount });
        }

        [HttpGet("realtime")]
        [Authorize(Policy = "notification:read")]
        public async Task<ActionResult<IReadOnlyList<NotificationRealtimeResponse>>> GetRealtimeSnapshot()
        {
            if (!TryGetTrustedIdentity(out var tenantId, out var userId))
            {
                return Forbid();
            }

            var notifications = await _notificationService.GetRealtimeSnapshotAsync(tenantId, userId);
            var snapshot = notifications.Take(40)
                .Select(notification => new NotificationRealtimeResponse(
                    notification.EventType,
                    notification.Message,
                    notification.CreatedAt))
                .ToArray();
            return Ok(snapshot);
        }

        private bool TryGetTrustedIdentity(out Guid tenantId, out Guid userId)
        {
            tenantId = Guid.Empty;
            userId = Guid.Empty;
            var claimValue = User.FindFirst("tenantId")?.Value
                             ?? User.FindFirst("tenant_id")?.Value;
            var userValue = User.FindFirst("userId")?.Value
                            ?? User.FindFirst("sub")?.Value;

            // The JWT middleware requires a user ID for real requests. Guid.Empty keeps
            // direct controller callers on the legacy tenant-only compatibility path.
            if (string.IsNullOrWhiteSpace(userValue))
            {
                return Guid.TryParse(claimValue, out tenantId) && tenantId != Guid.Empty;
            }

            if (!Guid.TryParse(claimValue, out tenantId) || tenantId == Guid.Empty
                || !Guid.TryParse(userValue, out userId) || userId == Guid.Empty)
            {
                tenantId = Guid.Empty;
                userId = Guid.Empty;
                return false;
            }

            return true;
        }
    }
}
