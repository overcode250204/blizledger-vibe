using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.SignalR;
using notification_service.Security;

namespace notification_service
{
    [Authorize(Policy = "notification:read")]
    public class NotificationHub : Hub
    {
        public override async Task OnConnectedAsync()
        {
            if (!NotificationTenantGroupName.TryFromPrincipal(Context.User, out var groupName))
            {
                Context.Abort();
                return;
            }

            await Groups.AddToGroupAsync(Context.ConnectionId, groupName);
            var userIdValue = Context.User?.FindFirst("userId")?.Value
                              ?? Context.User?.FindFirst("sub")?.Value;
            if (Guid.TryParse(userIdValue, out var userId) && userId != Guid.Empty
                && Guid.TryParse(groupName, out var tenantId))
            {
                await Groups.AddToGroupAsync(
                    Context.ConnectionId,
                    NotificationTenantGroupName.ForUser(tenantId, userId));
            }

            await base.OnConnectedAsync();
        }
    }
}
