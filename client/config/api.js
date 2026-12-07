// 按微信小程序运行环境区分后端地址，防止把本机地址或本地 Mock 误发到正式版：
// - develop（开发版 / 开发者工具）：本机联调默认 http://127.0.0.1:8080，真机调试可临时改为局域网 IP
// - trial（体验版）：上线测试前改为已备案 HTTPS 域名（如 https://entry.example.com）
// - release（正式版）：必须为已备案 HTTPS 域名，且严禁降级为本地缓存 Mock
const ENV_BASE_URLS = {
  develop: 'http://127.0.0.1:8080',
  trial: '',
  release: ''
}

function detectEnvVersion() {
  try {
    if (typeof wx !== 'undefined' && typeof wx.getAccountInfoSync === 'function') {
      const info = wx.getAccountInfoSync()
      const version = info && info.miniProgram && info.miniProgram.envVersion
      if (version === 'develop' || version === 'trial' || version === 'release') {
        return version
      }
    }
  } catch (error) {
    // 非微信运行时回退为 develop
  }
  return 'develop'
}

function buildConfig(envVersion = detectEnvVersion(), overrides = ENV_BASE_URLS) {
  const rawBase = String((overrides && overrides[envVersion]) || '').trim().replace(/\/$/, '')
  const isProductionLike = envVersion === 'release' || envVersion === 'trial'
  const isHttps = /^https:\/\/[^/\s]+/i.test(rawBase)

  // 正式版/体验版强制要求 HTTPS，拒绝 http:// 或局域网地址误上线
  let apiBaseUrl = rawBase
  let configError = ''
  if (isProductionLike) {
    if (!rawBase) {
      apiBaseUrl = ''
      configError = '服务地址尚未配置，请联系管理员发布正式域名配置'
    } else if (!isHttps) {
      apiBaseUrl = ''
      configError = '线上环境必须使用 HTTPS 服务地址'
    }
  }

  return {
    ENV_VERSION: envVersion,
    API_BASE_URL: apiBaseUrl,
    CONFIG_ERROR: configError,
    ID_CARD_OCR_URL: apiBaseUrl ? `${apiBaseUrl}/api/ocr/id-card` : '',
    ENTRY_SUBMIT_URL: apiBaseUrl ? `${apiBaseUrl}/api/entries` : '',
    ENTRY_REASONS_URL: apiBaseUrl ? `${apiBaseUrl}/api/entry-reasons` : '',
    REQUEST_TIMEOUT: 10000,
    OCR_TIMEOUT: 15000,
    // 仅开发版允许在未配置地址时写入本机缓存，体验版与正式版严禁本地 Mock
    ALLOW_LOCAL_MOCK: envVersion === 'develop',
    LOCAL_STORAGE_KEY: 'entry_registrations',
    buildConfig
  }
}

module.exports = buildConfig()
