import { useCallback, useState } from 'react'
import LoginPage from './components/LoginPage'
import Dashboard from './components/Dashboard'
import { readSession, clearSession } from './api/adminApi'

export default function App() {
  const [session, setSession] = useState(() => readSession())

  function handleLogin(nextSession) {
    setSession(nextSession)
  }

  const handleLogout = useCallback(() => {
    clearSession()
    setSession(null)
  }, [])

  if (!session) {
    return <LoginPage onLogin={handleLogin} />
  }

  return <Dashboard session={session} onLogout={handleLogout} />
}
