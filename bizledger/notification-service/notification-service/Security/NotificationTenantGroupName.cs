using System.Security.Claims;

namespace notification_service.Security;

public static class NotificationTenantGroupName
{
    public static bool TryFromPrincipal(ClaimsPrincipal? principal, out string groupName)
    {
        var tenantId = principal?.FindFirst("tenantId")?.Value
                       ?? principal?.FindFirst("tenant_id")?.Value;
        return TryNormalize(tenantId, out groupName);
    }

    public static bool TryNormalize(string? tenantId, out string groupName)
    {
        if (Guid.TryParse(tenantId, out var parsedTenantId) && parsedTenantId != Guid.Empty)
        {
            groupName = parsedTenantId.ToString("D");
            return true;
        }

        groupName = string.Empty;
        return false;
    }

    public static string ForUser(Guid tenantId, Guid userId) =>
        $"tenant:{tenantId:D}:user:{userId:D}";
}
