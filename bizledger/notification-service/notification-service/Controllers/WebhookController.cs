using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using notification_service.Models;
using notification_service.Services;

namespace notification_service.Controllers;

[ApiController]
[Authorize]
[Route("api/v1/notifications/webhooks")]
public sealed class WebhookController : ControllerBase
{
    private readonly IWebhookService _webhookService;

    public WebhookController(IWebhookService webhookService) => _webhookService = webhookService;

    [HttpGet]
    [Authorize(Policy = "webhook:read")]
    public async Task<ActionResult<IReadOnlyList<WebhookSubscriptionResponse>>> GetWebhooks(
        CancellationToken cancellationToken)
    {
        if (!TryGetTenantId(out var tenantId))
        {
            return Forbid();
        }

        return Ok(await _webhookService.GetWebhooksAsync(tenantId, cancellationToken));
    }

    [HttpPost]
    [Authorize(Policy = "webhook:manage")]
    public async Task<ActionResult<CreateWebhookResponse>> CreateWebhook(
        [FromBody] CreateWebhookRequest request,
        CancellationToken cancellationToken)
    {
        if (!TryGetTenantId(out var tenantId))
        {
            return Forbid();
        }

        try
        {
            var response = await _webhookService.CreateWebhookAsync(tenantId, request, cancellationToken);
            return StatusCode(StatusCodes.Status201Created, response);
        }
        catch (ArgumentException exception)
        {
            return BadRequest(new { error = exception.Message });
        }
    }

    [HttpDelete("{id:guid}")]
    [Authorize(Policy = "webhook:manage")]
    public async Task<IActionResult> DeleteWebhook(Guid id, CancellationToken cancellationToken)
    {
        if (!TryGetTenantId(out var tenantId))
        {
            return Forbid();
        }

        return await _webhookService.DeleteWebhookAsync(id, tenantId, cancellationToken)
            ? NoContent()
            : NotFound();
    }

    [HttpGet("{id:guid}/deliveries")]
    [Authorize(Policy = "webhook:read")]
    public async Task<ActionResult<IReadOnlyList<WebhookDeliveryResponse>>> GetDeliveries(
        Guid id,
        [FromQuery] int page = 0,
        [FromQuery] int pageSize = 50,
        CancellationToken cancellationToken = default)
    {
        if (!TryGetTenantId(out var tenantId))
        {
            return Forbid();
        }

        if (page < 0 || page > 10_000 || pageSize is < 1 or > 100)
        {
            return BadRequest(new { error = "Page must be nonnegative and pageSize must be between 1 and 100." });
        }

        var deliveries = await _webhookService.GetDeliveriesAsync(
            id,
            tenantId,
            page,
            pageSize,
            cancellationToken);
        return deliveries is null ? NotFound() : Ok(deliveries);
    }

    [HttpPost("{id:guid}/test")]
    [Authorize(Policy = "webhook:manage")]
    public async Task<ActionResult<WebhookTestResponse>> TestWebhook(
        Guid id,
        CancellationToken cancellationToken)
    {
        if (!TryGetTenantId(out var tenantId))
        {
            return Forbid();
        }

        var result = await _webhookService.TestWebhookAsync(id, tenantId, cancellationToken);
        return result is null ? NotFound() : Ok(result);
    }

    private bool TryGetTenantId(out Guid tenantId)
    {
        var claimValue = User.FindFirst("tenantId")?.Value
                         ?? User.FindFirst("tenant_id")?.Value;
        return Guid.TryParse(claimValue, out tenantId) && tenantId != Guid.Empty;
    }
}
