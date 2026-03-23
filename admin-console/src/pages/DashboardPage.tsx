import { useEffect, useState } from 'react'
import { MetricCard } from '@/components/ui/Card'
import { useSSE } from '@/hooks/useSSE'
import type { MonitoringSnapshot, AuditLog } from '@/types'
import apiClient from '@/api/client'

// ─── 최근 감사 로그 훅 ──────────────────────────────────────────────────────

function useRecentAuditLogs(limit: number = 5) {
  const [logs, setLogs] = useState<AuditLog[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let cancelled = false
    async function fetchLogs() {
      try {
        const res = await apiClient.get('/v1/admin/audit-logs', {
          params: { page: 0, size: limit },
        })
        if (!cancelled) {
          const data = res.data
          // 서버가 Page 응답이면 content 배열, 아니면 data 필드 사용
          const items = data?.content ?? data?.data ?? data ?? []
          setLogs(Array.isArray(items) ? items.slice(0, limit) : [])
        }
      } catch {
        // 감사 로그 조회 실패 시 빈 배열
        if (!cancelled) setLogs([])
      } finally {
        if (!cancelled) setLoading(false)
      }
    }
    fetchLogs()
    // 30초마다 갱신
    const id = setInterval(fetchLogs, 30_000)
    return () => {
      cancelled = true
      clearInterval(id)
    }
  }, [limit])

  return { logs, loading }
}

// ─── DashboardPage ───────────────────────────────────────────────────────────

function DashboardPage() {
  // SSE 실시간 모니터링 데이터
  const { data: snap, status } = useSSE<MonitoringSnapshot>(
    '/api/v1/admin/monitoring/sse',
    'metrics',
  )

  // 최근 감사 로그
  const { logs: auditLogs, loading: auditLoading } = useRecentAuditLogs(5)

  const connected = status === 'connected' && snap !== null

  return (
    <div className="space-y-6">
      {/* 페이지 헤더 */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-900">Dashboard</h2>
          <p className="mt-1 text-sm text-gray-500">
            GatewayX 시스템 현황을 한눈에 확인합니다.
          </p>
        </div>
        {connected && (
          <span className="flex items-center gap-1.5 text-xs text-green-600">
            <span className="inline-block h-2 w-2 rounded-full bg-green-500 animate-pulse" />
            Live
          </span>
        )}
      </div>

      {/* 메트릭 카드 4개 */}
      <div
        className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4"
        role="list"
        aria-label="시스템 통계"
      >
        <MetricCard
          title="Total Requests"
          value={connected ? snap!.totalRequests.toLocaleString() : '—'}
          subtitle="게이트웨이 통과 누적 요청"
          valueColor="text-blue-600"
          loading={!connected}
        />
        <MetricCard
          title="RPS"
          value={connected ? snap!.requestsPerSecond.toFixed(1) : '—'}
          subtitle="현재 초당 처리 요청 수"
          valueColor="text-green-600"
          loading={!connected}
        />
        <MetricCard
          title="Avg Response Time"
          value={connected ? `${snap!.avgResponseTime.toFixed(1)} ms` : '—'}
          subtitle="평균 응답 시간 (ms)"
          valueColor={
            !connected
              ? 'text-gray-900'
              : snap!.avgResponseTime > 200
              ? 'text-red-600'
              : snap!.avgResponseTime > 100
              ? 'text-yellow-600'
              : 'text-green-600'
          }
          loading={!connected}
        />
        <MetricCard
          title="Active Connections"
          value={connected ? snap!.activeConnections.toLocaleString() : '—'}
          subtitle="현재 열려 있는 커넥션"
          valueColor="text-purple-600"
          loading={!connected}
        />
      </div>

      {/* 최근 감사 로그 5건 */}
      <div className="rounded-xl border border-gray-200 bg-white shadow-sm overflow-hidden">
        <div className="border-b border-gray-100 px-5 py-4">
          <h3 className="text-sm font-semibold text-gray-700">최근 감사 로그</h3>
        </div>
        {auditLoading ? (
          <div className="px-5 py-8 text-center text-sm text-gray-400">
            로딩 중...
          </div>
        ) : auditLogs.length === 0 ? (
          <div className="px-5 py-8 text-center text-sm text-gray-400">
            감사 로그가 없습니다.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-gray-50 text-left text-xs font-medium uppercase tracking-wider text-gray-500">
                <tr>
                  <th className="px-5 py-3">시각</th>
                  <th className="px-5 py-3">액션</th>
                  <th className="px-5 py-3">수행자</th>
                  <th className="px-5 py-3">대상</th>
                  <th className="px-5 py-3">상세</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {auditLogs.map((log) => (
                  <tr key={log.id} className="hover:bg-gray-50">
                    <td className="whitespace-nowrap px-5 py-3 text-gray-500">
                      {new Date(log.createdAt).toLocaleString()}
                    </td>
                    <td className="px-5 py-3">
                      <span className="inline-flex rounded-full bg-blue-100 px-2 py-0.5 text-xs font-semibold text-blue-800">
                        {log.action}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-gray-700">{log.actorEmail}</td>
                    <td className="px-5 py-3 text-gray-500">
                      {log.targetType}/{log.targetId}
                    </td>
                    <td className="max-w-xs truncate px-5 py-3 text-gray-500" title={log.detail}>
                      {log.detail}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )
}

export default DashboardPage
