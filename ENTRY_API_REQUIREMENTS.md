# 入场登记 API 接口要求

前端接口配置位置：

`client/config/api.js` 中的 `ID_CARD_OCR_URL` 和 `ENTRY_SUBMIT_URL`

在接口地址配置前，前端允许手动填写身份信息；提交时会把记录临时保存到微信本机存储，仅用于页面联调，不代表后端已经收到数据。

## 身份证 OCR 识别（备用接口）

> 小程序现已改用微信 VisionKit 端侧 OCR，照片不上传；本节接口保留给其他端或后续备用。

`POST /api/ocr/id-card`

请求格式：`multipart/form-data`

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `file` | file | 是 | 身份证正面图片 |
| `source` | string | 是 | 固定为 `wechat-mini-program` |

成功响应示例：

```json
{
  "code": 0,
  "message": "识别成功",
  "data": {
    "name": "张三",
    "idCardNo": "110101199001011234"
  }
}
```

后端需要完成图片 OCR、姓名与身份证号提取；前端不直接保存任何 OCR 服务密钥。

## 提交入场登记

`POST /api/entries`

请求头：

```http
Content-Type: application/json
```

请求体：

```json
{
  "name": "张三",
  "idCardNo": "110101199001011234",
  "reasonId": 1,
  "reasonName": "应急局考试",
  "entryTime": "2026-12-03 20:30:00",
  "entryTimestamp": 1764765000000,
  "entryTimeIso": "2026-12-03T12:30:00.000Z",
  "source": "wechat-mini-program"
}
```

字段说明：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `name` | string | 是 | 姓名，已去除首尾空格 |
| `idCardNo` | string | 是 | 15 位或 18 位身份证号，18 位时末位 X 为大写 |
| `reasonId` | number | 是 | 入场事由 ID，必须是启用中的事由 |
| `reasonName` | string | 否 | 事由名称，兼容字段；传了 `reasonId` 时以服务端查询结果为准 |
| `entryTime` | string | 是 | 按 `Asia/Shanghai` 显示的入场时间 |
| `entryTimestamp` | number | 是 | 入场时间的毫秒时间戳 |
| `entryTimeIso` | string | 是 | ISO 8601 时间 |
| `source` | string | 是 | 固定为 `wechat-mini-program` |

成功响应示例：

```json
{
  "code": 0,
  "message": "登记成功",
  "data": {
    "entryId": "E202612030001"
  }
}
```

失败响应示例：

```json
{
  "code": 40001,
  "message": "身份证号格式不正确",
  "data": null
}
```

接口要求：

1. HTTP 状态码使用 `200` 或 `201`。
2. 业务成功时返回 `code: 0`、`code: 200` 或 `success: true`。
3. 业务失败时返回非成功业务码和可直接展示给用户的 `message`。
4. 服务端必须再次校验姓名、身份证号、入场事由和入场时间，不能只依赖前端校验。
5. 身份证号属于敏感个人信息，日志中不得记录完整号码，传输必须使用 HTTPS。

## 入场事由同步（已实现）

小程序进入登记页时拉取启用中的入场事由，渲染为选择器；提交时把选中的事由一起带上。

`GET /api/entry-reasons`

成功响应：

```json
{
  "code": 0,
  "message": "查询成功",
  "data": [
    { "id": 1, "name": "应急局考试", "description": "应急管理局组织的考试入场", "sortOrder": 10 }
  ]
}
```

提交入场登记时新增可选字段：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `reasonId` | number | 否 | 入场事由 ID，必须是启用中的事由 |
| `reasonName` | string | 否 | 兼容字段；未传 `reasonId` 时可直接传名称 |

配置位置：`client/config/api.js` 的 `ENTRY_REASONS_URL`。