import { useState, useEffect, useRef } from "react";
import { Navigate, useNavigate } from "react-router-dom";
import { BookOpenCheck, ArrowRight } from "lucide-react";
import Button from "@/components/ui/Button";
import { Input } from "@/components/ui/Field";
import { useAuthStore } from "@/store/authStore";
import { useUIStore } from "@/store/uiStore";
import { identityApi } from "@/lib/mockApi";
import { createPkcePair } from "@/lib/oidcPkce";

type PendingSsoLogin = {
  provider: string;
  nonce: string;
  codeVerifier: string;
};

function getErrorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback;
}

export default function Login() {
  const { user, login, verifyMfaChallenge, registerTenant, loginSso } = useAuthStore();
  const { pushToast } = useUIStore();
  const navigate = useNavigate();
  const [mode, setMode] = useState<"login" | "register">("login");
  const [email, setEmail] = useState("");
  const [businessName, setBusinessName] = useState("");
  const [password, setPassword] = useState("");
  const [mfaChallenge, setMfaChallenge] = useState<{ challengeId: string; expiresAt: string } | null>(null);
  const [mfaCode, setMfaCode] = useState("");
  const [loading, setLoading] = useState(false);
  const callbackStarted = useRef(false);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const code = params.get("code");
    const state = params.get("state");
    const providerError = params.get("error");
    const implicitParams = new URLSearchParams(window.location.hash.slice(1));
    const hasImplicitToken = implicitParams.has("id_token") || implicitParams.has("access_token");
    if (!code && !providerError && !hasImplicitToken) return;
    if (callbackStarted.current) return;
    callbackStarted.current = true;

    // Remove OAuth response parameters before sending the code to the identity service.
    window.history.replaceState(null, "", window.location.pathname);
    if (hasImplicitToken) {
      pushToast({
        title: "SSO Login failed",
        description: "Implicit token sign-in is disabled. Start sign-in again using authorization code flow.",
        variant: "error",
      });
      return;
    }
    if (!state) {
      pushToast({
        title: "SSO Login failed",
        description: "The identity provider response is missing its state value.",
        variant: "error",
      });
      return;
    }

    const pendingKey = "bizledger.sso.pending." + state;
    const pendingJson = sessionStorage.getItem(pendingKey);
    sessionStorage.removeItem(pendingKey);
    if (!pendingJson) {
      pushToast({
        title: "SSO Login failed",
        description: "The SSO state is missing, expired, or does not belong to this browser.",
        variant: "error",
      });
      return;
    }

    let pending: PendingSsoLogin;
    try {
      pending = JSON.parse(pendingJson) as PendingSsoLogin;
      if (!pending.provider || !pending.nonce || !pending.codeVerifier) {
        throw new Error("Incomplete pending SSO challenge");
      }
    } catch {
      pushToast({
        title: "SSO Login failed",
        description: "The local SSO challenge is invalid. Start sign-in again.",
        variant: "error",
      });
      return;
    }
    if (providerError || !code) {
      pushToast({
        title: "SSO Login failed",
        description: "The identity provider did not complete sign-in. Start again or contact your administrator.",
        variant: "error",
      });
      return;
    }

    setLoading(true);
    void (async () => {
      try {
        await loginSso(pending.provider, code, state, pending.nonce, pending.codeVerifier);
        pushToast({
          title: "SSO Login successful",
          description: `Your ${pending.provider} account is connected.`,
          variant: "success",
        });
        navigate("/");
      } catch (err: unknown) {
        pushToast({
          title: "SSO Login failed",
          description: getErrorMessage(err, "An error occurred during federated authentication."),
          variant: "error",
        });
      } finally {
        setLoading(false);
      }
    })();
  }, [loginSso, navigate, pushToast]);

  if (user) return <Navigate to="/" replace />;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    try {
      if (mode === "login") {
        const result = await login(email, password);
        if (result.mfaRequired) {
          if (!result.mfaChallengeId || !result.mfaExpiresAt) {
            throw new Error("The identity service returned an incomplete MFA challenge.");
          }
          setMfaChallenge({ challengeId: result.mfaChallengeId, expiresAt: result.mfaExpiresAt });
          setMfaCode("");
          pushToast({
            title: "Authenticator code required",
            description: "Your password was accepted. Complete the second factor to finish signing in.",
            variant: "info",
          });
          return;
        }
      } else {
        await registerTenant(businessName, email, password);
      }
      pushToast({
        title: mode === "login" ? "Signed in" : "Workspace created",
        description: mode === "login" ? "You now have access to your workspace." : "Your business workspace is ready.",
        variant: "success",
      });
      navigate("/");
    } catch (err: unknown) {
      pushToast({
        title: mode === "login" ? "Sign in failed" : "Registration failed",
        description: getErrorMessage(err, "An error occurred during authentication."),
        variant: "error",
      });
    } finally {
      setLoading(false);
    }
  }

  async function handleVerifyMfa(e: React.FormEvent) {
    e.preventDefault();
    if (!mfaChallenge || mfaCode.length !== 6) return;
    setLoading(true);
    try {
      await verifyMfaChallenge(mfaChallenge.challengeId, mfaCode);
      pushToast({
        title: "Signed in",
        description: "Your authenticator code was accepted.",
        variant: "success",
      });
      navigate("/");
    } catch (err: unknown) {
      pushToast({
        title: "MFA verification failed",
        description: getErrorMessage(err, "The code is invalid or the challenge has expired. Start sign in again if needed."),
        variant: "error",
      });
    } finally {
      setLoading(false);
    }
  }

  async function handleSsoLogin(provider: string) {
    setLoading(true);
    try {
      const pkce = await createPkcePair();
      const challenge = await identityApi.createSsoChallenge(provider);
      const authorizeUrl = new URL(challenge.authorizationUri);
      sessionStorage.setItem(
        "bizledger.sso.pending." + challenge.state,
        JSON.stringify({
          provider,
          nonce: challenge.nonce,
          codeVerifier: pkce.verifier,
        } satisfies PendingSsoLogin),
      );
      authorizeUrl.searchParams.set("client_id", challenge.clientId);
      authorizeUrl.searchParams.set("redirect_uri", challenge.redirectUri);
      authorizeUrl.searchParams.set("response_type", "code");
      authorizeUrl.searchParams.set("scope", "openid email profile");
      authorizeUrl.searchParams.set("nonce", challenge.nonce);
      authorizeUrl.searchParams.set("state", challenge.state);
      authorizeUrl.searchParams.set("code_challenge", pkce.challenge);
      authorizeUrl.searchParams.set("code_challenge_method", "S256");
      window.location.assign(authorizeUrl.toString());
    } catch (err: unknown) {
      pushToast({
        title: "SSO Login failed",
        description: getErrorMessage(err, "Unable to start federated authentication."),
        variant: "error",
      });
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="min-h-screen bg-white lg:grid lg:grid-cols-[minmax(0,1fr)_minmax(440px,0.85fr)]">
      {/* Brand panel */}
      <div className="hidden flex-col justify-between border-r border-white/10 bg-ink-950 px-12 py-10 text-paper-50 lg:flex">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-sm bg-ledger-500">
            <BookOpenCheck className="h-5 w-5" />
          </div>
          <span className="font-display text-lg font-semibold">BizLedger</span>
        </div>

        <div className="max-w-lg">
          <p className="mb-4 text-xs font-medium uppercase tracking-wide text-ledger-100">
            Finance and operations
          </p>
          <h1 className="font-display text-4xl font-semibold leading-tight tracking-[-0.025em]">
            Keep every order, stock movement and payment in view.
          </h1>
          <p className="mt-5 max-w-md text-sm leading-6 text-paper-100/65">
            A shared workspace for the teams that manage catalog, inventory, orders and billing.
          </p>
        </div>

        <div className="flex items-center gap-5 border-t border-white/10 pt-4 text-xs text-paper-100/60">
          <span>Catalog</span>
          <span>Inventory</span>
          <span>Orders</span>
          <span>Billing</span>
        </div>
      </div>

      {/* Form panel */}
      <div className="flex min-h-screen items-center justify-center bg-paper-50 px-5 py-8 sm:px-8 lg:px-12">
        <div className="w-full max-w-sm">
          <div className="mb-10 flex items-center gap-2 lg:hidden">
            <div aria-hidden="true" className="flex h-8 w-8 items-center justify-center rounded-sm bg-ledger-700 text-white">
              <BookOpenCheck className="h-4 w-4" />
            </div>
            <span className="font-display text-base font-semibold text-ink-950">BizLedger</span>
          </div>

          <div className="mb-8 flex border-b border-ink-600/15">
            <button
              onClick={() => { setMfaChallenge(null); setMode("login"); }}
              className={`-mb-px flex-1 border-b-2 py-3 text-sm font-medium transition-colors ${mode === "login" ? "border-ledger-600 text-ink-950" : "border-transparent text-slate-600 hover:text-ink-800"}`}
            >
              Sign in
            </button>
            <button
              onClick={() => { setMfaChallenge(null); setMode("register"); }}
              className={`-mb-px flex-1 border-b-2 py-3 text-sm font-medium transition-colors ${mode === "register" ? "border-ledger-600 text-ink-950" : "border-transparent text-slate-600 hover:text-ink-800"}`}
            >
              Register tenant
            </button>
          </div>

          <h2 className="font-display text-2xl font-semibold tracking-[-0.02em] text-ink-950">
            {mfaChallenge ? "Verify your sign in" : mode === "login" ? "Welcome back" : "Onboard your business"}
          </h2>
          <p className="mt-1 mb-6 text-sm text-slate-600">
            {mfaChallenge
              ? `Enter the 6-digit code from your authenticator. Challenge expires ${new Date(mfaChallenge.expiresAt).toLocaleTimeString()}.`
              : mode === "login"
              ? "Sign in to your tenant-scoped workspace."
              : "Creates a separate workspace for your business."}
          </p>

          <form onSubmit={mfaChallenge ? handleVerifyMfa : handleSubmit} className="space-y-4">
            {mfaChallenge ? (
              <>
                <p className="rounded-md border border-amber-500/20 bg-amber-50 px-3 py-2 text-xs text-amber-700">
                  Password verification is complete. No session is active until the authenticator code is accepted.
                </p>
                <Input
                  label="Authenticator code"
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  value={mfaCode}
                  onChange={(e) => setMfaCode(e.target.value.replace(/\D/g, ""))}
                  placeholder="000000"
                  required
                />
              </>
            ) : mode === "register" && (
              <Input
                label="Business name"
                placeholder="Northwind Traders Ltd."
                value={businessName}
                onChange={(e) => setBusinessName(e.target.value)}
                required
              />
            )}
            {!mfaChallenge && <Input
              label="Work email"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@company.com"
              required
            />}
            {!mfaChallenge && <Input
              label="Password"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••"
              required
            />}
            <Button
              type="submit"
              variant="primary"
              className="w-full"
              loading={loading}
            >
              {mfaChallenge ? "Verify and sign in" : mode === "login" ? "Sign in" : "Create tenant"}{" "}
              <ArrowRight className="ml-1 h-3.5 w-3.5" />
            </Button>
          </form>

          {mfaChallenge && (
            <button
              type="button"
              onClick={() => { setMfaChallenge(null); setMfaCode(""); }}
              className="mt-3 w-full rounded-md px-3 py-2 text-sm font-medium text-slate-600 hover:bg-paper-100 focus:outline-none focus:ring-2 focus:ring-ledger-500/30"
            >
              Start sign in again
            </button>
          )}

          {mode === "login" && !mfaChallenge && (
            <>
              <div className="relative my-6">
                <div className="absolute inset-0 flex items-center">
                  <span className="w-full border-t border-slate-200" />
                </div>
                <div className="relative flex justify-center text-xs uppercase">
                  <span className="bg-paper-50 px-2 text-slate-500">
                    Or continue with identity federation
                  </span>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <Button
                  type="button"
                  variant="secondary"
                  className="w-full justify-center"
                  onClick={() => handleSsoLogin("sso-google")}
                  disabled={loading}
                >
                  Google Workspace
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  className="w-full justify-center"
                  onClick={() => handleSsoLogin("sso-okta")}
                  disabled={loading}
                >
                  Okta SSO
                </Button>
              </div>
            </>
          )}

          <p className="mt-6 text-center text-xs text-slate-500">
            Sign in with the credentials configured for your tenant.
          </p>
        </div>
      </div>
    </div>
  );
}
