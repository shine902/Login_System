const config = require('../config/api')

function recognizeIdCard(filePath) {
  if (!config.ID_CARD_OCR_URL) {
    return Promise.resolve(null)
  }

  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: config.ID_CARD_OCR_URL,
      filePath,
      name: 'file',
      timeout: config.REQUEST_TIMEOUT,
      formData: {
        source: 'wechat-mini-program'
      },
      success(response) {
        let body
        try {
          body = JSON.parse(response.data)
        } catch (error) {
          reject(new Error('身份证识别服务返回格式错误'))
          return
        }

        const isHttpSuccess = response.statusCode >= 200 && response.statusCode < 300
        const isBusinessSuccess =
          body.code === undefined ||
          body.code === 0 ||
          body.code === 200 ||
          body.success === true

        if (isHttpSuccess && isBusinessSuccess) {
          resolve(body.data || body)
          return
        }

        reject(new Error(body.message || `身份证识别失败（${response.statusCode}）`))
      },
      fail(error) {
        reject(new Error(error.errMsg || '身份证照片上传失败'))
      }
    })
  })
}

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

        // 事由同步失败不阻塞登记，用户仍可正常提交
        resolve([])
      },
      fail() {
        resolve([])
      }
    })
  })
}

module.exports = {
  recognizeIdCard,
  submitEntry,
  fetchEntryReasons
}