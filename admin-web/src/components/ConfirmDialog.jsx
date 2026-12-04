import { AlertTriangle, LoaderCircle, X } from 'lucide-react'

export default function ConfirmDialog({
  open,
  title,
  description,
  confirmLabel = '确认',
  loading = false,
  onCancel,
  onConfirm
}) {
  if (!open) {
    return null
  }

  return (
    <div className="dialog-backdrop" role="presentation" onMouseDown={onCancel}>
      <section
        className="confirm-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="confirm-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <button
          className="icon-button dialog-close"
          type="button"
          onClick={onCancel}
          aria-label="关闭"
          title="关闭"
          disabled={loading}
        >
          <X size={18} />
        </button>
        <span className="dialog-warning-icon" aria-hidden="true">
          <AlertTriangle size={22} />
        </span>
        <h2 id="confirm-title">{title}</h2>
        <p>{description}</p>
        <div className="dialog-actions">
          <button className="button button-ghost" type="button" onClick={onCancel} disabled={loading}>
            取消
          </button>
          <button
            className="button button-danger"
            type="button"
            onClick={onConfirm}
            disabled={loading}
          >
            {loading && <LoaderCircle className="spin" size={17} />}
            {loading ? '正在删除' : confirmLabel}
          </button>
        </div>
      </section>
    </div>
  )
}
