import { useEffect, useState } from 'react'
import { MetricCard } from '@/components/ui/Card'
import { CircuitBreakerBadge } from '@/components/ui/Badge'
import { useSSE } from '@/hooks/useSSE'
import type { MonitoringSnapshot, CircuitBreakerState } from '@/types'

// ─── SSE 연결 상태 인디케이터 ─────────────────────────────────────────────────

function ConnectionStatus({ status, error }: { status: string; error: string | null }) {
  const dot =
    status === 'connected'
      ? 'bg-green-500 animate-pulse'
      : status === 'connecting'
      ? 'bg-yellow-400 animate-pulse'
      : 'bg-red-500'

  const label =
    status === 'connected' ? 'Connected' : status === 'connecting' ? 'Connecting...' : error ? 'Error' : 'Disconnected'

  return (
    <div className="flex items-center gap-2">
      <span className={`inline-block h-2.5 w-2.5 rounded-full ${dot}`} aria-hidden="true" />
      <span className="text-sm font-medium text-gray-600">{label}</span>
    </div>
  )
}

// ─── Circuit Breaker 카드 (Record<string, string> 기반) ──────────────────────

function CircuitBreakerCard({ cbStates }: { cbStates: Record<string, string> }) {
  const entries = Object.entries(cbStates)

  return (
    <div className="rounded-xl border border-gray-200 bg-white shadow-sm overflow-hidden">
      <div className="border-b border-gray-100 px-5 py-4">
        <h3 className="text-sm font-semibold text-gray-700">Circuit Breaker 상태</h3>
      </div>
      {entries.length === 0 ? (
        <div className="px-5 py-8 text-center text-sm text-gray-400">
          Circuit Breaker 데이터를 기다리는 중...
        </div>
      ) : (
        <ul className="divide-y divide-gray-100">
          {entries.map(([name, state]) => (
            <li key={name} className="flex items-center justify-between px-5 py-3">
              <p className="text-sm font-medium text-gray-800">{name}</p>
              <CircuitBreakerBadge state={state as CircuitBreakerState} />
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

// ─── Rate Limit 거부 카드 ─────────────────────────────────────────────────────

function RateLimitCard({ rejected, loading }: { rejected: number; loading: boolean }) {
  return (
    <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
      <p className="text-sm font-medium text-gray-500">Rate Limit 거부</p>
      {loading ? (
        <div className="mt-2 h-9 w-24 animate-pulse rounded bg-gray-200" aria-hidden="true" />
      ) : (
        <p className={`mt-2 text-3xl font-bold tabular-nums ${rejected > 0 ? 'text-red-600' : 'text-gray-900'}`}>
          {rejected.toLocaleString()}
        </p>
      )}
      <p className="mt-1 text-xs text-gray-400">현재 집계 기간 내 거부된 요청 수</p>
    </div>
  )
}

// ─── 목업 스냅샷 (SSE 미연결 시 시뮬레이션) ──────────────────────────────────

function useMockSnapshot(enabled: boolean): MonitoringSnapshot | null {
  const [snap, setSnap] = useState<MonitoringSnapshot | null>(null)

  useEffect(() => {
    if (!enabled) return
    const mock = (): MonitoringSnapshot => ({
      totalRequests: Math.floor(Math.random() * 50000) + 100000,
      requestsPerSecond: parseFloat((Math.random() * 500 + 50).toFixed(1)),
      avgResponseTime: parseFloat((Math.random() * 80 + 20).toFixed(1)),
      p99ResponseTime: parseFloat((Math.random() * 200 + 80).toFixed(1)),
      activeConnections: Math.floor(Math.random() * 200 + 50),
      rateLimitRejections: Math.floor(Math.random() * 20),
      circuitBreakerStates: {
        'order-service': Math.random() > 0.9 ? 'OPEN' : 'CLOSED',
        'product-service': Math.random() > 0.85 ? 'OPEN' : 'CLOSED',
        'user-service': 'HALF_OPEN',
      },
      timestamp: new Date().toISOString(),
    })

    setSnap(mock())
    const id = setInterval(() => setSnap(mock()), 2000)
    return () => clearInterval(id)
  }, [enabled])

  return snap
}

// ─── MonitoringPage ───────────────────────────────────────────────────────────

function MonitoringPage() {
  const {
    data: sseData,
    status,
    error: sseError,
    reconnect,
  } = useSSE<MonitoringSnapshot>('/api/v1/admin/monitoring/sse', 'metrics')

  // SSE 미연결 시 목업 사용
  const isMock = status !== 'connected' || sseData === null
  const mockData = useMockSnapshot(isMock)
  const snap = sseData ?? mockData

  const loading = snap === null

  // 마지막 업데이트 시각
  const [lastUpdated, setLastUpdated] = useState<string>('—')
  useEffect(() => {
    if (snap?.timestamp) {
      setLastUpdated(new Date(snap.timestamp).toLocaleTimeString())
    }
  }, [snap?.timestamp])

  return (
    <div className="space-y-5">
      {/* 페이지 헤더 */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-900">Monitoring</h2>
          <p className="mt-1 text-sm text-gray-500">
            실시간 게이트웨이 메트릭과 Circuit Breaker 상태를 모니터링합니다.
          </p>
        </div>
        <div className="flex items-center gap-4">
          <span className="text-xs text-gray-400">최근 업데이트: {lastUpdated}</span>
          <ConnectionStatus status={status} error={sseError} />
          {isMock && (
            <span className="rounded bg-yellow-100 px-2 py-0.5 text-xs text-yellow-700">Mock Data</span>
          )}
        </div>
      </div>

      {/* SSE 오류 배너 */}
      {sseError && (
        <div
          role="alert"
          className="flex items-center justify-between gap-3 rounded-lg border border-orange-200 bg-orange-50 px-4 py-3 text-sm text-orange-700"
        >
          <span>{sseError} 목업 데이터로 대체 중입니다.</span>
          <button
            type="button"
            onClick={reconnect}
            className="shrink-0 rounded-lg border border-orange-300 px-3 py-1 text-xs font-medium hover:bg-orange-100 transition-colors"
          >
            재연결
          </button>
        </div>
      )}

      {/* 핵심 메트릭 4개 카드 */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <MetricCard
          title="총 요청 수"
          value={loading ? '—' : snap!.totalRequests.toLocaleString()}
          subtitle="게이트웨이 통과 누적 요청"
          valueColor="text-blue-600"
          loading={loading}
        />
        <MetricCard
          title="요청/초 (RPS)"
          value={loading ? '—' : snap!.requestsPerSecond.toFixed(1)}
          subtitle="현재 초당 처리 요청 수"
          valueColor="text-indigo-600"
          loading={loading}
        />
        <MetricCard
          title="평균 응답시간"
          value={loading ? '—' : `${snap!.avgResponseTime.toFixed(1)} ms`}
          subtitle="게이트웨이 처리 평균 응답시간"
          valueColor={
            loading
              ? 'text-gray-900'
              : snap!.avgResponseTime > 200
              ? 'text-red-600'
              : snap!.avgResponseTime > 100
              ? 'text-yellow-600'
              : 'text-green-600'
          }
          loading={loading}
        />
        <MetricCard
          title="P99 응답시간"
          value={loading ? '—' : `${snap!.p99ResponseTime.toFixed(1)} ms`}
          subtitle="99번째 백분위 응답시간"
          valueColor={
            loading
              ? 'text-gray-900'
              : snap!.p99ResponseTime > 500
              ? 'text-red-600'
              : snap!.p99ResponseTime > 200
              ? 'text-yellow-600'
              : 'text-green-600'
          }
          loading={loading}
        />
      </div>

      {/* Rate Limit 거부 카드 + 활성 연결 수 */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <RateLimitCard
          rejected={snap?.rateLimitRejections ?? 0}
          loading={loading}
        />
        <MetricCard
          title="활성 연결 수"
          value={loading ? '—' : snap!.activeConnections.toLocaleString()}
          subtitle="현재 열려 있는 커넥션"
          valueColor="text-purple-600"
          loading={loading}
        />
      </div>

      {/* Circuit Breaker 상태 */}
      <CircuitBreakerCard cbStates={snap?.circuitBreakerStates ?? {}} />

      {/* 도움말 */}
      <div className="rounded-lg border border-blue-100 bg-blue-50 px-4 py-3 text-xs text-blue-700">
        <strong>SSE 엔드포인트:</strong> <code className="rounded bg-blue-100 px-1">/api/v1/admin/monitoring/sse</code>
        &nbsp;&mdash; 이벤트 이름 <code className="rounded bg-blue-100 px-1">metrics</code>로 JSON 스냅샷을 수신합니다.
        실시간 연결 상태는 우상단 인디케이터로 확인하세요.
      </div>
    </div>
  )
}

export default MonitoringPage
