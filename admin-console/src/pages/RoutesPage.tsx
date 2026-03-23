import { useState, useCallback } from 'react'
import { Table, type ColumnDef } from '@/components/ui/Table'
import { Modal, ConfirmDialog } from '@/components/ui/Modal'
import { Badge } from '@/components/ui/Badge'
import { useFetch, useApiCall } from '@/hooks/useFetch'
import type { GatewayRoute, CreateGatewayRouteRequest, ApiResponse } from '@/types'

// ─── 상수 ─────────────────────────────────────────────────────────────────────

const BASE_URL = '/v1/admin/routes'

// ─── 빈 폼 초기값 ─────────────────────────────────────────────────────────────

function emptyForm(): CreateGatewayRouteRequest {
  return {
    routeId: '',
    uri: '',
    enabled: true,
    order: 0,
    predicates: [],
    filters: [],
  }
}

// ─── 에러 배너 ────────────────────────────────────────────────────────────────

function ErrorBanner({ message, onDismiss }: { message: string; onDismiss: () => void }) {
  return (
    <div
      role="alert"
      className="flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"
    >
      <span>{message}</span>
      <button
        type="button"
        onClick={onDismiss}
        className="shrink-0 font-medium underline hover:no-underline"
        aria-label="에러 닫기"
      >
        닫기
      </button>
    </div>
  )
}

// ─── enabled 토글 스위치 ──────────────────────────────────────────────────────

function ToggleSwitch({
  checked,
  onChange,
  loading,
}: {
  checked: boolean
  onChange: () => void
  loading: boolean
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={onChange}
      disabled={loading}
      className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-1 disabled:opacity-50 ${
        checked ? 'bg-blue-600' : 'bg-gray-300'
      }`}
    >
      <span
        aria-hidden="true"
        className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out ${
          checked ? 'translate-x-4' : 'translate-x-0'
        }`}
      />
    </button>
  )
}

// ─── RouteForm: 생성/수정 공용 폼 ────────────────────────────────────────────

interface RouteFormProps {
  form: CreateGatewayRouteRequest
  onChange: (f: CreateGatewayRouteRequest) => void
  errors: Partial<Record<keyof CreateGatewayRouteRequest, string>>
  isEdit?: boolean
}

function RouteForm({ form, onChange, errors, isEdit = false }: RouteFormProps) {
  const set = <K extends keyof CreateGatewayRouteRequest>(key: K, val: CreateGatewayRouteRequest[K]) =>
    onChange({ ...form, [key]: val })

  return (
    <div className="space-y-4">
      {/* routeId */}
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="routeId">
          Route ID <span className="text-red-500">*</span>
        </label>
        <input
          id="routeId"
          type="text"
          value={form.routeId}
          onChange={(e) => set('routeId', e.target.value)}
          disabled={isEdit}
          placeholder="예: order-service-route"
          className={`w-full rounded-lg border px-3 py-2 text-sm outline-none transition focus:ring-2 focus:ring-blue-500 disabled:bg-gray-100 ${
            errors.routeId ? 'border-red-400' : 'border-gray-300'
          }`}
        />
        {errors.routeId && <p className="mt-1 text-xs text-red-500">{errors.routeId}</p>}
      </div>

      {/* uri */}
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="uri">
          URI <span className="text-red-500">*</span>
        </label>
        <input
          id="uri"
          type="text"
          value={form.uri}
          onChange={(e) => set('uri', e.target.value)}
          placeholder="예: lb://order-service"
          className={`w-full rounded-lg border px-3 py-2 text-sm outline-none transition focus:ring-2 focus:ring-blue-500 ${
            errors.uri ? 'border-red-400' : 'border-gray-300'
          }`}
        />
        {errors.uri && <p className="mt-1 text-xs text-red-500">{errors.uri}</p>}
      </div>

      {/* order */}
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="order">
          Order
        </label>
        <input
          id="order"
          type="number"
          value={form.order ?? 0}
          onChange={(e) => set('order', Number(e.target.value))}
          className="w-full rounded-lg border border-gray-300 px-3 py-2 text-sm outline-none transition focus:ring-2 focus:ring-blue-500"
        />
      </div>

      {/* predicates */}
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="predicates">
          Predicates (JSON 배열)
        </label>
        <textarea
          id="predicates"
          rows={3}
          value={JSON.stringify(form.predicates ?? [], null, 2)}
          onChange={(e) => {
            try {
              set('predicates', JSON.parse(e.target.value))
            } catch {
              // 파싱 오류는 저장 시점에 검증
            }
          }}
          placeholder={'[{"name":"Path","args":{"pattern":"/api/orders/**"}}]'}
          className="w-full rounded-lg border border-gray-300 px-3 py-2 text-xs font-mono outline-none transition focus:ring-2 focus:ring-blue-500 resize-y"
        />
      </div>

      {/* filters */}
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="filters">
          Filters (JSON 배열)
        </label>
        <textarea
          id="filters"
          rows={3}
          value={JSON.stringify(form.filters ?? [], null, 2)}
          onChange={(e) => {
            try {
              set('filters', JSON.parse(e.target.value))
            } catch {
              // 파싱 오류는 저장 시점에 검증
            }
          }}
          placeholder={'[{"name":"StripPrefix","args":{"parts":"1"}}]'}
          className="w-full rounded-lg border border-gray-300 px-3 py-2 text-xs font-mono outline-none transition focus:ring-2 focus:ring-blue-500 resize-y"
        />
      </div>

      {/* enabled */}
      <div className="flex items-center gap-3">
        <input
          id="enabled"
          type="checkbox"
          checked={form.enabled ?? true}
          onChange={(e) => set('enabled', e.target.checked)}
          className="h-4 w-4 rounded border-gray-300 text-blue-600 focus:ring-blue-500"
        />
        <label htmlFor="enabled" className="text-sm font-medium text-gray-700">
          활성화 (Enabled)
        </label>
      </div>
    </div>
  )
}

