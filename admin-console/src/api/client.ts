import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios'

const JWT_STORAGE_KEY = 'gatewayx_access_token'

const apiClient = axios.create({
  baseURL: '/api',
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 10_000,
})

// Request interceptor: JWT 토큰을 Authorization 헤더에 추가
apiClient.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem(JWT_STORAGE_KEY)
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error: AxiosError) => {
    return Promise.reject(error)
  },
)

// Response interceptor: 401 응답 시 로그인 페이지로 리다이렉트
apiClient.interceptors.response.use(
  (response) => response,
  (error: AxiosError) => {
    if (error.response?.status === 401) {
      // 저장된 토큰 제거
      localStorage.removeItem(JWT_STORAGE_KEY)
      // 로그인 페이지로 리다이렉트 (추후 /login 라우트 추가 시 사용)
      window.location.href = '/login'
    }
    return Promise.reject(error)
  },
)

export { JWT_STORAGE_KEY }
export default apiClient
