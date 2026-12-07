import { useEffect, useState } from 'react'
import { CircleAlert, Eye, EyeOff, KeyRound, LoaderCircle, X } from 'lucide-react'
import { ApiError, changePassword } from '../api/adminApi'

export default function ChangePasswordModal({ token, onClose, onSuccess, onUnauthorized }) {
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [showPasswords, setShowPasswords] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    function handleKeyDown(event) {
      if (event.key === 'Escape' && !saving) {
        onClose()
      }
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [onClose, saving])

  async function handleSubmit(event) {
    event.preventDefault()
    if (saving) {
      return
    }
    setError('')

    if (!currentPassword) {
      setError('请输入当前密码')
      return
    }
    if (newPassword.length < 8 || newPassword.length > 72) {
      setError('新密码长度需在 8-72 个字符之间')
      return
    }
    if (!/[A-Za-z]/.test(newPassword) || !/\d/.test(newPassword)) {
      setError('新密码至少需包含字母和数字')
      return
    }
    if (newPassword === currentPassword) {
      setError('新密码不能与当前密码相同')
      return
    }
    if (newPassword !== confirmPassword) {
      setError('两次输入的新密码不一致')
      return
    }

    setSaving(true)
    try {
      await changePassword(token, currentPassword, newPassword)
      onSuccess()
    } catch (submitError) {
      if (submitError instanceof ApiError && submitError.status === 401) {
        onUnauthorized?.()
        return
      }
      setError(submitError.message || '修改密码失败，请稍后重试')
    } finally {
      setSaving(false)
    }
  }

  const inputType = showPasswords ? 'text' : 'password'

  return (
    <div
      className="reason-backdrop"
      role="presentation"
      onMouseDown={() => {
        if (!saving) {
          onClose()
        }
      }}
    >
      <section
        className="confirm-dialog password-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="change-password-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <button
          className="icon-button dialog-close"
          type="button"
          aria-label="关闭"
          disabled={saving}
          onClick={onClose}
        >
          <X size={18} />
        </button>

        <div className="password-dialog-head">
          <span className="password-dialog-icon" aria-hidden="true">
            <KeyRound size={20} strokeWidth={1.8} />
          </span>
          <div>
            <h2 id="change-password-title">修改管理员密码</h2>
            <p>修改成功后当前登录态立即失效，需使用新密码重新登录。</p>
          </div>
        </div>

        <form className="password-form" onSubmit={handleSubmit}>
          <label className="login-field">
            <span>当前密码</span>
            <div className="input-with-icon">
              <KeyRound size={17} strokeWidth={1.8} aria-hidden="true" />
              <input
                type={inputType}
                autoComplete="current-password"
                value={currentPassword}
                onChange={(event) => {
                  setCurrentPassword(event.target.value)
                  setError('')
                }}
                placeholder="请输入当前密码"
                disabled={saving}
                required
              />
            </div>
          </label>

          <label className="login-field">
            <span>新密码（至少 8 位，含字母和数字）</span>
            <div className="input-with-icon">
              <KeyRound size={17} strokeWidth={1.8} aria-hidden="true" />
              <input
                type={inputType}
                autoComplete="new-password"
                value={newPassword}
                onChange={(event) => {
                  setNewPassword(event.target.value)
                  setError('')
                }}
                placeholder="请输入新密码"
                disabled={saving}
                required
              />
              <button
                className="password-toggle"
                type="button"
                aria-label={showPasswords ? '隐藏密码' : '显示密码'}
                onClick={() => setShowPasswords((current) => !current)}
              >
                {showPasswords ? <EyeOff size={17} /> : <Eye size={17} />}
              </button>
            </div>
          </label>

          <label className="login-field">
            <span>确认新密码</span>
            <div className="input-with-icon">
              <KeyRound size={17} strokeWidth={1.8} aria-hidden="true" />
              <input
                type={inputType}
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(event) => {
                  setConfirmPassword(event.target.value)
                  setError('')
                }}
                placeholder="请再次输入新密码"
                disabled={saving}
                required
              />
            </div>
          </label>

          {error && (
            <div className="error-banner" role="alert">
              <CircleAlert size={17} />
              <span>{error}</span>
            </div>
          )}

          <div className="dialog-actions">
            <button className="button button-ghost" type="button" disabled={saving} onClick={onClose}>
              取消
            </button>
            <button className="button button-primary" type="submit" disabled={saving}>
              {saving && <LoaderCircle className="spin" size={16} />}
              {saving ? '提交中' : '确认修改'}
            </button>
          </div>
        </form>
      </section>
    </div>
  )
}
