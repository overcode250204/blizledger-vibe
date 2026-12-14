# BizLedger — Enterprise Operations Console

A React + TypeScript admin console implementing the UI layer for the **BizLedger Microservices FRD**
(45 APIs across 7 modules, Elasticsearch-routed search, Zipkin distributed tracing).

The console supports the BizLedger backend and an in-memory fallback. It sends requests to the
API Gateway by default; setting `localStorage.USE_REAL_BE` to `false` selects the existing
mock data layer for a UI-only session. Backend and browser integration coverage is still in
progress, so the mock mode should not be treated as proof that a real workflow completed.

## Stack

- **React 18 + TypeScript**, Vite build
- **React Router v7** for routing
- **Zustand** for auth/session and UI (toast, sidebar) state
- **Tailwind CSS** with a custom design-token theme (`tailwind.config.js`)
- **Recharts** for the dashboard's revenue/orders charts
- **lucide-react** for iconography (no emoji icons, per the accessibility checklist)

## Getting started

```bash
npm ci
npm run dev
```

Open `http://localhost:5173`. The default Gateway URL is `http://localhost:8080`; set
`VITE_GATEWAY_URL` in the environment or a local `.env.local` file when the Gateway uses a
different address. Copy `.env.example` to `.env.local` to start from the local default.

Sign in with credentials configured in the identity service. The form does not prefill a demo
account. For a UI-only session, run
`localStorage.setItem('USE_REAL_BE', 'false')` in the browser console and reload the page.

```bash
npm run build     # type-checks with tsc -b, then builds to dist/
npm run preview   # serve the production build locally
```

The frontend CI workflow runs `npm ci`, `npm audit`, lint, tests and the production build on
pushes and pull requests to `main`.

## Design system

- **Palette** — `ink` (deep evergreen navigation and text), `paper` (warm off-white canvas), `ledger`
  (restrained green for primary actions), `amber` (pending/warning), `crimson` (error/cancel),
  `trace` (indigo — reserved specifically for tracing/observability UI).
- **Type** — `IBM Plex Sans` for headings and body copy, `IBM Plex Mono` for IDs, amounts,
  correlation ids and JSON payloads (`font-mono-num` utility class).
- **Signature element** — the **Trace Thread** (`src/components/ui/Trace.tsx`): a span
  waterfall rendered on the Order Detail page that visualizes the `X-Correlation-Id`
  propagation described in FR-INF-002, plus a copyable `TraceChip` used throughout tables.
  This is the one piece of UI that is unique to BizLedger's distributed-systems story rather
  than a generic admin-dashboard default.

## FRD module → route map

| FRD Module | Port(s) | Route(s) | Notes |
|---|---|---|---|
| 1. Identity, Tenant & RBAC | 8081 | `/login`, `/users`, `/roles` | Provision/lock/unlock users, editable permission matrix |
| 2. Catalog & Tiered Pricing | 8082 | `/products`, `/categories` | Debounced search simulates the Elasticsearch-routed endpoint; pricing-tier drawer with a live price calculator |
| 3. Inventory & TTL Reservation | 8083 | `/inventory` | Stock levels with an optimistic-lock version badge, active/released/expired reservations, adjustment ledger |
| 4. Order Lifecycle & Workflow | 8084 | `/orders`, `/orders/:id` | Draft → Submit → Approve/Cancel actions drive a rendered Saga timeline and the Trace Thread |
| 5. Billing & Payments | 8085 | `/invoices` | Invoice list + an idempotency sandbox: fire the same webhook key twice and see the duplicate get ignored, not double-applied |
| 6. System Auditing | 8086 | `/audit-logs` | Searchable, with a before/after JSON diff drawer |
| 7. Live Pushing & Ops Intelligence | 8091–8093 | `/`, `/notifications` | Dashboard KPIs/charts, notification inbox, revenue export and reconciliation-job triggers (both simulated) |

## Project structure

```
src/
  components/
    layout/        Sidebar, Topbar, AppLayout (route shell)
    ui/             Design-system primitives (Button, Card, Table, Modal/Drawer, Badge, Trace…)
  lib/
    seed.ts         In-memory fallback seed data for every module
    mockApi.ts      Dual-mode API client for Gateway HTTP and in-memory fallback
    utils.ts        Formatting + correlation-id helpers
  store/
    authStore.ts    Session (zustand)
    uiStore.ts      Toasts + sidebar collapse state (zustand)
  pages/            One folder per FRD module
  types/index.ts    Domain types for every entity in the FRD
```

## Extending toward a real backend

Page components call the typed functions in `src/lib/mockApi.ts`. In backend mode those
functions route REST calls through the configured Gateway URL; mock mode uses the in-memory
fallback. Check the backend route, tenant/auth contract and response DTO before adding or
changing an API mapping.
