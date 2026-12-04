import { useEffect, useState } from 'react'
import {
  CircleAlert,
  LoaderCircle,
  Pencil,
  Plus,
  Power,
  Tags,
  X
} from 'lucide-react'
import { createReason, deleteReason, fetchReasons, updateReason } from '../api/adminApi'

const emptyForm = {
  id: null,
  name: '',
  description: '',
  sortOrder: 0,
  enabled: true
}

export default function ReasonManager({ token, onClose, onChanged }) {
  const [reasons, setReasons] = useState([])
  const [form, setForm] = useState(emptyForm)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [busyId, setBusyId] = useState(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  useEffect(() => {
    let active = true
    setLoading(true)
    setError('')
    fetchReasons(token)
      .then((data) => {
        if (active) {
          setReasons(Array.isArray(data) ? data : [])
        }
      })
      .catch((fetchError) => {
        if (active) {
          setError(fetchError.message || '入场事由加载失败')
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false)
        }
      })
    return () => {
      active = false
    }
  }, [token])

  useEffect(() => {
    function handleKeyDown(event) {
      if (event.key === 'Escape') {
        onClose()
      }
    }
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = ''
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [onClose])

  async function reload() {
    const data = await fetchReasons(token)
    setReasons(Array.isArray(data) ? data : [])
  }

  function handleFieldChange(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
    setError('')
    setNotice('')
  }

  function startEdit(reason) {
    setForm({
      id: reason.id,
      name: reason.name,
      description: reason.description || '',
      sortOrder: reason.sortOrder,
      enabled: reason.enabled
    })
    setNotice('')
    setError('')
  }

  function cancelEdit() {
    setForm(emptyForm)
    setError('')
    setNotice('')
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (saving) {
      return
    }
    const name = form.name.trim()
    if (!name) {
      setError('请输入入场事由名称')
      return
    }

    setSaving(true)
    setError('')
    setNotice('')
    try {
      const payload = {
        name,
        description: form.description.trim(),
        sortOrder: Number(form.sortOrder) || 0,
        enabled: form.enabled !== false
      }
      if (form.id) {
        await updateReason(token, form.id, payload)
        setNotice('入场事由已更新，小程序端刷新后即可同步')
      } else {
        await createReason(token, payload)
        setNotice('入场事由已新增，小程序端刷新后即可同步')
      }
      setForm(emptyForm)
      await reload()
      onChanged?.()
    } catch (submitError) {
      setError(submitError.message || '保存失败')
    } finally {
      setSaving(false)
    }
  }

  async function handleToggle(reason) {
    if (busyId) {
      return
    }
    setBusyId(reason.id)
    setError('')
    setNotice('')
    try {
      await updateReason(token, reason.id, {
        name: reason.name,
        description: reason.description || '',
        sortOrder: reason.sortOrder,
        enabled: !reason.enabled
      })
      await reload()
      onChanged?.()
      setNotice(reason.enabled ? '已停用，小程序端不再显示该事由' : '已启用，小程序端可重新选择')
    } catch (toggleError) {
      setError(toggleError.message || '操作失败')
    } finally {
      setBusyId(null)
    }
  }

  async function handleDisable(reason) {
    if (busyId) {
      return
    }
    setBusyId(reason.id)
    setError('')
    setNotice('')
    try {
      await deleteReason(token, reason.id)
      await reload()
      onChanged?.()
      setNotice('已停用，小程序端不再显示该事由')
    } catch (disableError) {
      setError(disableError.message || '停用失败')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div className="reason-backdrop" role="presentation" onMouseDown={onClose}>
      <section
        className="reason-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="reason-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <header className="reason-header">
          <div>
            <span className="section-kicker">ENTRY REASONS</span>
            <h2 id="reason-title">入场事由</h2>
            <p>新增或停用的事由会实时同步到微信小程序，登记时可直接选择。</p>
          </div>
          <button className="icon-button" type="button" aria-label="关闭" onClick={onClose}>
            <X size={20} />
          </button>
        </header>

        <form className="reason-form" onSubmit={handleSubmit}>
          <label className="reason-field">
            <span>事由名称</span>
            <input
              name="name"
              value={form.name}
              onChange={handleFieldChange}
              maxLength={50}
              placeholder="例如：访客面试"
            />
          </label>
          <label className="reason-field reason-field--wide">
            <span>说明（可选）</span>
            <input
              name="description"
              value={form.description}
              onChange={handleFieldChange}
              maxLength={200}
              placeholder="补充事由的适用范围"
            />
          </label>
          <label className="reason-field reason-field--narrow">
            <span>排序</span>
            <input
              name="sortOrder"
              type="number"
              value={form.sortOrder}
              onChange={handleFieldChange}
              min="0"
              max="9999"
            />
          </label>
          <div className="reason-form-actions">
            <button className="button button-primary" type="submit" disabled={saving}>
              {saving ? <LoaderCircle className="spin" size={17} /> : form.id ? <Pencil size={17} /> : <Plus size={17} />}
              {saving ? '保存中' : form.id ? '保存修改' : '新增事由'}
            </button>
            {form.id && (
              <button className="button button-ghost" type="button" onClick={cancelEdit}>
                取消编辑
              </button>
            )}
          </div>
        </form>

        {error && (
          <div className="error-banner" role="alert">
            <CircleAlert size={18} />
            <span>{error}</span>
          </div>
        )}
        {notice && <div className="reason-notice">{notice}</div>}

        <div className="reason-table-wrap">
          <table className="reason-table">
            <thead>
              <tr>
                <th>事由名称</th>
                <th>说明</th>
                <th>排序</th>
                <th>状态</th>
                <th className="cell-actions">操作</th>
              </tr>
            </thead>
            <tbody>
              {loading ? (
                <tr>
                  <td colSpan={5} className="reason-loading">
                    <LoaderCircle className="spin" size={18} /> 正在加载
                  </td>
                </tr>
              ) : reasons.length === 0 ? (
                <tr>
                  <td colSpan={5} className="reason-empty">
                    <Tags size={22} />
                    <span>还没有入场事由，先在上方新增一个</span>
                  </td>
                </tr>
              ) : (
                reasons.map((reason) => (
                  <tr key={reason.id} className={reason.enabled ? '' : 'reason-row--disabled'}>
                    <td>
                      <strong>{reason.name}</strong>
                    </td>
                    <td className="reason-description">{reason.description || '--'}</td>
                    <td>{reason.sortOrder}</td>
                    <td>
                      <span className={`reason-status ${reason.enabled ? 'reason-status--on' : 'reason-status--off'}`}>
                        {reason.enabled ? '已启用' : '已停用'}
                      </span>
                    </td>
                    <td className="cell-actions">
                      <div className="row-actions">
                        <button
                          className="table-icon-button"
                          type="button"
                          title="编辑"
                          aria-label={`编辑 ${reason.name}`}
                          onClick={() => startEdit(reason)}
                        >
                          <Pencil size={16} />
                        </button>
                        <button
                          className="table-icon-button"
                          type="button"
                          title={reason.enabled ? '停用' : '启用'}
                          aria-label={reason.enabled ? `停用 ${reason.name}` : `启用 ${reason.name}`}
                          disabled={busyId === reason.id}
                          onClick={() => handleToggle(reason)}
                        >
                          {busyId === reason.id ? <LoaderCircle className="spin" size={16} /> : <Power size={16} />}
                        </button>
                        {reason.enabled && (
                          <button
                            className="table-icon-button table-icon-button--danger"
                            type="button"
                            title="停用并从列表隐藏"
                            aria-label={`停用 ${reason.name}`}
                            disabled={busyId === reason.id}
                            onClick={() => handleDisable(reason)}
                          >
                            <X size={16} />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <footer className="reason-footer">
          <span>共 {reasons.length} 条，启用 {reasons.filter((item) => item.enabled).length} 条</span>
          <button className="button button-ghost" type="button" onClick={onClose}>
            关闭
          </button>
        </footer>
      </section>
    </div>
  )
}
