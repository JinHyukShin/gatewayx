import { useState, useCallback } from 'react'
import { Table, Pagination, type ColumnDef } from '@/components/ui/Table'
import { Badge } from '@/components/ui/Badge'
import { useFetch } from '@/hooks/useFetch'
import type { HttpAuditLog, HttpAuditLogFilter, PageResponse, ApiResponse, HttpMethod } from '@/types'

// ─── 상수 ─────────────────────────────────────────────────────────────────────

const PAGE_SIZE = 20
const BASE_URL = '/v1/admin/audit-logs'

const HTTP_METHODS: HttpMethod[] = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS']

// ─── 상태 코드 뱃지 ───────────────────────────────────────────────────────────

function StatusBadge({ code }: { code: number }) {
  const variant =
    code >= 500 ? 'red' : code >= 400 ? 'orange' : code >= 300 ? 'yellow' : code >= 200 ? 'green' : 'gray'
  return <Badge variant={variant}>{code}</Badge>
}

// ─── 응답 시간 색상 ───────────────────────────────────────────────────────────

function ResponseTime({ ms }: { ms: number }) {
  const color = ms > 1000 ? 'text-red-600' : ms > 300 ? 'text-yellow-600' : 'text-green-600'
  return <span className={`tabular-nums font-medium text-sm ${color}`}>{ms.toLocaleString()} ms</span>
}

// ─── Method 뱃지 ──────────────────────────────────────────────────────────────

const methodVariant: Record<string, 'green' | 'blue' | 'yellow' | 'orange' | 'red' | 'gray'> = {
  GET: 'green',
  POST: 'blue',
  PUT: 'yellow',
  PATCH: 'orange',
  DELETE: 'red',
  HEAD: 'gray',
  OPTIONS: 'gray',
}

function MethodBadge({ method }: { method: string }) {
  return <Badge variant={methodVariant[method] ?? 'gray'}>{method}</Badge>
}

// ─── 필터 패널 ────────────────────────────────────────────────────────────────

interface FilterPanelProps {
  filter: HttpAuditLogFilter
  onChange: (f: HttpAuditLogFilter) => void
  onSearch: () => void
  onReset: () => void
}

