import { useEffect, useState } from 'react'
import {
  CalendarDays,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  CircleAlert,
  ClipboardList,
  Download,
  Eye,
  EyeOff,
  FileSpreadsheet,
  KeyRound,
  Layers3,
  LoaderCircle,
  LogOut,
  Menu,
  RefreshCw,
  Search,
  ShieldCheck,
  Tags,
  Trash2,
  UsersRound,
  X
} from 'lucide-react'
import {
  ApiError,
  DEMO_MODE,
  deleteEntry,
  exportEntriesData,
  fetchEntries,
  logout,
  revealEntryIdCard
} from '../api/adminApi'
import { exportEntriesToExcel } from '../utils/exportExcel'
import { formatDateTime } from '../utils/formatters'
import ChangePasswordModal from './ChangePasswordModal'
import ConfirmDialog from './ConfirmDialog'
import EntryDetailDrawer from './EntryDetailDrawer'
import ReasonManager from './ReasonManager'

const initialFilters = {
  dateFrom: '',
  dateTo: ''
}

const initialSummary = {
  total: 0,
  today: 0,
  thisWeek: 0
}

function getPageWindow(currentPage, totalPages) {
  const visibleCount = Math.min(5, totalPages)
  const start = Math.max(1, Math.min(currentPage - 2, totalPages - visibleCount + 1))
  return Array.from({ length: visibleCount }, (_, index) => start + index)
}

