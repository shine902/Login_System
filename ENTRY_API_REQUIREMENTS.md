# 入场登记 API 接口要求

前端接口配置位置：

`client/config/api.js` 中的 `ID_CARD_OCR_URL` 和 `ENTRY_SUBMIT_URL`

在接口地址配置前，前端允许手动填写身份信息；提交时会把记录临时保存到微信本机存储，仅用于页面联调，不代表后端已经收到数据。

## 身份证 OCR 识别

> 小程序拍摄身份证后压缩上传到后端，由同机部署的轻量 Python OCR Sidecar（RapidOCR / PP-OCRv4 ONNX）在内存中实时识别，照片不落盘、不入库。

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
| `reasonName` | string | 否 | 兼容字段，服务端忽略该值，一律以 `reasonId` 对应的数据库名称为准 |
| `entryTime` | string | 否 | 兼容字段，服务端忽略客户端时间，一律以服务端当前 `Asia/Shanghai` 时间为准 |
| `entryTimestamp` | number | 否 | 兼容字段，以服务端时间生成 |
| `entryTimeIso` | string | 否 | 兼容字段，以服务端时间生成 |
| `source` | string | 否 | 仅接受白名单值（`wechat-mini-program` / `web` / `h5` / `load-test`），其余归为 `wechat-mini-program` |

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
4. 服务端会再次校验姓名、身份证号与启用中的 `reasonId`；入场时间一律由服务端生成；同一身份证短时间内（默认 60 秒，可通过 `APP_ENTRY_DUPLICATE_WINDOW` 配置）重复提交将返回 `409`（`code: 40902`）。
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

提交入场登记时必填 `reasonId`（必须是启用中的入场事由 ID），服务端不再接受仅传 `reasonName` 绕过事由字典。

配置位置：`client/config/api.js` 的 `ENTRY_REASONS_URL`。