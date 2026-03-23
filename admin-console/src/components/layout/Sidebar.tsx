import { NavLink } from 'react-router-dom'

interface NavItem {
  label: string
  path: string
  icon: string
}

const navItems: NavItem[] = [
  { label: 'Dashboard', path: '/', icon: '⬛' },
  { label: 'Routes', path: '/routes', icon: '🔀' },
  { label: 'Services', path: '/services', icon: '🔧' },
  { label: 'Monitoring', path: '/monitoring', icon: '📊' },
  { label: 'Audit Logs', path: '/audit-logs', icon: '📋' },
]

function Sidebar() {
  return (
    <aside
      className="flex flex-col w-60 min-h-screen bg-slate-900 text-slate-300 shrink-0"
      aria-label="사이드 내비게이션"
    >
      {/* 로고 영역 */}
      <div className="flex items-center gap-2 px-6 h-16 border-b border-slate-700">
        <span className="text-xl font-bold text-white tracking-tight">
          Gateway<span className="text-blue-400">X</span>
        </span>
      </div>

      {/* 내비게이션 메뉴 */}
      <nav className="flex-1 py-4 overflow-y-auto scrollbar-thin">
        <ul role="list" className="space-y-1 px-3">
          {navItems.map((item) => (
            <li key={item.path}>
              <NavLink
                to={item.path}
                end={item.path === '/'}
                className={({ isActive }) =>
                  [
                    'flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors duration-150',
                    isActive
                      ? 'bg-blue-600 text-white'
                      : 'text-slate-400 hover:bg-slate-800 hover:text-white',
                  ].join(' ')
                }
                aria-current={undefined}
              >
                <span aria-hidden="true" className="text-base leading-none">
                  {item.icon}
                </span>
                <span>{item.label}</span>
              </NavLink>
            </li>
          ))}
        </ul>
      </nav>

      {/* 하단 버전 정보 */}
      <div className="px-6 py-4 border-t border-slate-700">
        <p className="text-xs text-slate-500">GatewayX Admin v0.1.0</p>
      </div>
    </aside>
  )
}

export default Sidebar
