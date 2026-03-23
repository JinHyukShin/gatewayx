import { Routes, Route, Navigate } from 'react-router-dom'
import Layout from '@/components/layout/Layout'
import DashboardPage from '@/pages/DashboardPage'
import RoutesPage from '@/pages/RoutesPage'
import ServicesPage from '@/pages/ServicesPage'
import MonitoringPage from '@/pages/MonitoringPage'
import AuditLogsPage from '@/pages/AuditLogsPage'

function App() {
  return (
    <Routes>
      <Route path="/" element={<Layout />}>
        <Route index element={<DashboardPage />} />
        <Route path="routes" element={<RoutesPage />} />
        <Route path="services" element={<ServicesPage />} />
        <Route path="monitoring" element={<MonitoringPage />} />
        <Route path="audit-logs" element={<AuditLogsPage />} />
        {/* 404 fallback */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  )
}

export default App
