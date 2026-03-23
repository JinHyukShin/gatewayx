import { useState, useEffect } from 'react'
import { ServiceStatusBadge } from '@/components/ui/Badge'
import { Card } from '@/components/ui/Card'
import { useFetch } from '@/hooks/useFetch'
import type { ServiceSummary, ServiceInstance, ApiResponse } from '@/types'

// ─── 목업 데이터 (백엔드 미구현 시 폴백) ──────────────────────────────────────

const MOCK_SERVICES: ServiceSummary[] = [
  {
    serviceId: 'ORDER-SERVICE',
    displayName: 'Order Service',
    healthyCount: 2,
    totalCount: 2,
    instances: [
      {
        instanceId: 'order-service-1',
        serviceId: 'ORDER-SERVICE',
        host: '10.0.0.11',
        port: 8081,
        status: 'UP',
        metadata: { version: '1.2.0', zone: 'ap-northeast-2a' },
        registeredAt: '2026-03-23T00:00:00Z',
        lastHeartbeat: new Date().toISOString(),
      },
      {
        instanceId: 'order-service-2',
        serviceId: 'ORDER-SERVICE',
        host: '10.0.0.12',
        port: 8081,
        status: 'UP',
        metadata: { version: '1.2.0', zone: 'ap-northeast-2b' },
        registeredAt: '2026-03-23T00:00:00Z',
        lastHeartbeat: new Date().toISOString(),
      },
    ],
  },
  {
    serviceId: 'PRODUCT-SERVICE',
    displayName: 'Product Service',
    healthyCount: 1,
    totalCount: 2,
    instances: [
      {
        instanceId: 'product-service-1',
        serviceId: 'PRODUCT-SERVICE',
        host: '10.0.0.21',
        port: 8082,
        status: 'UP',
        metadata: { version: '0.9.1' },
        registeredAt: '2026-03-23T00:00:00Z',
        lastHeartbeat: new Date().toISOString(),
      },
      {
        instanceId: 'product-service-2',
        serviceId: 'PRODUCT-SERVICE',
        host: '10.0.0.22',
        port: 8082,
        status: 'DOWN',
        metadata: { version: '0.9.1' },
        registeredAt: '2026-03-23T00:00:00Z',
        lastHeartbeat: '2026-03-22T23:50:00Z',
      },
    ],
  },
  {
    serviceId: 'USER-SERVICE',
    displayName: 'User Service',
    healthyCount: 1,
    totalCount: 1,
    instances: [
      {
        instanceId: 'user-service-1',
        serviceId: 'USER-SERVICE',
        host: '10.0.0.31',
        port: 8083,
        status: 'UP',
        metadata: { version: '2.0.0' },
        registeredAt: '2026-03-23T00:00:00Z',
        lastHeartbeat: new Date().toISOString(),
      },
    ],
  },
]

// ─── 헬스 인디케이터 ──────────────────────────────────────────────────────────

function HealthBar({ healthy, total }: { healthy: number; total: number }) {
  const ratio = total === 0 ? 0 : healthy / total
  const color = ratio === 1 ? 'bg-green-500' : ratio > 0.5 ? 'bg-yellow-500' : 'bg-red-500'
  return (
    <div className="flex items-center gap-2">
      <div className="flex-1 rounded-full bg-gray-200 h-1.5 overflow-hidden">
        <div
          className={`h-full rounded-full transition-all ${color}`}
          style={{ width: `${ratio * 100}%` }}
          aria-hidden="true"
        />
      </div>
      <span className="text-xs font-medium text-gray-600 tabular-nums">
        {healthy}/{total}
      </span>
    </div>
  )
}

// ─── 인스턴스 상세 행 ─────────────────────────────────────────────────────────

function InstanceRow({ inst }: { inst: ServiceInstance }) {
  const heartbeat = new Date(inst.lastHeartbeat)
  const secsAgo = Math.floor((Date.now() - heartbeat.getTime()) / 1000)
  const heartbeatLabel =
    secsAgo < 60 ? `${secsAgo}s ago` : secsAgo < 3600 ? `${Math.floor(secsAgo / 60)}m ago` : heartbeat.toLocaleTimeString()

  return (
    <tr className="hover:bg-gray-50 transition-colors">
      <td className="px-4 py-3 pl-12">
        <span className="font-mono text-xs text-gray-500">{inst.instanceId}</span>
      </td>
      <td className="px-4 py-3">
        <span className="font-mono text-sm">
          {inst.host}:{inst.port}
        </span>
      </td>
      <td className="px-4 py-3">
        <ServiceStatusBadge status={inst.status} />
      </td>
      <td className="px-4 py-3 text-xs text-gray-500">{heartbeatLabel}</td>
      <td className="px-4 py-3">
        <div className="flex flex-wrap gap-1">
          {Object.entries(inst.metadata).map(([k, v]) => (
            <span key={k} className="rounded bg-gray-100 px-1.5 py-0.5 text-xs text-gray-600">
              {k}: {v}
            </span>
          ))}
        </div>
      </td>
    </tr>
  )
}

// ─── 서비스 행 (확장 가능) ────────────────────────────────────────────────────

