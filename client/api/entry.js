const config = require('../config/api')

function saveLocally(payload) {
  const records = wx.getStorageSync(config.LOCAL_STORAGE_KEY) || []
  records.unshift({
    ...payload,
    localId: `local_${Date.now()}`,
    savedAt: new Date().toISOString()
  })
  wx.setStorageSync(config.LOCAL_STORAGE_KEY, records.slice(0, 100))
}

function submitEntry(payload) {
  if (config.CONFIG_ERROR) {
    return Promise.reject(new Error(config.CONFIG_ERROR))
  }
  if (!config.ENTRY_SUBMIT_URL) {
    if (!config.ALLOW_LOCAL_MOCK) {
      return Promise.reject(new Error('入场登记接口尚未配置'))
    }

    saveLocally(payload)
    return new Promise((resolve) => {
      setTimeout(() => resolve({ mock: true }), 300)
    })
  }

  return new Promise((resolve, reject) => {
    wx.request({
      url: config.ENTRY_SUBMIT_URL,
      method: 'POST',
      timeout: config.REQUEST_TIMEOUT,
      header: {
        'Content-Type': 'application/json'
      },
      data: payload,
      success(response) {
        const body = response.data || {}
        const isHttpSuccess = response.statusCode >= 200 && response.statusCode < 300
        const isBusinessSuccess =
          body.code === undefined ||
          body.code === 0 ||
          body.code === 200 ||
          body.success === true

        if (isHttpSuccess && isBusinessSuccess) {
          resolve(body)
          return
        }

        reject(new Error(body.message || `提交失败（${response.statusCode}）`))
      },
      fail(error) {
        reject(new Error(error.errMsg || '网络异常，请稍后重试'))
      }
    })
  })
}

function fetchEntryReasons() {
  if (!config.ENTRY_REASONS_URL) {
    return Promise.resolve([])
  }

  return new Promise((resolve) => {
    wx.request({
      url: config.ENTRY_REASONS_URL,
      method: 'GET',
      timeout: config.REQUEST_TIMEOUT,
      success(response) {
        const body = response.data || {}
        const isHttpSuccess = response.statusCode >= 200 && response.statusCode < 300
        const isBusinessSuccess =
          body.code === undefined ||
          body.code === 0 ||
          body.code === 200 ||
          body.success === true

        if (isHttpSuccess && isBusinessSuccess && Array.isArray(body.data)) {
          resolve(
            body.data.map((item) => ({
              id: item.id,
              name: item.name,
              description: item.description || ''
            }))
          )
          return
        }

        // 事由加载失败时返回空列表，页面将展示「点此重试」提示
        resolve([])
      },
      fail() {
        resolve([])
      }
    })
  })
}

function recognizeIdCard(filePath) {
  if (config.CONFIG_ERROR) {
    return Promise.reject(new Error(config.CONFIG_ERROR))
  }
  if (!config.ID_CARD_OCR_URL) {
    return Promise.reject(new Error('身份证识别接口尚未配置，请手动填写'))
  }

  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: config.ID_CARD_OCR_URL,
      filePath,
      name: 'file',
      timeout: config.OCR_TIMEOUT || 15000,
      formData: {
        source: 'wechat-mini-program'
      },
      success(response) {
        let body = {}
        try {
          body = typeof response.data === 'string' ? JSON.parse(response.data) : response.data || {}
        } catch (parseError) {
          reject(new Error('识别服务返回格式异常，请手动填写'))
          return
        }

        const isHttpSuccess = response.statusCode >= 200 && response.statusCode < 300
        const isBusinessSuccess =
          body.code === undefined ||
          body.code === 0 ||
          body.code === 200 ||
          body.success === true

        if (isHttpSuccess && isBusinessSuccess) {
          const data = body.data || {}
          resolve({
            name: String(data.name || '').trim(),
            idCardNo: String(data.idCardNo || '').trim()
          })
          return
        }

        reject(new Error(body.message || `识别失败（${response.statusCode}），请手动填写`))
      },
      fail(error) {
        const msg = (error && error.errMsg) || ''
        if (msg.indexOf('timeout') !== -1) {
          reject(new Error('识别超时，请重试或手动填写'))
          return
        }
        reject(new Error('识别服务暂不可用，请手动填写'))
      }
    })
  })
}

module.exports = {
  submitEntry,
  fetchEntryReasons,
  recognizeIdCard
}