namespace notification_service.Services
{
    public interface INotificationMetricsService
    {
        Task<Dictionary<string, object>> GetDashboardMetricsAsync(Guid tenantId);
    }
}