export default function Dashboard({ session, onLogout }) {
  const [records, setRecords] = useState([])
  const [summary, setSummary] = useState(initialSummary)
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(10)
  const [searchInput, setSearchInput] = useState('')
  const [appliedSearch, setAppliedSearch] = useState('')
  const [filters, setFilters] = useState(initialFilters)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshKey, setRefreshKey] = useState(0)
  const [revealedIdCards, setRevealedIdCards] = useState({})
  const [revealingId, setRevealingId] = useState(null)
  const [selectedEntry, setSelectedEntry] = useState(null)
  const [deleteTarget, setDeleteTarget] = useState(null)
  const [isDeleting, setIsDeleting] = useState(false)
  const [isExporting, setIsExporting] = useState(false)
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [toast, setToast] = useState(null)
  const [reasonManagerOpen, setReasonManagerOpen] = useState(false)
  const [changePasswordOpen, setChangePasswordOpen] = useState(false)

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setAppliedSearch(searchInput.trim())
      setPage(1)
    }, 320)
    return () => window.clearTimeout(timer)
  }, [searchInput])

  useEffect(() => {
    let active = true
    setLoading(true)
    setError('')
    setRevealedIdCards({})

    fetchEntries(session.token, {
      ...filters,
      search: appliedSearch,
      page,
      pageSize
    })
      .then((data) => {
        if (!active) {
          return
        }
        setRecords(data.items || [])
        setTotal(Number(data.total || 0))
        setSummary(data.summary || initialSummary)
      })
      .catch((fetchError) => {
        if (!active) {
          return
        }
        if (fetchError instanceof ApiError && fetchError.status === 401) {
          onLogout()
          return
        }
        setError(fetchError.message || '入场记录加载失败')
      })
      .finally(() => {
        if (active) {
          setLoading(false)
        }
      })

    return () => {
      active = false
    }
  }, [
    session.token,
    page,
    pageSize,
    appliedSearch,
    filters.dateFrom,
    filters.dateTo,
    refreshKey,
    onLogout
  ])

  useEffect(() => {
    if (!toast) {
      return undefined
    }
    const timer = window.setTimeout(() => setToast(null), 2600)
    return () => window.clearTimeout(timer)
  }, [toast])

  const totalPages = Math.max(1, Math.ceil(total / pageSize))
  const pageWindow = getPageWindow(page, totalPages)
  const hasFilters =
    Boolean(searchInput) ||
    Boolean(filters.dateFrom) ||
    Boolean(filters.dateTo)

  function showToast(message, type = 'success') {
    setToast({ message, type, id: Date.now() })
  }

  async function handleSignOut() {
    await logout(session.token)
    onLogout()
  }

  function handleFilterChange(name, value) {
    setFilters((current) => {
      const next = { ...current, [name]: value }
      if (next.dateFrom && next.dateTo && next.dateFrom > next.dateTo) {
        showToast('开始日期不能晚于结束日期', 'error')
        return current
      }
      return next
    })
    setPage(1)
  }

  function clearFilters() {
    setSearchInput('')
    setAppliedSearch('')
    setFilters(initialFilters)
    setPage(1)
  }

  async function toggleIdVisibility(entryId) {
    if (revealedIdCards[entryId]) {
      setRevealedIdCards((current) => {
        const next = { ...current }
        delete next[entryId]
        return next
      })
      return
    }
    if (revealingId) {
      return
    }

    setRevealingId(entryId)
    try {
      const data = await revealEntryIdCard(session.token, entryId)
      setRevealedIdCards((current) => ({
        ...current,
        [entryId]: data.idCardNo
      }))
    } catch (revealError) {
      if (revealError instanceof ApiError && revealError.status === 401) {
        onLogout()
        return
      }
      showToast(revealError.message || '获取明文身份证号失败', 'error')
    } finally {
      setRevealingId(null)
    }
  }

  async function handleDelete() {
    if (!deleteTarget || isDeleting) {
      return
    }

    setIsDeleting(true)
    try {
      await deleteEntry(session.token, deleteTarget.entryId)
      setDeleteTarget(null)
      setSelectedEntry(null)
      if (records.length === 1 && page > 1) {
        setPage(page - 1)
      } else {
        setRefreshKey((current) => current + 1)
      }
      showToast('入场记录已删除')
    } catch (deleteError) {
      if (deleteError instanceof ApiError && deleteError.status === 401) {
        onLogout()
        return
      }
      showToast(deleteError.message || '删除失败', 'error')
    } finally {
      setIsDeleting(false)
    }
  }

  async function handleExport() {
    if (isExporting) {
      return
    }

    setIsExporting(true)
    try {
      const data = await exportEntriesData(session.token, {
        ...filters,
        search: appliedSearch
      })
      if (!data.items || data.items.length === 0) {
        showToast('当前筛选条件下没有可导出的记录', 'error')
        return
      }

      await exportEntriesToExcel(data.items)
      showToast(`已导出 ${data.items.length} 条记录，文件在浏览器下载目录`)
    } catch (exportError) {
      if (exportError instanceof ApiError && exportError.status === 401) {
        onLogout()
        return
      }
      showToast(exportError.message || 'Excel 导出失败', 'error')
    } finally {
      setIsExporting(false)
    }
  }

  const metrics = [
    {
      label: '今日入场',
      value: summary.today,
      icon: CalendarDays,
      tone: 'teal'
    },
    {
      label: '近 7 日入场',
      value: summary.thisWeek,
      icon: UsersRound,
      tone: 'blue'
    },
  ]

  return (
    <div className="admin-shell">
      <aside className={`sidebar ${sidebarOpen ? 'sidebar--open' : ''}`}>
        <div className="sidebar-brand">
          <span className="brand-mark" aria-hidden="true">
            <ShieldCheck size={23} strokeWidth={1.8} />
          </span>
          <div>
            <strong>入场管理</strong>
            <span>Admin Console</span>
          </div>
          <button
            className="sidebar-close"
            type="button"
            aria-label="关闭菜单"
            onClick={() => setSidebarOpen(false)}
          >
            <X size={19} />
          </button>
        </div>

        <nav className="sidebar-nav" aria-label="后台导航">
          <span className="sidebar-nav-label">工作区</span>
          <button className="sidebar-nav-item sidebar-nav-item--active" type="button">
            <Layers3 size={18} strokeWidth={1.8} />
            入场记录
            <span>{total}</span>
          </button>
          <button
            className="sidebar-nav-item"
            type="button"
            onClick={() => setReasonManagerOpen(true)}
          >
            <Tags size={18} strokeWidth={1.8} />
            入场事由
          </button>
          <button className="sidebar-nav-item" type="button" onClick={handleExport}>
            <FileSpreadsheet size={18} strokeWidth={1.8} />
            导出 Excel
          </button>
        </nav>

        <div className="sidebar-note">
          <span>数据来源</span>
          <strong>微信小程序入场登记</strong>
          {DEMO_MODE && <em>当前为演示数据</em>}
        </div>

        <div className="sidebar-account">
          <span className="account-avatar">
            {(session.admin?.name || session.admin?.username || '管').slice(0, 1)}
          </span>
          <div>
            <strong>{session.admin?.name || '管理员'}</strong>
            <span>{session.admin?.username || 'admin'}</span>
          </div>
          <button
            className="icon-button icon-button--dark"
            type="button"
            onClick={() => setChangePasswordOpen(true)}
            aria-label="修改密码"
            title="修改密码"
          >
            <KeyRound size={17} />
          </button>
          <button
            className="icon-button icon-button--dark"
            type="button"
            onClick={handleSignOut}
            aria-label="退出登录"
            title="退出登录"
          >
            <LogOut size={18} />
          </button>
        </div>
      </aside>

      {sidebarOpen && (
        <button
          className="sidebar-overlay"
          type="button"
          aria-label="关闭菜单"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      <main className="admin-main">
        <header className="topbar">
          <div className="topbar-left">
            <button
              className="icon-button mobile-menu-button"
              type="button"
              aria-label="打开菜单"
              onClick={() => setSidebarOpen(true)}
            >
              <Menu size={20} />
            </button>
            <span>管理后台</span>
            <ChevronRight size={15} />
            <strong>入场记录</strong>
          </div>
          <div className="topbar-actions">
            {DEMO_MODE && <span className="demo-chip">演示数据</span>}
            <span className="topbar-date">{formatDateTime(new Date())}</span>
            <button
              className="icon-button"
              type="button"
              aria-label="刷新"
              title="刷新记录"
              onClick={() => setRefreshKey((current) => current + 1)}
            >
              <RefreshCw className={loading ? 'spin' : ''} size={18} />
            </button>
          </div>
        </header>

        <div className="content">
          <section className="page-heading">
            <div>
              <span className="section-kicker">ENTRY RECORDS</span>
              <h1>入场记录</h1>
              <p>查看微信小程序提交的入场人员信息，按条件筛选并导出 Excel。</p>
            </div>
            <button
              className="button button-primary"
              type="button"
              onClick={handleExport}
              disabled={isExporting}
            >
              {isExporting ? (
                <LoaderCircle className="spin" size={18} />
              ) : (
                <Download size={18} />
              )}
              {isExporting ? '正在导出' : '导出 Excel'}
            </button>
          </section>

          <section className="metrics-grid" aria-label="入场统计">
            {metrics.map((metric) => {
              const Icon = metric.icon
              return (
                <article className="metric-tile" key={metric.label}>
                  <span className={`metric-icon metric-icon--${metric.tone}`} aria-hidden="true">
                    <Icon size={19} strokeWidth={1.8} />
                  </span>
                  <div>
                    <span>{metric.label}</span>
                    <strong>{Number(metric.value || 0).toLocaleString('zh-CN')}</strong>
                  </div>
                </article>
              )
            })}
          </section>

          <section className="records-panel" aria-labelledby="records-title">
            <header className="records-header">
              <div>
                <h2 id="records-title">登记明细</h2>
                <span>共 {total.toLocaleString('zh-CN')} 条记录</span>
              </div>

              <div className="filter-bar">
                <label className="search-box">
                  <Search size={17} aria-hidden="true" />
                  <input
                    value={searchInput}
                    onChange={(event) => setSearchInput(event.target.value)}
                    placeholder="搜索姓名或身份证号"
                    aria-label="搜索姓名或身份证号"
                  />
                  {searchInput && (
                    <button
                      type="button"
                      aria-label="清空搜索"
                      onClick={() => setSearchInput('')}
                    >
                      <X size={15} />
                    </button>
                  )}
                </label>

                <div className="date-filter">
                  <input
                    type="date"
                    value={filters.dateFrom}
                    onChange={(event) => handleFilterChange('dateFrom', event.target.value)}
                    aria-label="开始日期"
                  />
                  <span>至</span>
                  <input
                    type="date"
                    value={filters.dateTo}
                    onChange={(event) => handleFilterChange('dateTo', event.target.value)}
                    aria-label="结束日期"
                  />
                </div>

                {hasFilters && (
                  <button className="text-button filter-clear" type="button" onClick={clearFilters}>
                    清除筛选
                  </button>
                )}
              </div>
            </header>

            {error && (
              <div className="error-banner" role="alert">
                <CircleAlert size={18} />
                <span>{error}</span>
                <button type="button" onClick={() => setRefreshKey((current) => current + 1)}>
                  重试
                </button>
              </div>
            )}

            <div className="table-wrap">
              <table className="records-table">
                <thead>
                  <tr>
                    <th className="cell-index">序号</th>
                    <th>姓名</th>
                    <th>身份证号</th>
                    <th>入场事由</th>
                    <th>入场时间</th>
                    <th>来源</th>
                    <th className="cell-actions">操作</th>
                  </tr>
                </thead>
                <tbody>
                  {loading
                    ? Array.from({ length: 6 }, (_, index) => (
                        <tr className="skeleton-row" key={`skeleton-${index}`}>
                          <td><span /></td>
                          <td><span /></td>
                          <td><span /></td>
                          <td><span /></td>
                          <td><span /></td>
                          <td><span /></td>
                          <td><span /></td>
                        </tr>
                      ))
                    : records.map((entry, index) => {
                        const plainId = revealedIdCards[entry.entryId]
                        const idVisible = Boolean(plainId)
                        const isRevealing = revealingId === entry.entryId
                        return (
                          <tr key={entry.entryId}>
                            <td className="cell-index">
                              {(page - 1) * pageSize + index + 1}
                            </td>
                            <td>
                              <strong>{entry.name}</strong>
                            </td>
                            <td>
                              <div className="id-card-cell">
                                <span className="mono">
                                  {idVisible ? plainId : entry.idCardNo}
                                </span>
                                <button
                                  className="table-icon-button"
                                  type="button"
                                  aria-label={idVisible ? '隐藏身份证号' : '显示身份证号'}
                                  title={idVisible ? '隐藏身份证号' : '显示身份证号'}
                                  disabled={isRevealing}
                                  onClick={() => toggleIdVisibility(entry.entryId)}
                                >
                                  {isRevealing ? (
                                    <LoaderCircle className="spin" size={16} />
                                  ) : idVisible ? (
                                    <EyeOff size={16} />
                                  ) : (
                                    <Eye size={16} />
                                  )}
                                </button>
                              </div>
                            </td>
                            <td>
                              <span className="reason-chip">
                                {entry.reasonName || '未填写'}
                              </span>
                            </td>
                            <td>
                              <span className="time-cell">
                                {entry.entryTime || formatDateTime(entry.entryTimestamp)}
                              </span>
                            </td>
                            <td>
                              <span className="source-chip">{entry.source}</span>
                            </td>
                            <td className="cell-actions">
                              <div className="row-actions">
                                <button
                                  className="table-icon-button"
                                  type="button"
                                  aria-label={`查看 ${entry.name} 的记录`}
                                  title="查看详情"
                                  onClick={() => setSelectedEntry(entry)}
                                >
                                  <ClipboardList size={17} />
                                </button>
                                <button
                                  className="table-icon-button table-icon-button--danger"
                                  type="button"
                                  aria-label={`删除 ${entry.name} 的记录`}
                                  title="删除记录"
                                  onClick={() => setDeleteTarget(entry)}
                                >
                                  <Trash2 size={17} />
                                </button>
                              </div>
                            </td>
                          </tr>
                        )
                      })}
                </tbody>
              </table>

              {!loading && !error && records.length === 0 && (
                <div className="empty-state">
                  <span className="empty-state-icon" aria-hidden="true">
                    <Search size={24} />
                  </span>
                  <h3>没有找到匹配记录</h3>
                  <p>调整搜索词或日期范围后再试。</p>
                  {hasFilters && (
                    <button className="button button-ghost" type="button" onClick={clearFilters}>
                      清除筛选
                    </button>
                  )}
                </div>
              )}
            </div>

            <footer className="table-footer">
              <div className="page-size-control">
                <span>每页</span>
                <select
                  value={pageSize}
                  onChange={(event) => {
                    setPageSize(Number(event.target.value))
                    setPage(1)
                  }}
                  aria-label="每页记录数"
                >
                  <option value={10}>10 条</option>
                  <option value={20}>20 条</option>
                  <option value={50}>50 条</option>
                </select>
              </div>

              <div className="pagination">
                <span>
                  第 {page} / {totalPages} 页
                </span>
                <button
                  className="page-button"
                  type="button"
                  aria-label="上一页"
                  disabled={page <= 1 || loading}
                  onClick={() => setPage((current) => current - 1)}
                >
                  <ChevronLeft size={17} />
                </button>
                {pageWindow.map((pageNumber) => (
                  <button
                    className={`page-button ${pageNumber === page ? 'page-button--active' : ''}`}
                    type="button"
                    key={pageNumber}
                    aria-current={pageNumber === page ? 'page' : undefined}
                    disabled={loading}
                    onClick={() => setPage(pageNumber)}
                  >
                    {pageNumber}
                  </button>
                ))}
                <button
                  className="page-button"
                  type="button"
                  aria-label="下一页"
                  disabled={page >= totalPages || loading}
                  onClick={() => setPage((current) => current + 1)}
                >
                  <ChevronRight size={17} />
                </button>
              </div>
            </footer>
          </section>
        </div>
      </main>

      {changePasswordOpen && (
        <ChangePasswordModal
          token={session.token}
          onClose={() => setChangePasswordOpen(false)}
          onSuccess={() => {
            setChangePasswordOpen(false)
            onLogout()
          }}
          onUnauthorized={onLogout}
        />
      )}

      {reasonManagerOpen && (
        <ReasonManager
          token={session.token}
          onClose={() => setReasonManagerOpen(false)}
          onChanged={() => setRefreshKey((current) => current + 1)}
          onUnauthorized={onLogout}
        />
      )}

      <EntryDetailDrawer
        entry={selectedEntry}
        token={session.token}
        onUnauthorized={onLogout}
        onClose={() => setSelectedEntry(null)}
        onDelete={(entry) => setDeleteTarget(entry)}
      />

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="删除入场记录"
        description={
          deleteTarget
            ? `确认删除 ${deleteTarget.name} 的入场记录吗？删除后无法恢复。`
            : ''
        }
        confirmLabel="确认删除"
        loading={isDeleting}
        onCancel={() => {
          if (!isDeleting) {
            setDeleteTarget(null)
          }
        }}
        onConfirm={handleDelete}
      />

      {toast && (
        <div className={`toast toast--${toast.type}`} role="status">
          {toast.type === 'error' ? <CircleAlert size={18} /> : <CheckCircle2 size={18} />}
          <span>{toast.message}</span>
        </div>
      )}
    </div>
  )
}