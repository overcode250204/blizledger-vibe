using System.Security.Claims;
using System.Text.Json;

namespace notification_service.Security;

public static class NotificationPermission
{
    public static bool Has(ClaimsPrincipal? principal, string requiredPermission)
    {
        if (principal is null || string.IsNullOrWhiteSpace(requiredPermission))
        {
            return false;
        }

        foreach (var claim in principal.FindAll("permissions"))
        {
            if (string.Equals(claim.Value, requiredPermission, StringComparison.Ordinal))
            {
                return true;
            }

            if (claim.Value.Length > 0 && claim.Value[0] == '[')
            {
                try
                {
                    var permissions = JsonSerializer.Deserialize<string[]>(claim.Value);
                    if (permissions?.Contains(requiredPermission, StringComparer.Ordinal) == true)
                    {
                        return true;
                    }
                }
                catch (JsonException)
                {
                    return false;
                }
            }
        }

        return false;
    }
}
