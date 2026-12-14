using Microsoft.AspNetCore.Authentication;
using Microsoft.Extensions.Options;
using System.Text.Encodings.Web;
using System.Text.Json;

namespace notification_service.Security;

public sealed class GatewayIdentityContextAuthenticationHandler : AuthenticationHandler<AuthenticationSchemeOptions>
{
    private readonly GatewayIdentityContextVerifier _verifier;

    public GatewayIdentityContextAuthenticationHandler(
        IOptionsMonitor<AuthenticationSchemeOptions> options,
        ILoggerFactory logger,
        UrlEncoder encoder,
        GatewayIdentityContextVerifier verifier)
        : base(options, logger, encoder)
    {
        _verifier = verifier;
    }

    protected override Task<AuthenticateResult> HandleAuthenticateAsync()
    {
        if (!Request.Headers.TryGetValue(GatewayIdentityContextVerifier.HeaderName, out var values))
        {
            return Task.FromResult(AuthenticateResult.NoResult());
        }

        if (values.Count != 1)
        {
            return Task.FromResult(AuthenticateResult.Fail("Invalid gateway identity context."));
        }

        try
        {
            var principal = _verifier.Verify(values[0]);
            var ticket = new AuthenticationTicket(principal, Scheme.Name);
            return Task.FromResult(AuthenticateResult.Success(ticket));
        }
        catch (Exception exception) when (exception is InvalidDataException or JsonException)
        {
            Logger.LogWarning("Rejected invalid signed gateway identity context.");
            return Task.FromResult(AuthenticateResult.Fail("Invalid gateway identity context."));
        }
    }
}
