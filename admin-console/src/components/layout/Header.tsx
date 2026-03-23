import { useLocation } from 'react-router-dom'

const pageTitles: Record<string, string> = {
  '/': 'Dashboard',
  '/routes': 'Route Management',
  '/services': 'Service Management',
  '/monitoring': 'Monitoring',
  '/audit-logs': 'Audit Logs',
}

function Header() {
  const location = useLocation()
  const pageTitle = pageTitles[location.pathname] ?? 'GatewayX Admin'

  return (
    <header
      className="flex items-center justify-between h-16 px-6 bg-white border-b border-gray-200 shrink-0"
      role="banner"
    >
      {/* 현재 페이지 제목 */}
      <h1 className="text-lg font-semibold text-gray-800">{pageTitle}</h1>

      {/* 우측 영역: 사용자 정보 */}
      <div className="flex items-center gap-4">
        {/* 시스템 상태 표시 (placeholder) */}
        <div className="flex items-center gap-1.5" aria-label="시스템 상태: 정상">
          <span
            className="inline-block w-2 h-2 rounded-full bg-green-500"
            aria-hidden="true"
          />
          <span className="text-sm text-gray-500">System Normal</span>
        </div>

        {/* 구분선 */}
        <div className="w-px h-6 bg-gray-200" aria-hidden="true" />

        {/* 사용자 아바타 (placeholder) */}
        <button
          type="button"
          className="flex items-center gap-2 text-sm text-gray-700 hover:text-gray-900 transition-colors"
          aria-label="사용자 메뉴 열기"
        >
          <span
            className="inline-flex items-center justify-center w-8 h-8 rounded-full bg-blue-600 text-white text-xs font-bold select-none"
            aria-hidden="true"
          >
            A
          </span>
          <span className="hidden sm:inline">Admin</span>
        </button>
      </div>
    </header>
  )
}

export default Header
