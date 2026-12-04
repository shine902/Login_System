import { createMockSummary, mockEntries } from '../data/mockEntries'
import { toDateKey } from '../utils/formatters'

const API_BASE_URL = (import.meta.env.VITE_ADMIN_API_BASE_URL || '').replace(/\/$/, '')
export const DEMO_MODE = String(import.meta.env.VITE_DEMO_MODE || 'false') === 'true'

const SESSION_KEY = 'come-here-admin-session'
let mockEntryStore = [...mockEntries]
let mockReasonStore = [
  { id: 1, name: '应急局考试', description: '应急管理局组织的考试入场', sortOrder: 10, enabled: true },
  { id: 2, name: '外来宾客', description: '外来宾客来访登记', sortOrder: 20, enabled: true },
  { id: 3, name: '施工后勤人员', description: '施工及后勤人员入场', sortOrder: 30, enabled: true }
]
let mockReasonSequence = 4

export class ApiError extends Error {
  constructor(message, status = 0) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

function sleep(milliseconds) {
  return new Promise((resolve) => {
    window.setTimeout(resolve, milliseconds)
  })
}

function buildUrl(path, params = {}) {
  if (!API_BASE_URL) {
    throw new ApiError('管理后台接口尚未配置')
  }

  const url = new URL(`${API_BASE_URL}${path}`)
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      url.searchParams.set(key, String(value))
    }
  })
  return url
}

async function request(path, options = {}) {
  const { method = 'GET', token, body, params } = options
  const response = await fetch(buildUrl(path, params), {
    method,
    headers: {
      Accept: 'application/json',
      ...(body ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    ...(body ? { body: JSON.stringify(body) } : {})
  })

  let payload = null
  try {
    payload = await response.json()
  } catch {
    throw new ApiError('后端返回了无法解析的数据', response.status)
  }

  const businessSuccess =
    payload.code === undefined ||
    payload.code === 0 ||
    payload.code === 200 ||
    payload.success === true

  if (!response.ok || !businessSuccess) {
    throw new ApiError(payload.message || `请求失败（${response.status}）`, response.status)
  }

  return payload.data === undefined ? payload : payload.data
}

function matchesFilters(entry, filters) {
  const search = String(filters.search || '').trim().toLowerCase()
  if (
    search &&
    !entry.name.toLowerCase().includes(search) &&
    !entry.idCardNo.toLowerCase().includes(search)
  ) {
    return false
  }

  const entryDateKey = toDateKey(entry.entryTimestamp)
  if (filters.dateFrom && entryDateKey < filters.dateFrom) {
    return false
  }
  if (filters.dateTo && entryDateKey > filters.dateTo) {
    return false
  }

  return true
}

export function readSession() {
  try {
    const value = window.sessionStorage.getItem(SESSION_KEY)
    return value ? JSON.parse(value) : null
  } catch {
    return null
  }
}

export function clearSession() {
  window.sessionStorage.removeItem(SESSION_KEY)
}

function saveSession(session) {
  window.sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
  return session
}

export async function login(username, password) {
  if (DEMO_MODE) {
    await sleep(450)
    if (!username.trim() || !password) {
      throw new ApiError('请输入管理员账号和密码')
    }
    return saveSession({
      token: 'demo-token',
      demo: true,
      admin: {
        username,
        name: '演示管理员'
      }
    })
  }

  const data = await request('/api/admin/login', {
    method: 'POST',
    body: { username: username.trim(), password }
  })

  return saveSession({
    token: data.token,
    demo: false,
    admin: data.admin || { username }
  })
}

export async function fetchEntries(token, filters = {}) {
  const page = Number(filters.page || 1)
  const pageSize = Number(filters.pageSize || 10)

  if (DEMO_MODE) {
    await sleep(320)
    const filtered = mockEntryStore.filter((entry) => matchesFilters(entry, filters))
    const start = (page - 1) * pageSize
    return {
      items: filtered.slice(start, start + pageSize),
      total: filtered.length,
      page,
      pageSize,
      summary: createMockSummary(mockEntryStore)
    }
  }

  return request('/api/admin/entries', {
    token,
    params: {
      page,
      pageSize,
      search: filters.search,
      dateFrom: filters.dateFrom,
      dateTo: filters.dateTo
    }
  })
}

export async function deleteEntry(token, entryId) {
  if (DEMO_MODE) {
    await sleep(280)
    mockEntryStore = mockEntryStore.filter((entry) => entry.entryId !== entryId)
    return { success: true }
  }

  return request(`/api/admin/entries/${encodeURIComponent(entryId)}`, {
    method: 'DELETE',
    token
  })
}

export async function fetchReasons(token) {
  if (DEMO_MODE) {
    await sleep(180)
    return [...mockReasonStore].sort(
      (left, right) => left.sortOrder - right.sortOrder || left.id - right.id
    )
  }

  return request('/api/admin/reasons', { token })
}

export async function createReason(token, payload) {
  if (DEMO_MODE) {
    await sleep(220)
    if (mockReasonStore.some((reason) => reason.name === payload.name)) {
      throw new ApiError('该入场事由已存在', 409)
    }
    const reason = {
      id: mockReasonSequence,
      enabled: payload.enabled !== false,
      sortOrder: Number(payload.sortOrder) || 0,
      description: payload.description || '',
      name: payload.name
    }
    mockReasonSequence += 1
    mockReasonStore.push(reason)
    return reason
  }

  return request('/api/admin/reasons', { method: 'POST', token, body: payload })
}

export async function updateReason(token, reasonId, payload) {
  if (DEMO_MODE) {
    await sleep(200)
    const target = mockReasonStore.find((reason) => reason.id === reasonId)
    if (!target) {
      throw new ApiError('入场事由不存在', 404)
    }
    if (mockReasonStore.some((reason) => reason.name === payload.name && reason.id !== reasonId)) {
      throw new ApiError('该入场事由已存在', 409)
    }
    Object.assign(target, {
      name: payload.name,
      description: payload.description || '',
      sortOrder: Number(payload.sortOrder) || 0,
      enabled: payload.enabled !== false
    })
    return target
  }

  return request(`/api/admin/reasons/${reasonId}`, { method: 'PUT', token, body: payload })
}

export async function deleteReason(token, reasonId) {
  if (DEMO_MODE) {
    await sleep(180)
    const target = mockReasonStore.find((reason) => reason.id === reasonId)
    if (target) {
      target.enabled = false
    }
    return { success: true }
  }

  return request(`/api/admin/reasons/${reasonId}`, { method: 'DELETE', token })
}