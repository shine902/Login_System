const { formatTime } = require('../../utils/util')
const { cleanIdCard, isValidIdCard, sanitizeName, validateEntryForm } = require('../../utils/validator')
const { submitEntry, fetchEntryReasons, recognizeIdCard } = require('../../api/entry')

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

function compressIdCardImage(filePath) {
  if (typeof wx.compressImage !== 'function') {
    return Promise.resolve(filePath)
  }
  return new Promise((resolve) => {
    wx.compressImage({
      src: filePath,
      quality: 75,
      compressedWidth: 1280,
      success(res) {
        resolve((res && res.tempFilePath) || filePath)
      },
      fail() {
        resolve(filePath)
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
    this.tempImagePaths = []
    this.syncEntryTime()
  },

  onShow() {
    if (!this.data.isRecognizing && !this.data.isSubmitting) {
      this.syncEntryTime()
    }
    this.loadReasons()
  },

  onUnload() {
    this.discardIdCardImages()
  },

  loadReasons() {
    fetchEntryReasons()
      .then((items) => {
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

  discardIdCardImages() {
    const paths = Array.isArray(this.tempImagePaths) ? this.tempImagePaths : []
    this.tempImagePaths = []
    const fs = wx.getFileSystemManager ? wx.getFileSystemManager() : null
    if (!fs) {
      return
    }
    paths.forEach((filePath) => {
      if (!filePath) {
        return
      }
      try {
        fs.unlink({
          filePath,
          success() {},
          fail() {}
        })
      } catch (error) {
        // 临时文件由微信管理，删除失败不影响登记
      }
    })
  },

  onCaptureIdCard() {
    if (this.data.isRecognizing) {
      return
    }

    chooseIdCardImage()
      .then((filePath) => {
        const now = new Date()
        this.tempImagePaths = [filePath]
        this.setData({
          idCardRecognized: false,
          isRecognizing: true,
          entryTime: formatTime(now),
          entryTimestamp: now.getTime(),
          captureTitle: '正在识别身份证',
          captureHint: '正在识别，照片不留存',
          formError: ''
        })
        return compressIdCardImage(filePath).then((uploadPath) => {
          if (uploadPath && uploadPath !== filePath) {
            this.tempImagePaths.push(uploadPath)
          }
          return recognizeIdCard(uploadPath)
        })
      })
      .then((result) => {
        const cardInfo = result || { name: '', idCardNo: '' }
        const name = sanitizeName(cardInfo.name)
        const idCardNo = cleanIdCard(cardInfo.idCardNo)
        const hasName = Boolean(name)
        const hasIdCard = Boolean(idCardNo) && isValidIdCard(idCardNo)
        const recognized = hasName && hasIdCard

        let captureTitle = '未识别到身份证信息'
        let captureHint = '照片已丢弃，请手动填写下方身份信息'
        if (recognized) {
          captureTitle = '身份证已识别'
          captureHint = '照片已丢弃，请核对姓名和身份证号'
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
        if (hasName) {
          updates['form.name'] = name
        }
        if (hasIdCard) {
          updates['form.idCardNo'] = idCardNo
        }

        // 识别结束立即删除本机临时照片
        this.discardIdCardImages()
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
        const message = (error && error.message) || ''
        this.discardIdCardImages()
        if (message.indexOf('cancel') !== -1) {
          this.setData({ isRecognizing: false })
          return
        }
        console.warn('[entry] capture failed:', message)
        this.setData({
          isRecognizing: false,
          captureTitle: '点击重新拍摄身份证',
          captureHint: '照片已丢弃，请手动填写下方信息'
        })
        wx.showToast({
          title: message || '识别失败，请手动填写',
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
    return validateEntryForm({
      name: this.data.form.name,
      idCardNo: this.data.form.idCardNo,
      reasonId: this.data.selectedReasonId,
      reasonName: this.data.selectedReasonLabel
    })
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
        const name = payload.name || ''
        const isMock = Boolean(result && result.mock)
        this.resetForm()
        wx.showModal({
          title: isMock ? '已保存到本机' : '提交成功',
          content: name ? `${name}，入场登记已提交成功` : '入场登记已提交成功',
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
    this.discardIdCardImages()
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