function ServiceRow({ svc }: { svc: ServiceSummary }) {
  const [expanded, setExpanded] = useState(false)

  const healthColor =
    svc.healthyCount === svc.totalCount
      ? 'text-green-700'
      : svc.healthyCount > 0
      ? 'text-yellow-700'
      : 'text-red-700'

  return (
    <>
      <tr
        className="cursor-pointer hover:bg-blue-50 transition-colors"
        onClick={() => setExpanded((v) => !v)}
        aria-expanded={expanded}
      >
        <td className="px-4 py-3">
          <div className="flex items-center gap-2">
            <svg
              className={`h-4 w-4 text-gray-400 transition-transform ${expanded ? 'rotate-90' : ''}`}
              fill="none"
              stroke="currentColor"
              viewBox="0 0 24 24"
              aria-hidden="true"
            >
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
            </svg>
            <span className="font-medium text-gray-900">{svc.displayName}</span>
          </div>
          <span className="ml-6 block text-xs text-gray-400">{svc.serviceId}</span>
        </td>
        <td className="px-4 py-3 w-40">
          <HealthBar healthy={svc.healthyCount} total={svc.totalCount} />
        </td>
        <td className="px-4 py-3 text-sm font-medium tabular-nums">
          <span className={healthColor}>
            {svc.healthyCount}/{svc.totalCount}
          </span>
          <span className="text-gray-400"> 인스턴스</span>
        </td>
        <td className="px-4 py-3">
          <ServiceStatusBadge status={svc.healthyCount === svc.totalCount ? 'UP' : svc.healthyCount > 0 ? 'UNKNOWN' : 'DOWN'} />
        </td>
      </tr>
      {expanded && svc.instances.map((inst) => (
        <InstanceRow key={inst.instanceId} inst={inst} />
      ))}
    </>
  )
}

// ─── ServicesPage ─────────────────────────────────────────────────────────────

function ServicesPage() {
  const [fetchKey, setFetchKey] = useState(0)
  const { data, loading, error } = useFetch<ApiResponse<ServiceSummary[]>>(
    '/v1/admin/services',
    undefined,
    [fetchKey],
  )

  // 10초 자동 새로고침
  useEffect(() => {
    const id = setInterval(() => setFetchKey((k) => k + 1), 10_000)
    return () => clearInterval(id)
  }, [])

  // 백엔드 미구현 시 목업 데이터 사용
  const services: ServiceSummary[] = data?.data ?? MOCK_SERVICES
  const isMock = !data

  const totalInstances = services.reduce((s, svc) => s + svc.totalCount, 0)
  const healthyInstances = services.reduce((s, svc) => s + svc.healthyCount, 0)

  return (
    <div className="space-y-5">
      {/* 페이지 헤더 */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-900">Service Management</h2>
          <p className="mt-1 text-sm text-gray-500">
            Eureka에 등록된 마이크로서비스 인스턴스를 확인합니다.
            {isMock && (
              <span className="ml-2 rounded bg-yellow-100 px-1.5 py-0.5 text-xs text-yellow-700">
                Mock Data
              </span>
            )}
          </p>
        </div>
        <div className="flex items-center gap-3">
          <span className="text-xs text-gray-400">10초마다 자동 갱신</span>
          <button
            type="button"
            onClick={() => setFetchKey((k) => k + 1)}
            disabled={loading}
            className="inline-flex items-center gap-2 rounded-lg border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-50 transition-colors"
          >
            {loading ? (
              <svg className="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24" aria-hidden="true">
                <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
              </svg>
            ) : (
              <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
              </svg>
            )}
            새로고침
          </button>
        </div>
      </div>

      {/* 에러 */}
      {error && !isMock && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          서비스 목록을 불러오는 데 실패했습니다. 목업 데이터를 표시합니다.
        </div>
      )}

      {/* 요약 카드 */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <Card>
          <p className="text-sm font-medium text-gray-500">등록 서비스</p>
          <p className="mt-1 text-3xl font-bold text-blue-600 tabular-nums">{services.length}</p>
          <p className="mt-1 text-xs text-gray-400">Eureka 등록 서비스 수</p>
        </Card>
        <Card>
          <p className="text-sm font-medium text-gray-500">전체 인스턴스</p>
          <p className="mt-1 text-3xl font-bold text-gray-900 tabular-nums">{totalInstances}</p>
          <p className="mt-1 text-xs text-gray-400">모든 서비스 인스턴스 합계</p>
        </Card>
        <Card>
          <p className="text-sm font-medium text-gray-500">정상 인스턴스</p>
          <p className={`mt-1 text-3xl font-bold tabular-nums ${healthyInstances === totalInstances ? 'text-green-600' : 'text-yellow-600'}`}>
            {healthyInstances}
          </p>
          <p className="mt-1 text-xs text-gray-400">UP 상태 인스턴스</p>
        </Card>
      </div>

      {/* 서비스 테이블 */}
      <div className="overflow-hidden rounded-xl border border-gray-200 bg-white shadow-sm">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-gray-200">
            <caption className="sr-only">Eureka 등록 서비스 목록</caption>
            <thead className="bg-gray-50">
              <tr>
                <th scope="col" className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wider text-gray-500">
                  서비스
                </th>
                <th scope="col" className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wider text-gray-500 w-40">
                  헬스
                </th>
                <th scope="col" className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wider text-gray-500">
                  인스턴스
                </th>
                <th scope="col" className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wider text-gray-500">
                  상태
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {loading && !isMock ? (
                Array.from({ length: 3 }).map((_, i) => (
                  <tr key={i} aria-hidden="true">
                    {Array.from({ length: 4 }).map((__, j) => (
                      <td key={j} className="px-4 py-3">
                        <div className="h-4 animate-pulse rounded bg-gray-200" />
                      </td>
                    ))}
                  </tr>
                ))
              ) : services.length === 0 ? (
                <tr>
                  <td colSpan={4} className="px-4 py-16 text-center text-sm text-gray-400">
                    등록된 서비스가 없습니다.
                  </td>
                </tr>
              ) : (
                services.map((svc) => <ServiceRow key={svc.serviceId} svc={svc} />)
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* 클릭 안내 */}
      {services.length > 0 && (
        <p className="text-xs text-gray-400">
          서비스 행을 클릭하면 인스턴스 상세 정보를 확인할 수 있습니다.
        </p>
      )}
    </div>
  )
}

export default ServicesPage
