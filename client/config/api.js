module.exports = {
  // 本机联调地址；真机调试请改成电脑的局域网 IP（手机与电脑需同一 Wi-Fi），上线改成 HTTPS 域名
  // 例如：http://192.168.1.20:8080/api/entries
  // 身份证识别已改为微信 VisionKit 端侧识别，照片不上传，无需配置 OCR 接口
  ENTRY_SUBMIT_URL: 'http://10.160.227.235:8080/api/entries',
  ENTRY_REASONS_URL: 'http://10.160.227.235:8080/api/entry-reasons',
  REQUEST_TIMEOUT: 10000,
  // 仅当上面的接口地址为空时，才把登记记录保存到本机缓存
  ALLOW_LOCAL_MOCK: true,
  LOCAL_STORAGE_KEY: 'entry_registrations'
}