import type { CircuitBreakerState, RouteStatus, ServiceStatus } from '@/types'

// ─── CircuitBreaker 상태 뱃지 ────────────────────────────────────────────────

interface CBBadgeProps {
  state: CircuitBreakerState
}

export function CircuitBreakerBadge({ state }: CBBadgeProps) {
  const styles: Record<CircuitBreakerState, string> = {
    CLOSED: 'bg-green-100 text-green-800 border border-green-200',
    OPEN: 'bg-red-100 text-red-800 border border-red-200',
    HALF_OPEN: 'bg-yellow-100 text-yellow-800 border border-yellow-200',
  }
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${styles[state]}`}>
      {state}
    </span>
  )
}

// ─── 서비스 상태 뱃지 ────────────────────────────────────────────────────────

interface ServiceBadgeProps {
  status: ServiceStatus
}

export function ServiceStatusBadge({ status }: ServiceBadgeProps) {
  const styles: Record<ServiceStatus, string> = {
    UP: 'bg-green-100 text-green-800 border border-green-200',
    DOWN: 'bg-red-100 text-red-800 border border-red-200',
    UNKNOWN: 'bg-gray-100 text-gray-600 border border-gray-200',
  }
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${styles[status]}`}>
      {status}
    </span>
  )
}

// ─── 라우트 상태 뱃지 ────────────────────────────────────────────────────────

interface RouteBadgeProps {
  status: RouteStatus
}

export function RouteStatusBadge({ status }: RouteBadgeProps) {
  const styles: Record<RouteStatus, string> = {
    ACTIVE: 'bg-green-100 text-green-800 border border-green-200',
    INACTIVE: 'bg-gray-100 text-gray-600 border border-gray-200',
    DEPRECATED: 'bg-orange-100 text-orange-700 border border-orange-200',
  }
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${styles[status]}`}>
      {status}
    </span>
  )
}

// ─── 범용 뱃지 ───────────────────────────────────────────────────────────────

type BadgeVariant = 'green' | 'red' | 'yellow' | 'blue' | 'gray' | 'orange'

interface BadgeProps {
  variant?: BadgeVariant
  children: React.ReactNode
  className?: string
}

const variantStyles: Record<BadgeVariant, string> = {
  green: 'bg-green-100 text-green-800 border border-green-200',
  red: 'bg-red-100 text-red-800 border border-red-200',
  yellow: 'bg-yellow-100 text-yellow-800 border border-yellow-200',
  blue: 'bg-blue-100 text-blue-800 border border-blue-200',
  gray: 'bg-gray-100 text-gray-600 border border-gray-200',
  orange: 'bg-orange-100 text-orange-700 border border-orange-200',
}

export function Badge({ variant = 'gray', children, className = '' }: BadgeProps) {
  return (
    <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${variantStyles[variant]} ${className}`}>
      {children}
    </span>
  )
}
