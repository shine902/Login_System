import { useEffect, useState } from 'react'
import {
  CalendarClock,
  Check,
  Clipboard,
  Copy,
  IdCard,
  Tags,
  Trash2,
  UserRound,
  X
} from 'lucide-react'
import { formatDateTime, maskIdCard } from '../utils/formatters'

export default function EntryDetailDrawer({ entry, onClose, onDelete }) {
  const [copied, setCopied] = useState(false)
  const [showIdCard, setShowIdCard] = useState(false)

  useEffect(() => {
    if (!entry) {
      return undefined
    }

    setCopied(false)
    setShowIdCard(false)
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'

    function handleKeyDown(event) {
      if (event.key === 'Escape') {
        onClose()
      }
    }

    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [entry, onClose])

  if (!entry) {
    return null
  }

  async function handleCopy() {
    try {
      await navigator.clipboard.writeText(entry.idCardNo)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1600)
    } catch {
      setCopied(false)
    }
  }

  const detailRows = [
    {
      label: '姓名',
      value: entry.name,
      icon: UserRound
    },
    {
      label: '身份证号',
      value: showIdCard ? entry.idCardNo : maskIdCard(entry.idCardNo),
      icon: IdCard,
      action: (
        <button
          className="text-button"
          type="button"
          onClick={() => setShowIdCard((current) => !current)}
        >
          {showIdCard ? '隐藏' : '显示'}
        </button>
      )
    },
    {
      label: '入场事由',
      value: entry.reasonName,
      icon: Tags
    },
    {
      label: '入场时间',
      value: entry.entryTime || formatDateTime(entry.entryTimestamp),
      icon: CalendarClock
    },
    {
      label: '数据来源',
      value: entry.source,
      icon: Clipboard
    },
    {
      label: '记录编号',
      value: entry.entryId,
      icon: Clipboard
    }
  ]

  return (
    <div className="drawer-backdrop" role="presentation" onMouseDown={onClose}>
      <aside
        className="detail-drawer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="entry-detail-title"
        onMouseDown={(event) => event.stopPropagation()}
      >
        <header className="drawer-header">
          <div>
            <span className="section-kicker">入场记录</span>
            <h2 id="entry-detail-title">{entry.name}</h2>
          </div>
          <button
            className="icon-button"
            type="button"
            aria-label="关闭详情"
            title="关闭详情"
            onClick={onClose}
          >
            <X size={20} />
          </button>
        </header>

        <div className="drawer-content">
          <div className="detail-list">
            {detailRows.map((row) => {
              const Icon = row.icon
              return (
                <div className="detail-row" key={row.label}>
                  <div className="detail-label">
                    <Icon size={17} strokeWidth={1.8} />
                    <span>{row.label}</span>
                  </div>
                  <div className="detail-value-group">
                    <strong>{row.value || '--'}</strong>
                    {row.action}
                  </div>
                </div>
              )
            })}
          </div>

          <button
            className="copy-id-button"
            type="button"
            onClick={handleCopy}
            disabled={!showIdCard}
          >
            {copied ? <Check size={17} /> : <Copy size={17} />}
            {copied ? '已复制身份证号' : '复制身份证号'}
          </button>
        </div>

        <footer className="drawer-footer">
          <button className="button button-danger-ghost" type="button" onClick={() => onDelete(entry)}>
            <Trash2 size={17} />
            删除记录
          </button>
        </footer>
      </aside>
    </div>
  )
}