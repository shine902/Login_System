# 管理后台 API 接口要求

前端接口配置位置：

`admin-web/.env.production` 中的 `VITE_ADMIN_API_BASE_URL`

开发环境使用 `VITE_DEMO_MODE=true` 展示本地模拟数据。正式环境必须配置为：

```env
VITE_DEMO_MODE=false
VITE_ADMIN_API_BASE_URL=https://api.example.com
```

管理员密码只在登录请求中发送给后端，前端不保存密码，也不在前端写死账号或密码。登录成功后，后端返回访问令牌，前端在本次会话中使用：

```http
Authorization: Bearer <token>
```

## 管理员登录

`POST /api/admin/login`

请求体：

```json
{
  "username": "admin",
  "password": "前端输入的管理员密码"
}
```

成功响应：

```json
{
  "code": 0,
  "message": "登录成功",
  "data": {
    "token": "后端签发的访问令牌",
    "admin": {
      "username": "admin",
      "name": "管理员"
    }
  }
}
```

失败响应：

```json
{
  "code": 40101,
  "message": "账号或密码错误",
  "data": null
}
```

后端要求：

1. 密码必须由后端数据库保存安全哈希，不得明文保存。
2. 登录成功后的令牌必须设置有效期。
3. 涉及管理员权限的接口必须校验令牌。
4. 连续登录失败应增加限流或锁定策略。

## 退出登录与修改密码

- `POST /api/admin/logout`：递增管理员 `token_version` 并记录 `LOGOUT` 审计日志，当前令牌立即失效。
- `POST /api/admin/change-password`：请求体 `{ currentPassword, newPassword }`（新密码需 8–72 位且同时包含字母与数字，不能与当前密码相同），修改成功后递增 `token_version` 使旧令牌立即失效，并写入 `PASSWORD_CHANGE` 审计日志。

## 查询入场记录

`GET /api/admin/entries`

查询参数：

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `page` | number | 是 | 页码，从 1 开始 |
| `pageSize` | number | 是 | 每页数量（上限 `100`） |
| `search` | string | 否 | 按姓名模糊搜索，或完整身份证号 / 4 位尾号（支持末位 `X`）精确搜索 |
| `dateFrom` | string | 否 | 开始日期，格式 `YYYY-MM-DD` |
| `dateTo` | string | 否 | 结束日期，格式 `YYYY-MM-DD` |

成功响应：

```json
{
  "code": 0,
  "message": "查询成功",
  "data": {
    "items": [
      {
        "entryId": "E202612030001",
        "name": "张三",
        "idCardNo": "110***********1234",
        "reasonId": 1,
        "reasonName": "应急局考试",
        "entryTime": "2026-12-03 20:30:00",
        "entryTimestamp": 1764765000000,
        "entryTimeIso": "2026-12-03T12:30:00.000Z",
        "source": "微信小程序",
        "createdAt": "2026-12-03T12:30:01.000Z"
      }
    ],
    "total": 1,
    "page": 1,
    "pageSize": 10,
    "summary": {
      "total": 1,
      "today": 1,
      "thisWeek": 1
    }
  }
}
```

说明：

- `items` 按入场时间倒序返回，其中 `idCardNo` 默认返回服务端脱敏值（`id_card_mask`）。
- `summary` 统计全部历史记录，不受分页影响。
- 身份证号属于敏感个人信息，日志中不得输出完整号码，接口必须使用 HTTPS。

## 按需查看单条明文身份证号

`GET /api/admin/entries/:entryId/id-card`

成功响应：

```json
{
  "code": 0,
  "message": "查询成功",
  "data": {
    "entryId": "E202612030001",
    "idCardNo": "110101199001011234"
  }
}
```

- 管理员点击“显示”时按需调用，服务端实时解密并写入 `ENTRY_VIEW_ID_CARD` 审计日志（不记录明文本身）。

## 分页导出入场记录

`GET /api/admin/entries/export`

- 查询参数与列表一致，单批 `pageSize` 上限为 `1000`，返回完整明文身份证号供浏览器生成单 Sheet Excel；
- 第 1 页请求时写入 `ENTRY_EXPORT` 审计日志（记录导出条数与脱敏筛选条件）；
- 若匹配总条数超过服务端 `APP_ENTRY_MAX_EXPORT_ROWS`（默认 `50000`），返回 `400`（`code: 40007`）提示缩小日期范围分批导出。

## 删除入场记录

`DELETE /api/admin/entries/:entryId`

成功响应：

```json
{
  "code": 0,
  "message": "删除成功",
  "data": {
    "entryId": "E202612030001"
  }
}
```

后端要求：

1. 删除前校验管理员权限。
2. 建议采用软删除并保留操作日志。
3. 删除接口必须防止重复删除或越权删除。

## 通用响应规则

1. 成功响应使用 HTTP `200` 或 `201`，并返回 `code: 0`、`code: 200` 或 `success: true`。
2. 登录失效返回 HTTP `401`，前端会自动退出登录。
3. 业务失败返回可直接展示给用户的 `message`。
4. 所有管理接口必须校验 `Authorization: Bearer <token>`。

## 入场事由管理（已实现）

入场事由单独存放在 `entry_reason` 表，管理端新增/停用后会同步到小程序。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/admin/reasons` | 查询全部事由（含已停用） |
| `POST` | `/api/admin/reasons` | 新增事由，请求体 `{ name, description, sortOrder }` |
| `PUT` | `/api/admin/reasons/:id` | 修改名称/说明/排序，或通过 `enabled` 启用、停用 |
| `DELETE` | `/api/admin/reasons/:id` | 停用事由（软下架，历史记录保留事由快照） |

入场记录接口的 `items` 中新增 `reasonId`、`reasonName` 两个字段，用于列表与详情展示。
