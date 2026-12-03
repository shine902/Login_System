# 入场登记 API 接口要求

前端接口配置位置：

`client/config/api.js` 中的 `ID_CARD_OCR_URL` 和 `ENTRY_SUBMIT_URL`

在接口地址配置前，前端允许手动填写身份信息；提交时会把记录临时保存到微信本机存储，仅用于页面联调，不代表后端已经收到数据。

## 身份证 OCR 识别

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

后端需要完成图片 OCR、姓名与身份证号提取；前端不直接保存腾讯云等服务的密钥。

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
  "entryType": "guest",
  "entryTypeLabel": "外来宾客",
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
| `entryType` | string | 是 | 入场类型代码 |
| `entryTypeLabel` | string | 是 | 入场类型中文名称 |
| `entryTime` | string | 是 | 按 `Asia/Shanghai` 显示的入场时间 |
| `entryTimestamp` | number | 是 | 入场时间的毫秒时间戳 |
| `entryTimeIso` | string | 是 | ISO 8601 时间 |
| `source` | string | 是 | 固定为 `wechat-mini-program` |

入场类型代码：

| `entryType` | `entryTypeLabel` |
| --- | --- |
| `emergency_exam` | 应急考试 |
| `guest` | 外来宾客 |
| `construction_logistics` | 施工后勤人员 |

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
4. 服务端必须再次校验姓名、身份证号、入场类型和入场时间，不能只依赖前端校验。
5. 身份证号属于敏感个人信息，日志中不得记录完整号码，传输必须使用 HTTPS。
