const { formatTime } = require('../../utils/util')
const { submitEntry, fetchEntryReasons } = require('../../api/entry')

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

function compareVersion(left, right) {
  const a = String(left || '0').split('.').map(Number)
  const b = String(right || '0').split('.').map(Number)
  const length = Math.max(a.length, b.length)
  for (let i = 0; i < length; i += 1) {
    const x = a[i] || 0
    const y = b[i] || 0
    if (x !== y) {
      return x > y ? 1 : -1
    }
  }
  return 0
}

function canUseLocalOcr() {
  if (typeof wx.createVKSession !== 'function') {
    return false
  }
  try {
    const info = wx.getSystemInfoSync()
    return compareVersion(info.SDKVersion, '2.27.0') >= 0
  } catch (error) {
    return false
  }
}

function isPlausibleName(value) {
  return (
    /^[\u4e00-\u9fa5·]{2,6}$/.test(value) &&
    !/(性别|民族|出生|住址|公民|号码|姓名|签发|有效)/.test(value)
  )
}

function parseLocalOcrTexts(texts) {
  // 一个 anchor.text 里可能包含换行，必须拆成独立行再解析
  const lines = []
  ;(texts || []).forEach((text) => {
    String(text || '')
      .split(/\r?\n/)
      .forEach((part) => {
        const line = part.replace(/\s+/g, ' ').trim()
        if (line) {
          lines.push(line)
        }
      })
  })
  const joined = lines.join(' ')
  const pairs = []
  let name = findName(lines, pairs)

  if (!name) {
    // 整段文本兜底：兼容 OCR 把「姓名」和名字拆成多行
    const matched = joined.match(
      /(?:姓名|名字)\s*[:：]?\s*([\u4e00-\u9fa5·]{2,10}?)(?=\s|性别|民族|出生|住址|公民身份号码|$)/
    )
    if (matched) {
      name = cleanName(matched[1])
    }
  }

  if (!name) {
    // 兼容「姓名」单独一行、下一行才是名字的排版
    const nameIndex = lines.findIndex((line) => /^姓名$/.test(line.replace(/\s/g, '')))
    if (nameIndex >= 0) {
      const next = lines[nameIndex + 1] || ''
      const candidate = cleanName(next.replace(/^(性别|民族|出生|住址).*/, ''))
      if (isPlausibleName(candidate)) {
        name = candidate
      }
    }
  }

  if (name && !isPlausibleName(name)) {
    name = ''
  }

  // 身份证号必须通过校验位，避免把 OCR 误读的数字填进去
  let idCardNo = findIdCard(lines, pairs)
  if (!idCardNo || !isValidIdCard(idCardNo)) {
    const candidates = joined.match(/[1-9]\d{16}[\dXx]/g) || []
    idCardNo = candidates.find((value) => isValidIdCard(value)) || ''
  }

  return {
    name: name || '',
    idCardNo: idCardNo || ''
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
    reasonLoadFailed: false,
    entryTime: '',
    entryTimestamp: 0,
    idCardRecognized: false,
    isRecognizing: false,
    captureTitle: '点击拍摄身份证',
    captureHint: '请将身份证正面完整放入取景框',
    isSubmitting: false,
    formError: ''
  },

  onLoad() {
    console.log('[entry] onLoad')
    this.syncEntryTime()
  },

  onShow() {
    console.log('[entry] onShow')
    if (!this.data.entryTime) {
      this.syncEntryTime()
    }
    this.loadReasons()
  },

  loadReasons() {
    console.log('[entry] loadReasons start')
    fetchEntryReasons()
      .then((items) => {
        console.log('[entry] loadReasons result=' + (items ? items.length : 0))
        if (!items || !items.length) {
          this.setData({
            reasons: [],
            reasonIndex: 0,
            selectedReasonId: null,
            selectedReasonLabel: '',
            reasonLoadFailed: true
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
          selectedReasonLabel: selected ? selected.name : '',
          reasonLoadFailed: false
        })
      })
      .catch((error) => {
        console.warn('[entry] loadReasons failed', error && error.message)
        this.setData({ reasonLoadFailed: true })
      })
  },

  syncEntryTime() {
    const now = new Date()
    this.setData({
      entryTime: formatTime(now),
      entryTimestamp: now.getTime()
    })
  },

  recognizeIdCardLocally(filePath) {
    return new Promise((resolve, reject) => {
      let completed = false
      let watchdog = null
      let sessionRef = null

      const complete = (texts, error) => {
        if (completed) {
          return
        }
        completed = true
        if (watchdog) {
          clearTimeout(watchdog)
        }
        console.log(
          '[entry] ocr finishing lines=' + (texts ? texts.length : 0) +
          (error ? ' error=' + error.message : '')
        )
        // 先给页面结果，再异步销毁会话；部分安卓机型 destroy 会阻塞 JS 线程
        if (error) {
          reject(error)
        } else {
          resolve(texts)
        }
        const session = sessionRef
        sessionRef = null
        if (session) {
          setTimeout(() => {
            try {
              session.destroy()
            } catch (destroyError) {
              // 忽略销毁异常
            }
          }, 0)
        }
      }

      watchdog = setTimeout(() => complete(null, new Error('识别超时，请手动填写')), 8000)

      if (!canUseLocalOcr()) {
        complete(null, new Error('当前微信版本不支持本地识别，请手动填写'))
        return
      }

      wx.getImageInfo({
        src: filePath,
        success: (info) => {
          const maxSide = 1024
          const scale = Math.min(1, maxSide / Math.max(info.width, info.height))
          const width = Math.max(1, Math.round(info.width * scale))
          const height = Math.max(1, Math.round(info.height * scale))
          console.log('[entry] ocr image ' + width + 'x' + height)

          const handleCanvas = (canvas) => {
            if (completed) {
              return
            }
            try {
              canvas.width = width
              canvas.height = height
              const context = canvas.getContext('2d')
              const image = canvas.createImage()
              console.log('[entry] ocr canvas ready')

              image.onload = () => {
                if (completed) {
                  return
                }
                console.log('[entry] ocr image loaded')
                try {
                  context.drawImage(image, 0, 0, width, height)
                  const frame = context.getImageData(0, 0, width, height)
                  const session = wx.createVKSession({
                    track: { OCR: { mode: 2 } },
                    version: 'v1'
                  })
                  sessionRef = session

                  let debounceTimer = null
                  const collected = []
                  const finish = (texts, error) => {
                    if (debounceTimer) {
                      clearTimeout(debounceTimer)
                    }
                    complete(texts, error)
                  }

                  session.on('updateAnchors', (anchors) => {
                    const texts = (anchors || [])
                      .map((anchor) => anchor && anchor.text)
                      .filter(Boolean)
                    if (!texts.length) {
                      return
                    }
                    console.log('[entry] ocr anchors=' + texts.length)

                    texts.forEach((text) => {
                      const line = String(text).trim()
                      if (line && collected.indexOf(line) === -1) {
                        collected.push(line)
                      }
                    })
                    console.log('[entry] ocr collected=' + collected.length)
                    console.log('[entry] ocr text=' + collected.join(' | ').replace(/[0-9]/g, '*'))

                    if (ID_CARD_18_PATTERN.test(collected.join(' '))) {
                      finish(collected)
                      return
                    }

                    if (debounceTimer) {
                      clearTimeout(debounceTimer)
                    }
                    debounceTimer = setTimeout(() => finish(collected), 900)
                  })

                  session.start((errno) => {
                    console.log('[entry] ocr session start errno=' + errno)
                    if (errno) {
                      finish(null, new Error('当前设备不支持本地识别，请手动填写'))
                      return
                    }
                    try {
                      session.runOCR({
                        frameBuffer: frame.data.buffer,
                        width,
                        height
                      })
                      console.log('[entry] ocr runOCR called')
                    } catch (runError) {
                      finish(null, new Error('本地识别调用失败，请手动填写'))
                    }
                  })
                } catch (drawError) {
                  complete(null, new Error('图片处理失败，请手动填写'))
                }
              }

              image.onerror = () => complete(null, new Error('图片加载失败，请手动填写'))
              image.src = filePath
            } catch (canvasError) {
              complete(null, new Error('识别组件初始化失败，请手动填写'))
            }
          }

          // 优先用离屏画布，避免隐藏 canvas 节点在部分机型上不触发 onload
          if (wx.createOffscreenCanvas) {
            try {
              const canvas = wx.createOffscreenCanvas({ type: '2d', width, height })
              handleCanvas(canvas)
              return
            } catch (offscreenError) {
              console.warn('[entry] offscreen canvas failed, fallback to node')
            }
          }

          wx.createSelectorQuery()
            .in(this)
            .select('#ocr-canvas')
            .fields({ node: true })
            .exec((result) => {
              const canvas = result && result[0] && result[0].node
              if (!canvas) {
                complete(null, new Error('识别组件初始化失败，请手动填写'))
                return
              }
              handleCanvas(canvas)
            })
        },
        fail: () => complete(null, new Error('读取图片失败，请手动填写'))
      })
    })
  },
  discardIdCardImage() {
    const localImage = this.idCardTempPath
    this.idCardTempPath = ''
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
  },

  onCaptureIdCard() {
    console.log('[entry] capture tapped')
    if (this.data.isRecognizing) {
      return
    }

    chooseIdCardImage()
      .then((filePath) => {
        console.log('[entry] image picked')
        const now = new Date()
        // 照片只用于本机识别，不在页面上展示
        this.idCardTempPath = filePath
        this.setData({
          idCardRecognized: false,
          isRecognizing: true,
          entryTime: formatTime(now),
          entryTimestamp: now.getTime(),
          captureTitle: '正在识别身份证',
          captureHint: '正在识别，最多 8 秒',
          formError: ''
        })
        return this.recognizeIdCardLocally(filePath).then((texts) => parseLocalOcrTexts(texts))
      })
      .then((result) => {
        const cardInfo = result || { name: '', idCardNo: '' }
        console.log(
          '[entry] parsed nameLen=' + (cardInfo.name ? cardInfo.name.length : 0) +
          ' idLen=' + (cardInfo.idCardNo ? cardInfo.idCardNo.length : 0)
        )
        const hasName = Boolean(cardInfo.name)
        const hasIdCard = Boolean(cardInfo.idCardNo)
        const recognized = hasName && hasIdCard
        let captureTitle = '未识别到身份证信息'
        let captureHint = '照片已丢弃，请手动填写下方身份信息'
        if (recognized) {
          captureTitle = '身份证已识别'
          captureHint = '照片已丢弃，仅保留姓名和身份证号'
        } else if (hasIdCard) {
          captureTitle = '已识别身份证号'
          captureHint = '未识别到姓名，请手动补充'
        } else if (hasName) {
          captureTitle = '已识别姓名'
          captureHint = '未识别到身份证号，请手动补充'
        }
        const updates = {
          isRecognizing: false,
          idCardRecognized: recognized,
          captureTitle,
          captureHint
        }

        // 识别结束（成功或失败）都立即丢弃照片
        this.discardIdCardImage()

        if (cardInfo.name) {
          updates['form.name'] = cardInfo.name
        }
        if (cardInfo.idCardNo) {
          updates['form.idCardNo'] = cardInfo.idCardNo
        }

        this.setData(updates)
        wx.showToast({
          title: recognized
            ? '身份证识别成功'
            : hasIdCard
              ? '请手动补充姓名'
              : hasName
                ? '请手动补充身份证号'
                : '请手动填写身份信息',
          icon: recognized ? 'success' : 'none'
        })
      })
      .catch((error) => {
        console.warn('[entry] capture failed: ' + (error && error.message))
        this.discardIdCardImage()
        this.setData({
          isRecognizing: false,
          captureTitle: '点击重新拍摄身份证',
          captureHint: '照片已丢弃，请手动填写下方信息'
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
    console.log('[entry] submit tapped')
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
        const name = payload.name || ''
        const isMock = Boolean(result && result.mock)
        this.resetForm()
        wx.showModal({
          title: isMock ? '已保存到本机' : '提交成功',
          content: name ? name + '，入场登记已提交成功' : '入场登记已提交成功',
          showCancel: false,
          confirmText: '知道了',
          confirmColor: '#0f766e'
        })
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
    this.idCardTempPath = ''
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
      idCardRecognized: false,
      isRecognizing: false,
      captureTitle: '点击拍摄身份证',
      captureHint: '请将身份证正面完整放入取景框',
      formError: ''
    })
  }
})