// ─── 폼 유효성 검사 ───────────────────────────────────────────────────────────

function validateForm(form: CreateGatewayRouteRequest) {
  const errs: Partial<Record<keyof CreateGatewayRouteRequest, string>> = {}
  if (!form.routeId.trim()) errs.routeId = 'Route ID는 필수입니다.'
  if (!form.uri.trim()) errs.uri = 'URI는 필수입니다.'
  return errs
}

// ─── RoutesPage ───────────────────────────────────────────────────────────────

function RoutesPage() {
  // 목록 로딩
  const [fetchKey, setFetchKey] = useState(0)
  const {
    data: routes,
    loading,
    error: fetchError,
  } = useFetch<ApiResponse<GatewayRoute[]>>(BASE_URL, undefined, [fetchKey])

  const refetch = () => setFetchKey((k) => k + 1)

  // 로컬 에러 배너
  const [localError, setLocalError] = useState<string | null>(null)

  // 생성 모달
  const [createOpen, setCreateOpen] = useState(false)
  const [createForm, setCreateForm] = useState<CreateGatewayRouteRequest>(emptyForm())
  const [createErrors, setCreateErrors] = useState<Partial<Record<keyof CreateGatewayRouteRequest, string>>>({})
  const createApi = useApiCall<ApiResponse<GatewayRoute>, CreateGatewayRouteRequest>(BASE_URL, 'POST')

  // 수정 모달
  const [editTarget, setEditTarget] = useState<GatewayRoute | null>(null)
  const [editForm, setEditForm] = useState<CreateGatewayRouteRequest>(emptyForm())
  const [editErrors, setEditErrors] = useState<Partial<Record<keyof CreateGatewayRouteRequest, string>>>({})
  // editTarget이 바뀌어도 url이 고정되지 않도록 execute 시 url을 주입
  const editApi = useApiCall<ApiResponse<GatewayRoute>, CreateGatewayRouteRequest>(BASE_URL, 'PUT')

  // 삭제 다이얼로그
  const [deleteTarget, setDeleteTarget] = useState<GatewayRoute | null>(null)
  const deleteApi = useApiCall<ApiResponse<null>>('')

  // 토글 로딩 상태
  const [togglingId, setTogglingId] = useState<string | null>(null)

  // Reload 버튼
  const reloadApi = useApiCall<ApiResponse<null>>('/v1/admin/routes/reload', 'POST')

  // ─── 생성 ───────────────────────────────────────────────────────────────────

  const handleCreateOpen = () => {
    setCreateForm(emptyForm())
    setCreateErrors({})
    createApi.reset()
    setCreateOpen(true)
  }

  const handleCreateSubmit = async () => {
    const errs = validateForm(createForm)
    if (Object.keys(errs).length > 0) {
      setCreateErrors(errs)
      return
    }
    const result = await createApi.execute(createForm)
    if (result) {
      setCreateOpen(false)
      refetch()
    }
  }

  // ─── 수정 ───────────────────────────────────────────────────────────────────

  const handleEditOpen = (route: GatewayRoute) => {
    setEditTarget(route)
    setEditForm({
      routeId: route.routeId,
      uri: route.uri,
      enabled: route.enabled,
      order: route.order,
      predicates: route.predicates,
      filters: route.filters,
    })
    setEditErrors({})
    editApi.reset()
  }

  const handleEditSubmit = async () => {
    if (!editTarget) return
    const errs = validateForm(editForm)
    if (Object.keys(errs).length > 0) {
      setEditErrors(errs)
      return
    }
    // execute 에 url 오버라이드하여 editTarget.routeId 반영
    const result = await editApi.execute(editForm, {
      url: `${BASE_URL}/${editTarget.routeId}`,
    })
    if (result) {
      setEditTarget(null)
      refetch()
    }
  }

  // ─── 삭제 ───────────────────────────────────────────────────────────────────

  const handleDeleteConfirm = async () => {
    if (!deleteTarget) return
    const result = await deleteApi.execute(undefined, {
      url: `${BASE_URL}/${deleteTarget.routeId}`,
      method: 'DELETE',
    })
    if (result !== null) {
      setDeleteTarget(null)
      refetch()
    }
  }

  // ─── 활성화 토글 ─────────────────────────────────────────────────────────────

  const handleToggle = useCallback(
    async (route: GatewayRoute) => {
      setTogglingId(route.routeId)
      try {
        await (route.enabled
          ? fetch(`/api${BASE_URL}/${route.routeId}/disable`, { method: 'POST' })
          : fetch(`/api${BASE_URL}/${route.routeId}/enable`, { method: 'POST' }))
        refetch()
      } catch {
        setLocalError('상태 변경에 실패했습니다.')
      } finally {
        setTogglingId(null)
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  )

  // ─── Reload ──────────────────────────────────────────────────────────────────

  const handleReload = async () => {
    const result = await reloadApi.execute()
    if (result) {
      refetch()
    } else if (reloadApi.error) {
      setLocalError(reloadApi.error)
    }
  }

  // ─── 테이블 컬럼 ─────────────────────────────────────────────────────────────

  const routeList: GatewayRoute[] = routes?.data ?? []

  const columns: ColumnDef<GatewayRoute>[] = [
    {
      key: 'routeId',
      header: 'Route ID',
      render: (r) => <span className="font-mono text-xs text-blue-700">{r.routeId}</span>,
    },
    {
      key: 'uri',
      header: 'URI',
      render: (r) => <span className="font-mono text-xs">{r.uri}</span>,
    },
    {
      key: 'order',
      header: 'Order',
      align: 'center',
      width: 'w-20',
      render: (r) => <span className="tabular-nums">{r.order}</span>,
    },
    {
      key: 'predicates',
      header: 'Predicates',
      align: 'center',
      width: 'w-24',
      render: (r) => (
        <Badge variant="blue">{r.predicates.length}</Badge>
      ),
    },
    {
      key: 'filters',
      header: 'Filters',
      align: 'center',
      width: 'w-24',
      render: (r) => (
        <Badge variant="gray">{r.filters.length}</Badge>
      ),
    },
    {
      key: 'enabled',
      header: 'Enabled',
      align: 'center',
      width: 'w-24',
      render: (r) => (
        <ToggleSwitch
          checked={r.enabled}
          onChange={() => handleToggle(r)}
          loading={togglingId === r.routeId}
        />
      ),
    },
    {
      key: 'actions',
      header: '',
      align: 'right',
      width: 'w-32',
      render: (r) => (
        <div className="flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={() => handleEditOpen(r)}
            className="rounded-md border border-gray-300 px-2.5 py-1 text-xs font-medium text-gray-600 hover:bg-gray-50 transition-colors"
          >
            수정
          </button>
          <button
            type="button"
            onClick={() => setDeleteTarget(r)}
            className="rounded-md border border-red-200 px-2.5 py-1 text-xs font-medium text-red-600 hover:bg-red-50 transition-colors"
          >
            삭제
          </button>
        </div>
      ),
    },
  ]

  // ─── 렌더 ────────────────────────────────────────────────────────────────────

  return (
    <div className="space-y-5">
      {/* 페이지 헤더 */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-gray-900">Route Management</h2>
          <p className="mt-1 text-sm text-gray-500">
            DB 기반 동적 라우트를 관리합니다.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={handleReload}
            disabled={reloadApi.loading}
            className="inline-flex items-center gap-2 rounded-lg border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-50 transition-colors"
          >
            {reloadApi.loading ? (
              <svg className="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24" aria-hidden="true">
                <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
              </svg>
            ) : (
              <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
              </svg>
            )}
            Reload Routes
          </button>
          <button
            type="button"
            onClick={handleCreateOpen}
            className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 transition-colors"
          >
            <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 4v16m8-8H4" />
            </svg>
            New Route
          </button>
        </div>
      </div>

      {/* 에러 배너 */}
      {(fetchError || localError) && (
        <ErrorBanner
          message={fetchError ?? localError ?? ''}
          onDismiss={() => setLocalError(null)}
        />
      )}

      {/* 테이블 */}
      <Table<GatewayRoute>
        columns={columns}
        data={routeList}
        keyExtractor={(r) => r.routeId}
        loading={loading}
        emptyMessage="등록된 라우트가 없습니다. 'New Route'를 눌러 추가하세요."
        caption="API Gateway 라우트 목록"
      />

      {/* 생성 모달 */}
      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="New Route"
        size="md"
        footer={
          <>
            <button
              type="button"
              onClick={() => setCreateOpen(false)}
              className="rounded-lg border border-gray-300 px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 transition-colors"
            >
              취소
            </button>
            <button
              type="button"
              onClick={handleCreateSubmit}
              disabled={createApi.loading}
              className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50 transition-colors"
            >
              {createApi.loading && (
                <svg className="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24" aria-hidden="true">
                  <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                  <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                </svg>
              )}
              생성
            </button>
          </>
        }
      >
        {createApi.error && (
          <div role="alert" className="mb-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
            {createApi.error}
          </div>
        )}
        <RouteForm form={createForm} onChange={setCreateForm} errors={createErrors} />
      </Modal>

      {/* 수정 모달 */}
      <Modal
        open={editTarget !== null}
        onClose={() => setEditTarget(null)}
        title="Edit Route"
        size="md"
        footer={
          <>
            <button
              type="button"
              onClick={() => setEditTarget(null)}
              className="rounded-lg border border-gray-300 px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 transition-colors"
            >
              취소
            </button>
            <button
              type="button"
              onClick={handleEditSubmit}
              disabled={editApi.loading}
              className="inline-flex items-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50 transition-colors"
            >
              {editApi.loading && (
                <svg className="h-4 w-4 animate-spin" fill="none" viewBox="0 0 24 24" aria-hidden="true">
                  <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                  <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                </svg>
              )}
              저장
            </button>
          </>
        }
      >
        {editApi.error && (
          <div role="alert" className="mb-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
            {editApi.error}
          </div>
        )}
        <RouteForm form={editForm} onChange={setEditForm} errors={editErrors} isEdit />
      </Modal>

      {/* 삭제 확인 */}
      <ConfirmDialog
        open={deleteTarget !== null}
        onClose={() => setDeleteTarget(null)}
        onConfirm={handleDeleteConfirm}
        title="라우트 삭제"
        message={`'${deleteTarget?.routeId}' 라우트를 삭제합니다. 이 작업은 되돌릴 수 없습니다.`}
        confirmLabel="삭제"
        loading={deleteApi.loading}
      />
    </div>
  )
}

export default RoutesPage
