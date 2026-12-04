const { formatTime } = require('../../utils/util')
const { recognizeIdCard, submitEntry, fetchEntryReasons } = require('../../api/entry')

const NAME_KEYS = ['name', 'fullname', 'ocrname', 'xm', '姓名', '名字']
const ID_CARD_KEYS = [
  'idcard',
  'idcardno',
  'idcardnumber',
  'idnumber',
  'idno',
  'identitynumber',
  'certificatenumber',
  'certno',
  'cardno',
  'number',
  '身份证',
  '身份证号',
  '公民身份号码'
]

const ID_CARD_18_PATTERN =
  /(?:^|[^0-9])([1-9]\d{5}(?:18|19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx])(?![0-9Xx])/
const ID_CARD_15_PATTERN =
  /(?:^|[^0-9])([1-9]\d{7}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3})(?![0-9Xx])/

function normalizeKey(key) {
  return String(key || '')
    .replace(/[\s_\-:：]/g, '')
    .toLowerCase()
}

function collectText(value, pairs, texts, depth) {
  if (value === null || value === undefined || depth > 8) {
    return
  }

  if (typeof value === 'string') {
    const text = value.trim()
    if (!text) {
      return
    }

    texts.push(text)
    if ((text.startsWith('{') && text.endsWith('}')) || (text.startsWith('[') && text.endsWith(']'))) {
      try {
        collectText(JSON.parse(text), pairs, texts, depth + 1)
      } catch (error) {
        // Non-JSON strings are still kept as OCR text.
      }
    }
    return
  }

  if (typeof value !== 'object') {
    return
  }

  Object.keys(value).forEach((key) => {
    const child = value[key]
    const normalizedKey = normalizeKey(key)

    if (typeof child === 'string' || typeof child === 'number') {
      pairs.push({
        key: normalizedKey,
        value: String(child).trim()
      })
    }

    collectText(child, pairs, texts, depth + 1)
  })
}

function getCandidate(pairs, aliases) {
  const match = pairs.find((item) => {
    const key = item.key
    return item.value && aliases.some((alias) => key === alias)
  })
  return match ? match.value : ''
}

function cleanName(value) {
  return String(value || '')
    .replace(/^(姓名|名字)\s*[:：]?\s*/, '')
    .replace(/\s+/g, '')
    .trim()
}

function cleanIdCard(value) {
  return String(value || '')
    .replace(/[^0-9Xx]/g, '')
    .toUpperCase()
}

function findIdCard(texts, pairs) {
  for (let index = 0; index < texts.length; index += 1) {
    const match =
      texts[index].match(ID_CARD_18_PATTERN) || texts[index].match(ID_CARD_15_PATTERN)
    if (match) {
      return cleanIdCard(match[1])
    }
  }

  return cleanIdCard(getCandidate(pairs, ID_CARD_KEYS))
}

function findName(texts, pairs) {
  const pairValue = cleanName(getCandidate(pairs, NAME_KEYS))
  if (pairValue) {
    return pairValue
  }

  for (let index = 0; index < texts.length; index += 1) {
    const match = texts[index].match(
      /(?:姓名|名字)\s*[:：]?\s*([\u4e00-\u9fa5·]{2,20}?)(?=\s|性别|民族|出生|住址|公民身份号码|$)/
    )
    if (match) {
      return cleanName(match[1])
    }
  }

  return ''
}

function extractIdCardInfo(payload) {
  const pairs = []
  const texts = []
  collectText(payload, pairs, texts, 0)

  // 只取姓名和身份证号：照片仅用于本次识别，不进入登记数据
  return {
    name: findName(texts, pairs),
    idCardNo: findIdCard(texts, pairs)
  }
}

function isValidIdCard(value) {
  return (
    /^[1-9]\d{5}(?:18|19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dX]$/.test(
      value
    ) ||
    /^[1-9]\d{7}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}$/.test(value)
  )
}

