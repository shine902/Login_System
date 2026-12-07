const ID_CARD_WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
const ID_CARD_CHECK_CODES = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']

function cleanIdCard(value) {
  return String(value || '')
    .replace(/[^0-9Xx]/g, '')
    .toUpperCase()
}

function sanitizeName(value) {
  return String(value || '')
    .replace(/[\u0000-\u001F\u007F]/g, '')
    .trim()
}

function isValidCalendarDate(year, month, day, now = new Date()) {
  if (year < 1900 || month < 1 || month > 12 || day < 1 || day > 31) {
    return false
  }
  const date = new Date(year, month - 1, day)
  if (
    date.getFullYear() !== year ||
    date.getMonth() + 1 !== month ||
    date.getDate() !== day
  ) {
    return false
  }
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59, 999)
  return date.getTime() <= today.getTime()
}

/**
 * 中国大陆居民身份证号校验（GB 11643-1999）：
 * 与后端 IdCardValidator 保持一致——18 位校验严格生日 + 模 11 校验位，兼容 15 位旧版证件号。
 */
function isValidIdCard(raw, now = new Date()) {
  const value = cleanIdCard(raw)
  if (value.length === 15) {
    if (!/^[1-9]\d{14}$/.test(value)) {
      return false
    }
    const year = Number(`19${value.slice(6, 8)}`)
    const month = Number(value.slice(8, 10))
    const day = Number(value.slice(10, 12))
    return isValidCalendarDate(year, month, day, now)
  }

  if (value.length !== 18 || !/^[1-9]\d{16}[\dX]$/.test(value)) {
    return false
  }

  const year = Number(value.slice(6, 10))
  const month = Number(value.slice(10, 12))
  const day = Number(value.slice(12, 14))
  if (!isValidCalendarDate(year, month, day, now)) {
    return false
  }

  let sum = 0
  for (let i = 0; i < 17; i += 1) {
    sum += Number(value.charAt(i)) * ID_CARD_WEIGHTS[i]
  }
  return ID_CARD_CHECK_CODES[sum % 11] === value.charAt(17)
}

function validateEntryForm({ name: rawName, idCardNo: rawIdCard, reasonId, reasonName }) {
  const name = sanitizeName(rawName)
  const idCardNo = cleanIdCard(rawIdCard)

  if (!name) {
    return { message: '请输入姓名' }
  }
  if (name.length > 30) {
    return { message: '姓名长度不能超过 30 个字符' }
  }
  if (!isValidIdCard(idCardNo)) {
    return { message: '请输入有效的身份证号' }
  }
  if (!reasonId) {
    return { message: '请选择入场事由' }
  }

  return {
    value: {
      name,
      idCardNo,
      reasonId,
      reasonName: String(reasonName || '').trim()
    }
  }
}

module.exports = {
  cleanIdCard,
  sanitizeName,
  isValidCalendarDate,
  isValidIdCard,
  validateEntryForm
}
