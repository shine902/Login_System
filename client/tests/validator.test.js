const test = require('node:test')
const assert = require('node:assert/strict')

const {
  cleanIdCard,
  sanitizeName,
  isValidIdCard,
  validateEntryForm
} = require('../utils/validator')
const apiConfig = require('../config/api')

function makeValidId18(first17) {
  const weights = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
  const codes = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']
  let sum = 0
  for (let i = 0; i < 17; i += 1) {
    sum += Number(first17[i]) * weights[i]
  }
  return first17 + codes[sum % 11]
}

test('isValidIdCard accepts valid 18-digit (incl. X/x/spaces) and 15-digit ID cards', () => {
  assert.equal(isValidIdCard('11010519491231002X'), true)
  assert.equal(isValidIdCard(' 110105 19491231 002x '), true)
  assert.equal(isValidIdCard('110105491231002'), true)
  assert.equal(isValidIdCard(makeValidId18('11010520000229123')), true) // 闰年 2 月 29 日
})

test('isValidIdCard rejects wrong checksum, impossible dates, future dates and leading zero', () => {
  assert.equal(isValidIdCard('110105194912310021'), false) // 校验位错
  assert.equal(isValidIdCard(makeValidId18('11010519900229123')), false) // 平年 2 月 29 日
  assert.equal(isValidIdCard(makeValidId18('11010519490231002')), false) // 2 月 31 日
  assert.equal(isValidIdCard(makeValidId18('11010520990101123')), false) // 未来日期
  assert.equal(isValidIdCard(makeValidId18('11010518991231123')), false) // 早于 1900
  assert.equal(isValidIdCard(makeValidId18('01010519900101123')), false) // 地区码以 0 开头
  assert.equal(isValidIdCard('12345'), false)
})

test('validateEntryForm aligns with backend name, ID card and reasonId checks', () => {
  assert.equal(sanitizeName('  张三\r\n\t '), '张三')
  assert.equal(cleanIdCard('110105-19491231-002x'), '11010519491231002X')

  const ok = validateEntryForm({
    name: '  迪丽热巴·迪力木拉提\n',
    idCardNo: '11010519491231002x',
    reasonId: 1,
    reasonName: '应急局考试'
  })
  assert.equal(ok.message, undefined)
  assert.deepEqual(ok.value, {
    name: '迪丽热巴·迪力木拉提',
    idCardNo: '11010519491231002X',
    reasonId: 1,
    reasonName: '应急局考试'
  })

  assert.match(validateEntryForm({ name: '   ', idCardNo: '11010519491231002X', reasonId: 1 }).message, /姓名/)
  assert.match(validateEntryForm({ name: '一'.repeat(31), idCardNo: '11010519491231002X', reasonId: 1 }).message, /30/)
  assert.match(validateEntryForm({ name: '张三', idCardNo: '110105194912310021', reasonId: 1 }).message, /身份证/)
  assert.match(validateEntryForm({ name: '张三', idCardNo: '11010519491231002X', reasonId: null }).message, /事由/)
})

test('api config enforces HTTPS and disables local mock in trial/release environments', () => {
  const dev = apiConfig.buildConfig('develop', { develop: 'http://127.0.0.1:8080' })
  assert.equal(dev.ALLOW_LOCAL_MOCK, true)
  assert.equal(dev.CONFIG_ERROR, '')
  assert.equal(dev.ENTRY_SUBMIT_URL, 'http://127.0.0.1:8080/api/entries')

  // 正式版未配置地址时报错且严禁本地 Mock
  const releaseEmpty = apiConfig.buildConfig('release', { release: '' })
  assert.equal(releaseEmpty.ALLOW_LOCAL_MOCK, false)
  assert.equal(releaseEmpty.ENTRY_SUBMIT_URL, '')
  assert.match(releaseEmpty.CONFIG_ERROR, /尚未配置/)

  // 正式版/体验版误填 http:// 或局域网地址时直接拦截
  const releaseHttp = apiConfig.buildConfig('release', { release: 'http://10.160.227.235:8080' })
  assert.equal(releaseHttp.ALLOW_LOCAL_MOCK, false)
  assert.equal(releaseHttp.ENTRY_SUBMIT_URL, '')
  assert.match(releaseHttp.CONFIG_ERROR, /HTTPS/)

  // 正式版正确配置 HTTPS 域名时正常放行
  const releaseHttps = apiConfig.buildConfig('release', { release: 'https://entry.example.com/' })
  assert.equal(releaseHttps.ALLOW_LOCAL_MOCK, false)
  assert.equal(releaseHttps.CONFIG_ERROR, '')
  assert.equal(releaseHttps.ENTRY_SUBMIT_URL, 'https://entry.example.com/api/entries')
  assert.equal(releaseHttps.ID_CARD_OCR_URL, 'https://entry.example.com/api/ocr/id-card')
})