function chooseIdCardImage() {
  return new Promise((resolve, reject) => {
    if (wx.chooseMedia) {
      wx.chooseMedia({
        count: 1,
        mediaType: ['image'],
        sourceType: ['camera'],
        camera: 'back',
        success(result) {
          const file = result.tempFiles && result.tempFiles[0]
          if (file && file.tempFilePath) {
            resolve(file.tempFilePath)
            return
          }
          reject(new Error('未获取到身份证照片'))
        },
        fail(error) {
          reject(new Error(error.errMsg || '未能拍摄身份证'))
        }
      })
      return
    }

    wx.chooseImage({
      count: 1,
      sourceType: ['camera'],
      sizeType: ['compressed'],
      success(result) {
        const filePath = result.tempFilePaths && result.tempFilePaths[0]
        if (filePath) {
          resolve(filePath)
          return
        }
        reject(new Error('未获取到身份证照片'))
      },
      fail(error) {
        reject(new Error(error.errMsg || '未能拍摄身份证'))
      }
    })
  })
}

Page({
  data: {
    form: {
      name: '',
      idCardNo: ''
    },
    reasons: [],
    reasonIndex: 0,
    selectedReasonId: null,
    selectedReasonLabel: '',
    entryTime: '',
    entryTimestamp: 0,
    idCardImage: '',
    idCardRecognized: false,
    isRecognizing: false,
    captureTitle: '点击拍摄身份证',
    captureHint: '请将身份证正面完整放入取景框',
    isSubmitting: false,
    formError: ''
  },

  onLoad() {
    this.syncEntryTime()
  },

  onShow() {
    if (!this.data.entryTime) {
      this.syncEntryTime()
    }
    this.loadReasons()
  },

  loadReasons() {
    fetchEntryReasons()
      .then((items) => {
        if (!items || !items.length) {
          this.setData({
            reasons: [],
            reasonIndex: 0,
            selectedReasonId: null,
            selectedReasonLabel: ''
          })
          return
        }

        const currentId = this.data.selectedReasonId
        const matchedIndex = items.findIndex((item) => item.id === currentId)
        // 默认选中排序第一的事由（应急局考试）
        const reasonIndex = matchedIndex >= 0 ? matchedIndex : 0
        const selected = items[reasonIndex]

        this.setData({
          reasons: items,
          reasonIndex,
          selectedReasonId: selected ? selected.id : null,
          selectedReasonLabel: selected ? selected.name : ''
        })
      })
      .catch(() => {
        // 同步失败时保持原有选择，不影响登记
      })
  },

  syncEntryTime() {
    const now = new Date()
    this.setData({
      entryTime: formatTime(now),
      entryTimestamp: now.getTime()
    })
  },

  onCaptureIdCard() {
    if (this.data.isRecognizing) {
      return
    }

    chooseIdCardImage()
      .then((filePath) => {
        const now = new Date()
        this.setData({
          idCardImage: filePath,
          idCardRecognized: false,
          isRecognizing: true,
          entryTime: formatTime(now),
          entryTimestamp: now.getTime(),
          captureTitle: '身份证照片已拍摄',
          captureHint: '正在读取身份证信息',
          formError: ''
        })
        return recognizeIdCard(filePath)
      })
      .then((result) => {
        if (!result) {
          this.setData({
            isRecognizing: false,
            captureTitle: '点击可重新拍摄',
            captureHint: '请手动填写下方姓名和身份证号'
          })
          wx.showToast({
            title: '请手动填写身份信息',
            icon: 'none'
          })
          return
        }

        const cardInfo = extractIdCardInfo(result)
        const recognized = Boolean(cardInfo.name || cardInfo.idCardNo)
        const updates = {
          isRecognizing: false,
          idCardRecognized: recognized,
          captureTitle: recognized ? '身份证已识别' : '未识别到身份证信息',
          captureHint: recognized ? '照片已丢弃，仅保留姓名和身份证号' : '请手动填写下方身份信息'
        }

        // 识别成功立即丢弃照片：清空预览，并删除手机上的临时文件
        if (recognized) {
          const localImage = this.data.idCardImage
          updates.idCardImage = ''
          if (localImage) {
            try {
              wx.getFileSystemManager().unlink({
                filePath: localImage,
                success() {},
                fail() {}
              })
            } catch (error) {
              // 临时文件由微信管理，删除失败不影响登记
            }
          }
        }

        if (cardInfo.name) {
          updates['form.name'] = cardInfo.name
        }
        if (cardInfo.idCardNo) {
          updates['form.idCardNo'] = cardInfo.idCardNo
        }

        this.setData(updates)
        wx.showToast({
          title: recognized ? '身份证识别成功' : '请手动填写身份信息',
          icon: recognized ? 'success' : 'none'
        })
      })
      .catch((error) => {
        this.setData({
          isRecognizing: false,
          captureTitle: '点击重新拍摄身份证',
          captureHint: '拍摄失败，也可以直接手动填写'
        })
        wx.showToast({
          title: error.message || '拍摄失败',
          icon: 'none'
        })
      })
  },

  onFieldInput(event) {
    const field = event.currentTarget.dataset.field
    this.setData({
      [`form.${field}`]: event.detail.value,
      formError: ''
    })
  },

  onIdCardInput(event) {
    const idCardNo = cleanIdCard(event.detail.value).slice(0, 18)
    this.setData({
      'form.idCardNo': idCardNo,
      formError: ''
    })
  },

  onReasonChange(event) {
    const reasonIndex = Number(event.detail.value)
    const selected = this.data.reasons[reasonIndex]
    this.setData({
      reasonIndex,
      selectedReasonId: selected ? selected.id : null,
      selectedReasonLabel: selected ? selected.name : '',
      formError: ''
    })
  },

  validateForm() {
    const name = this.data.form.name.trim()
    const idCardNo = cleanIdCard(this.data.form.idCardNo)

    if (!name) {
      return { message: '请输入姓名' }
    }
    if (!isValidIdCard(idCardNo)) {
      return { message: '请输入有效的身份证号' }
    }
    if (!this.data.selectedReasonId) {
      return { message: '请选择入场事由' }
    }

    return {
      value: {
        name,
        idCardNo,
        reasonId: this.data.selectedReasonId,
        reasonName: this.data.selectedReasonLabel
      }
    }
  },

  onSubmit() {
    if (this.data.isSubmitting) {
      return
    }

    const validation = this.validateForm()
    if (validation.message) {
      this.setData({ formError: validation.message })
      wx.showToast({
        title: validation.message,
        icon: 'none'
      })
      return
    }

    const now = new Date()
    const entryTimestamp = now.getTime()
    const payload = {
      ...validation.value,
      entryTime: formatTime(now),
      entryTimestamp,
      entryTimeIso: now.toISOString(),
      source: 'wechat-mini-program'
    }

    this.setData({
      isSubmitting: true,
      formError: '',
      entryTime: payload.entryTime,
      entryTimestamp
    })

    submitEntry(payload)
      .then((result) => {
        wx.showToast({
          title: result && result.mock ? '已保存到本机' : '登记成功',
          icon: 'success'
        })
        this.resetForm()
      })
      .catch((error) => {
        this.setData({
          formError: error.message || '提交失败，请稍后重试'
        })
        wx.showToast({
          title: error.message || '提交失败，请稍后重试',
          icon: 'none'
        })
      })
      .finally(() => {
        this.setData({ isSubmitting: false })
      })
  },

  resetForm() {
    const now = new Date()
    const firstReason = this.data.reasons[0]
    this.setData({
      form: {
        name: '',
        idCardNo: ''
      },
      reasonIndex: 0,
      selectedReasonId: firstReason ? firstReason.id : null,
      selectedReasonLabel: firstReason ? firstReason.name : '',
      entryTime: formatTime(now),
      entryTimestamp: now.getTime(),
      idCardImage: '',
      idCardRecognized: false,
      isRecognizing: false,
      captureTitle: '点击拍摄身份证',
      captureHint: '请将身份证正面完整放入取景框',
      formError: ''
    })
  }
})