// ────────────────────────────────────────────
// 공통 API 응답 타입
// ────────────────────────────────────────────

export interface ApiResponse<T> {
  success: boolean
  data: T
  message?: string
  timestamp?: string
}

export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  size: number
  number: number
  first: boolean
  last: boolean
  empty: boolean
}

export interface ApiError {
  success: false
  error: {
    code: string
    message: string
    details?: Record<string, string>
  }
  timestamp: string
}

// ────────────────────────────────────────────
// Route (라우트 정의)
// ────────────────────────────────────────────

export type RouteStatus = 'ACTIVE' | 'INACTIVE' | 'DEPRECATED'

export interface RouteDefinition {
  id: number
  routeId: string
  path: string
  method: string | null          // null = 전체 메서드 허용
  targetServiceId: string
  stripPrefix: boolean
  authRequired: boolean
  rateLimitEnabled: boolean
  rateLimitPolicyId: number | null
  circuitBreakerEnabled: boolean
  status: RouteStatus
  description: string
  createdAt: string
  updatedAt: string
}

export interface CreateRouteRequest {
  routeId: string
  path: string
  method?: string
  targetServiceId: string
  stripPrefix?: boolean
  authRequired?: boolean
  rateLimitEnabled?: boolean
  rateLimitPolicyId?: number
  circuitBreakerEnabled?: boolean
  description?: string
}

// ────────────────────────────────────────────
// Service (백엔드 서비스)
// ────────────────────────────────────────────

export type ServiceStatus = 'UP' | 'DOWN' | 'UNKNOWN'

export interface ServiceInstance {
  instanceId: string
  serviceId: string
  host: string
  port: number
  status: ServiceStatus
  metadata: Record<string, string>
  registeredAt: string
  lastHeartbeat: string
}

export interface ServiceSummary {
  serviceId: string
  displayName: string
  instances: ServiceInstance[]
  healthyCount: number
  totalCount: number
}

// ────────────────────────────────────────────
// Rate Limit Policy
// ────────────────────────────────────────────

export type RateLimitTier = 'FREE' | 'STANDARD' | 'PREMIUM' | 'UNLIMITED'

export interface RateLimitPolicy {
  id: number
  name: string
  tier: RateLimitTier
  requestsPerSecond: number
  burstCapacity: number
  description: string
  createdAt: string
}

// ────────────────────────────────────────────
// Circuit Breaker
// ────────────────────────────────────────────

export type CircuitBreakerState = 'CLOSED' | 'OPEN' | 'HALF_OPEN'

export interface CircuitBreakerStatus {
  name: string
  state: CircuitBreakerState
  failureRate: number
  slowCallRate: number
  numberOfBufferedCalls: number
  numberOfFailedCalls: number
  numberOfSuccessfulCalls: number
  lastStateTransition: string
}

// ────────────────────────────────────────────
// Monitoring / Metrics
// ────────────────────────────────────────────

export interface GatewayMetrics {
  totalRequests: number
  requestsPerSecond: number
  averageResponseTimeMs: number
  p95ResponseTimeMs: number
  p99ResponseTimeMs: number
  errorRate: number
  activeConnections: number
  timestamp: string
}

// ────────────────────────────────────────────
// Audit Log
// ────────────────────────────────────────────

export type AuditAction =
  | 'ROUTE_CREATED'
  | 'ROUTE_UPDATED'
  | 'ROUTE_DELETED'
  | 'SERVICE_REGISTERED'
  | 'SERVICE_DEREGISTERED'
  | 'RATE_LIMIT_EXCEEDED'
  | 'CIRCUIT_BREAKER_OPENED'
  | 'USER_LOGIN'
  | 'USER_LOGOUT'

export interface AuditLog {
  id: number
  action: AuditAction
  actorId: string
  actorEmail: string
  targetType: string
  targetId: string
  detail: string
  ipAddress: string
  createdAt: string
}

// ────────────────────────────────────────────
// Auth
// ────────────────────────────────────────────

export interface LoginRequest {
  email: string
  password: string
}

export interface LoginResponse {
  accessToken: string
  refreshToken: string
  tokenType: 'Bearer'
  expiresIn: number
}

export interface UserInfo {
  id: number
  email: string
  name: string
  role: 'ADMIN' | 'VIEWER'
  createdAt: string
}

// ────────────────────────────────────────────
// HTTP 감사 로그 (Gateway 요청 기록)
// ────────────────────────────────────────────

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE' | 'HEAD' | 'OPTIONS'

export interface HttpAuditLog {
  requestId: string
  method: HttpMethod
  path: string
  statusCode: number
  responseTimeMs: number
  userId: string | null
  clientIp: string
  createdAt: string
}

export interface HttpAuditLogFilter {
  startDate?: string
  endDate?: string
  method?: HttpMethod | ''
  path?: string
  statusCode?: string
  userId?: string
  page?: number
  size?: number
}

// ────────────────────────────────────────────
// Spring Cloud Gateway 동적 라우트 (DB 기반)
// ────────────────────────────────────────────

export interface GatewayRoute {
  routeId: string
  uri: string
  enabled: boolean
  order: number
  predicates: GatewayPredicate[]
  filters: GatewayFilter[]
  createdAt?: string
  updatedAt?: string
}

export interface GatewayPredicate {
  name: string
  args: Record<string, string>
}

export interface GatewayFilter {
  name: string
  args: Record<string, string>
}

export interface CreateGatewayRouteRequest {
  routeId: string
  uri: string
  enabled?: boolean
  order?: number
  predicates?: GatewayPredicate[]
  filters?: GatewayFilter[]
}

// ────────────────────────────────────────────
// 모니터링 SSE 이벤트
// ────────────────────────────────────────────

export interface MonitoringSnapshot {
  totalRequests: number
  requestsPerSecond: number
  avgResponseTime: number
  p99ResponseTime: number
  activeConnections: number
  rateLimitRejections: number
  circuitBreakerStates: Record<string, string>
  timestamp: string
}

// ────────────────────────────────────────────
// 레이트 리밋 거부 카운트
// ────────────────────────────────────────────

export interface RateLimitStats {
  rejected: number
  allowed: number
  windowStart: string
}
