import { useState } from 'react'
import { Check, Copy, Radio } from 'lucide-react'
import { TraceContext } from '@/types'
import { clsx } from '@/lib/utils'

const SERVICE_COLORS: Record<string, string> = {
  'api-gateway': '#4F5DFF',
  'identity-service-java': '#8B5CF6',
  'catalog-service-java': '#1B7F6B',
  'inventory-service-java': '#D98E2C',
  'order-service-java': '#2563EB',
  'billing-service-dotnet': '#C64545',
  'audit-service-java': '#57606E',
}

/** Compact mono chip for a correlation id, used throughout tables — the "trace thread" motif. */
export function TraceChip({ correlationId }: { correlationId: string }) {
  const [copied, setCopied] = useState(false)
  return correlationId ? (
    <button
      onClick={(e) => {
        e.stopPropagation()
        navigator.clipboard?.writeText(correlationId).catch(() => {})
        setCopied(true)
        setTimeout(() => setCopied(false), 1200)
      }}
      className="group inline-flex items-center gap-1.5 rounded-md border border-ink-600/10 bg-paper-100/70 px-2 py-1 font-mono-num text-[11px] text-slate-600 hover:border-trace-500/40 hover:bg-trace-50 hover:text-trace-600"
      title="Copy correlation id"
    >
      <Radio className="h-3 w-3 text-trace-500" aria-hidden />
      {correlationId}
      {copied ? <Check className="h-3 w-3 text-ledger-600" /> : <Copy className="h-3 w-3 opacity-0 group-hover:opacity-70" />}
    </button>
  ) : null
}

/** Full span waterfall — the signature element embodying FR-INF-002 (Zipkin propagation). */
export function TraceThread({ trace }: { trace: TraceContext }) {
  const maxDuration = Math.max(...trace.spans.map((s) => s.durationMs), 1)
  return (
    <div className="rounded-lg border border-ink-600/10 bg-ink-950 p-5">
      <div className="mb-4 flex items-center justify-between">
        <div className="flex items-center gap-2">
          <Radio className="h-4 w-4 text-trace-500" />
          <span className="font-display text-sm font-semibold text-paper-50">Distributed trace</span>
        </div>
        <div className="flex items-center gap-2">
          {trace.source === 'MOCK' && <span className="rounded bg-amber-400/10 px-2 py-1 text-[10px] text-amber-200">Mock example</span>}
          {trace.source === 'UNAVAILABLE' && <span className="rounded bg-white/10 px-2 py-1 text-[10px] text-ink-100/60">Live spans unavailable</span>}
          <TraceChip correlationId={trace.correlationId} />
        </div>
      </div>
      {trace.source === 'UNAVAILABLE' ? (
        <p className="text-xs text-ink-100/60">No live trace span source is connected for this order.</p>
      ) : <div className="space-y-3">
        {trace.spans.map((span, i) => (
          <div key={i} className="flex items-center gap-3">
            <span className="w-44 shrink-0 truncate text-xs font-medium text-ink-100/80">{span.service}</span>
            <div className="relative h-2 flex-1 overflow-hidden rounded-full bg-white/8">
              <div
                className={clsx('absolute inset-y-0 left-0 rounded-full', !span.ok && 'animate-pulseDot')}
                style={{
                  width: `${Math.max((span.durationMs / maxDuration) * 100, 8)}%`,
                  backgroundColor: span.ok ? SERVICE_COLORS[span.service] ?? '#4F5DFF' : '#C64545',
                }}
              />
            </div>
            <span className="w-16 shrink-0 text-right font-mono-num text-xs text-ink-100/70">{span.durationMs}ms</span>
            <span className="w-14 shrink-0 text-right font-mono-num text-[11px] text-ink-100/40">:{SERVICE_PORT(span.service)}</span>
          </div>
        ))}
      </div>}
      {trace.source === 'MOCK' && (
        <p className="mt-4 border-t border-white/8 pt-3 text-[11px] text-ink-100/40">
          Synthetic example spans are shown only in explicit mock mode.
        </p>
      )}
      {trace.source === 'UNAVAILABLE' && (
        <p className="mt-4 border-t border-white/8 pt-3 text-[11px] text-ink-100/40">
          Trace IDs are retained, but this page has no live telemetry query configured.
        </p>
      )}
      <p className={clsx(
        'mt-4 border-t border-white/8 pt-3 text-[11px] text-ink-100/40',
        (trace.source === 'MOCK' || trace.source === 'UNAVAILABLE') && 'hidden',
      )}>
        Rendered from the X-Correlation-Id envelope propagated across HTTP headers and Kafka message metadata — viewable in full in Zipkin.
      </p>
    </div>
  )
}

function SERVICE_PORT(service: string): number {
  const ports: Record<string, number> = {
    'api-gateway': 8080,
    'identity-service-java': 8081,
    'catalog-service-java': 8082,
    'inventory-service-java': 8083,
    'order-service-java': 8084,
    'billing-service-dotnet': 8085,
    'audit-service-java': 8086,
  }
  return ports[service] ?? 8080
}
