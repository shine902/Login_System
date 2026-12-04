import { useState } from 'react'
import {
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  LogIn,
  ScanLine,
  ShieldCheck,
  UserRound
} from 'lucide-react'
import { DEMO_MODE, login } from '../api/adminApi'

export default function LoginPage({ onLogin }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    if (isSubmitting) {
      return
    }

    setError('')
    setIsSubmitting(true)
    try {
      const session = await login(username, password)
      onLogin(session)
    } catch (loginError) {
      setError(loginError.message || '登录失败，请稍后重试')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <div className="login-page">
      <header className="login-brand">
        <span className="brand-mark" aria-hidden="true">
          <ScanLine size={24} strokeWidth={1.8} />
        </span>
        <div>
          <strong>入场登记管理</strong>
          <span>Admin Console</span>
        </div>
      </header>

      <main className="login-main">
        <section className="login-panel" aria-labelledby="login-title">
          <div className="login-heading">
            <span className="login-heading-icon" aria-hidden="true">
              <ShieldCheck size={24} strokeWidth={1.8} />
            </span>
            <div>
              <h1 id="login-title">管理员登录</h1>
              <p>登录后查看和导出入场登记记录</p>
            </div>
          </div>

          {DEMO_MODE && (
            <div className="demo-banner">
              <span>演示模式</span>
              当前使用本地模拟数据，账号密码由后端接入后校验。
            </div>
          )}

          <form className="login-form" onSubmit={handleSubmit}>
            <label className="login-field">
              <span>管理员账号</span>
              <div className="input-with-icon">
                <UserRound size={18} strokeWidth={1.8} aria-hidden="true" />
                <input
                  name="username"
                  autoComplete="username"
                  value={username}
                  onChange={(event) => setUsername(event.target.value)}
                  placeholder="请输入管理员账号"
                  disabled={isSubmitting}
                  required
                />
              </div>
            </label>

            <label className="login-field">
              <span>密码</span>
              <div className="input-with-icon">
                <KeyRound size={18} strokeWidth={1.8} aria-hidden="true" />
                <input
                  name="password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  placeholder="请输入密码"
                  disabled={isSubmitting}
                  required
                />
                <button
                  className="password-toggle"
                  type="button"
                  aria-label={showPassword ? '隐藏密码' : '显示密码'}
                  title={showPassword ? '隐藏密码' : '显示密码'}
                  onClick={() => setShowPassword((current) => !current)}
                >
                  {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
                </button>
              </div>
            </label>

            {error && (
              <div className="login-error" role="alert">
                {error}
              </div>
            )}

            <button className="login-button" type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <LoaderCircle className="spin" size={19} />
              ) : (
                <LogIn size={19} />
              )}
              {isSubmitting ? '正在登录' : '登录后台'}
            </button>
          </form>
        </section>
      </main>

      <footer className="login-footer">
        <span>入场登记管理系统</span>
        <span>管理员密码由后端统一校验</span>
      </footer>
    </div>
  )
}