function FilterPanel({ filter, onChange, onSearch, onReset }: FilterPanelProps) {
  const set = <K extends keyof HttpAuditLogFilter>(key: K, val: HttpAuditLogFilter[K]) =>
    onChange({ ...filter, [key]: val })

  return (
    <div className="rounded-xl border border-gray-200 bg-white p-4 shadow-sm">
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4 xl:grid-cols-6">
        {/* 시작 날짜 */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="startDate">
            시작 날짜
          </label>
          <input
            id="startDate"
            type="datetime-local"
            value={filter.startDate ?? ''}
            onChange={(e) => set('startDate', e.target.value || undefined)}
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>

        {/* 종료 날짜 */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="endDate">
            종료 날짜
          </label>
          <input
            id="endDate"
            type="datetime-local"
            value={filter.endDate ?? ''}
            onChange={(e) => set('endDate', e.target.value || undefined)}
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>

        {/* Method */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="method">
            Method
          </label>
          <select
            id="method"
            value={filter.method ?? ''}
            onChange={(e) => set('method', (e.target.value as HttpMethod) || undefined)}
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          >
            <option value="">전체</option>
            {HTTP_METHODS.map((m) => (
              <option key={m} value={m}>{m}</option>
            ))}
          </select>
        </div>

        {/* Path */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="filterPath">
            Path
          </label>
          <input
            id="filterPath"
            type="text"
            value={filter.path ?? ''}
            onChange={(e) => set('path', e.target.value || undefined)}
            placeholder="/api/orders"
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>

        {/* Status Code */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="statusCode">
            Status Code
          </label>
          <input
            id="statusCode"
            type="text"
            value={filter.statusCode ?? ''}
            onChange={(e) => set('statusCode', e.target.value || undefined)}
            placeholder="예: 200, 4xx"
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>

        {/* User ID */}
        <div>
          <label className="block text-xs font-medium text-gray-600 mb-1" htmlFor="userId">
            User ID
          </label>
          <input
            id="userId"
            type="text"
            value={filter.userId ?? ''}
            onChange={(e) => set('userId', e.target.value || undefined)}
            placeholder="사용자 ID"
            className="w-full rounded-lg border border-gray-300 px-3 py-1.5 text-sm outline-none focus:ring-2 focus:ring-blue-500"
          />
        </div>
      </div>

      {/* 버튼 */}
      <div className="mt-3 flex justify-end gap-2">
        <button
          type="button"
          onClick={onReset}
          className="rounded-lg border border-gray-300 px-4 py-2 text-sm font-medium text-gray-600 hover:bg-gray-50 transition-colors"
        >
          초기화
        </button>
        <button
          type="button"
          onClick={onSearch}
          className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 transition-colors"
        >
          검색
        </button>
      </div>
    </div>
  )
}

// ─── CSV 내보내기 ─────────────────────────────────────────────────────────────

function exportCsv(logs: HttpAuditLog[]) {
  const header = ['requestId', 'method', 'path', 'statusCode', 'responseTimeMs', 'userId', 'clientIp', 'createdAt']
  const rows = logs.map((l) =>
    [
      l.requestId,
      l.method,
      `"${l.path}"`,
      l.statusCode,
      l.responseTimeMs,
      l.userId ?? '',
      l.clientIp,
      l.createdAt,
    ].join(','),
  )
  const csv = [header.join(','), ...rows].join('\n')
  const blob = new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `audit-logs-${new Date().toISOString().slice(0, 10)}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

// ─── 필터 → query params 변환 ────────────────────────────────────────────────

function filterToParams(f: HttpAuditLogFilter): Record<string, string | number> {
  const p: Record<string, string | number> = {
    page: f.page ?? 0,
    size: f.size ?? PAGE_SIZE,
  }
  if (f.startDate) p.startDate = f.startDate
  if (f.endDate) p.endDate = f.endDate
  if (f.method) p.method = f.method
  if (f.path) p.path = f.path
  if (f.statusCode) p.statusCode = f.statusCode
  if (f.userId) p.userId = f.userId
  return p
}

function emptyFilter(): HttpAuditLogFilter {
  return { page: 0, size: PAGE_SIZE }
}

// ─── AuditLogsPage ────────────────────────────────────────────────────────────

function AuditLogsPage() {
  const [filter, setFilter] = useState<HttpAuditLogFilter>(emptyFilter())
  const [appliedFilter, setAppliedFilter] = useState<HttpAuditLogFilter>(emptyFilter())

  const { data, loading, error, refetch } = useFetch<ApiResponse<PageResponse<HttpAuditLog>>>(
    BASE_URL,
    { params: filterToParams(appliedFilter) },
    [appliedFilter],
  )

  const page = data?.data
  const logs = page?.content ?? []

  // 검색 적용
  const handleSearch = useCallback(() => {
    setAppliedFilter({ ...filter, page: 0 })
  }, [filter])

  // 필터 초기화
  const handleReset = useCallback(() => {
    const reset = emptyFilter()
    setFilter(reset)
    setAppliedFilter(reset)
  }, [])

  // 페이지 변경
  const handlePageChange = useCallback((newPage: number) => {
    setAppliedFilter((prev) => ({ ...prev, page: newPage }))
  }, [])

  // 테이블 컬럼
  const columns: ColumnDef<HttpAuditLog>[] = [
    {
      key: 'requestId',
      header: 'Request ID',
      render: (r) => (
        <span className="font-mono text-xs text-gray-500 truncate block max-w-[140px]" title={r.requestId}>
          {r.requestId}
        </span>
      ),
    },
    {
      key: 'method',
      header: 'Method',
      align: 'center',
      width: 'w-24',
      render: (r) => <MethodBadge method={r.method} />,
    },
    {
      key: 'path',
      header: 'Path',
      render: (r) => (
        <span className="font-mono text-xs">{r.path}</span>
      ),
    },
    {
      key: 'statusCode',
      header: 'Status',
      align: 'center',
      width: 'w-20',
      render: (r) => <StatusBadge code={r.statusCode} />,
    },
    {
      key: 'responseTimeMs',
      header: '응답시간',
      align: 'right',
      width: 'w-28',
      render: (r) => <ResponseTime ms={r.responseTimeMs} />,
    },
    {
      key: 'userId',
      header: 'User ID',
      render: (r) => (
        <span className="text-sm text-gray-600">{r.userId ?? <span className="text-gray-300">—</span>}</span>
      ),
    },
    {
      key: 'clientIp',
      header: 'Client IP',
      render: (r) => <span className="font-mono text-xs text-gray-500">{r.clientIp}</span>,
    },
    {
      key: 'createdAt',
      header: '시각',
      render: (r) => (
        <span className="text-xs text-gray-500">
          {new Date(r.createdAt).toLocaleString('ko-KR', {
            month: '2-digit',
            day: '2-digit',
            hour: '2-digit',
            minute: '2-digit',
            second: '2-digit',
          })}
        </span>
      ),
    },
  ]

  return (
    <div className="space-y-5">
      {/* 페이지 헤더 */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-900">Audit Logs</h2>
          <p className="mt-1 text-sm text-gray-500">
            게이트웨이를 통과한 HTTP 요청 기록을 조회합니다.
          </p>
        </div>
        <button
          type="button"
          onClick={() => exportCsv(logs)}
          disabled={logs.length === 0}
          className="inline-flex items-center gap-2 rounded-lg border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-40 transition-colors"
          title="현재 페이지 데이터를 CSV로 내보냅니다"
        >
          <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4" />
          </svg>
          CSV 내보내기
        </button>
      </div>

      {/* 필터 패널 */}
      <FilterPanel
        filter={filter}
        onChange={setFilter}
        onSearch={handleSearch}
        onReset={handleReset}
      />

      {/* 에러 */}
      {error && (
        <div role="alert" className="flex items-center justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          <span>로그를 불러오는 데 실패했습니다: {error}</span>
          <button
            type="button"
            onClick={refetch}
            className="shrink-0 font-medium underline hover:no-underline"
          >
            재시도
          </button>
        </div>
      )}

      {/* 테이블 */}
      <Table<HttpAuditLog>
        columns={columns}
        data={logs}
        keyExtractor={(r) => r.requestId}
        loading={loading}
        emptyMessage="조건에 맞는 로그가 없습니다."
        caption="HTTP 감사 로그 목록"
      />

      {/* 페이지네이션 */}
      {page && (
        <Pagination
          page={page.number}
          totalPages={page.totalPages}
          totalElements={page.totalElements}
          pageSize={page.size}
          onPageChange={handlePageChange}
        />
      )}
    </div>
  )
}

export default AuditLogsPage
