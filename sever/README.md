# 入场登记后端（entry-server）

Spring Boot 3 + MySQL 8 实现微信小程序入场登记与管理后台所需的全部业务接口：
管理员登录鉴权、入场记录查询/删除、可选身份证 OCR 接口、以及**入场事由**字典的管理与小程序同步。

## 技术栈

| 组件 | 版本/说明 |
| --- | --- |
| JDK | 17 |
| Spring Boot | 3.3.5（Web / Validation / Data JPA） |
| 数据库 | MySQL 8.0（生产），H2（本地 demo / 测试） |
| 鉴权 | 自签 JWT（HS256，2 小时有效） |
| 密码 | PBKDF2-HMAC-SHA256，210000 次迭代，随机盐 |
| 身份证号 | AES-256-GCM 密文存储 + HMAC-SHA256 盲索引检索 |

## 目录结构

```
sever/
├─ pom.xml
├─ README.md
└─ src/
   ├─ main/java/com/shine902/entry/
   │  ├─ common/      统一响应、异常、限流
   │  ├─ config/      配置属性、CORS、拦截器注册、启动初始化
   │  ├─ crypto/      AES-GCM 字段加密、盲索引
   │  ├─ domain/      JPA 实体
   │  ├─ dto/         请求/响应模型
   │  ├─ repository/  Spring Data JPA
   │  ├─ security/    JWT、密码哈希、登录上下文
   │  ├─ service/     业务逻辑（含 OCR 客户端）
   │  ├─ support/     身份证校验、时间工具
   │  └─ web/         REST 控制器
   ├─ main/resources/
   │  ├─ application.yml
   │  ├─ application-demo.yml    # 无 MySQL 时的本地体验配置
   │  └─ schema-mysql.sql        # 幂等建表脚本
   └─ test/           集成测试（H2）
```

## 快速开始（MySQL）

### 1. 建库

```sql
CREATE DATABASE login_system DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER 'entry'@'localhost' IDENTIFIED BY '替换成强密码';
GRANT ALL PRIVILEGES ON login_system.* TO 'entry'@'localhost';
FLUSH PRIVILEGES;
```

应用启动时会执行 `schema-mysql.sql`（全部为 `CREATE TABLE IF NOT EXISTS`，可重复执行），
并在首次启动时创建管理员、写入 3 条默认入场事由（应急局考试、外来宾客、施工后勤人员）。

### 2. 生成密钥

生产环境**必须**显式配置，否则会使用内置开发密钥（日志会告警）：

```powershell
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)   # APP_CRYPTO_KEY
```

建议分别生成 `APP_CRYPTO_KEY`（身份证加密）、`APP_CRYPTO_INDEX_KEY`（检索盲索引）、
`APP_JWT_SECRET`（登录令牌）三把密钥。**加密密钥一旦更换，历史身份证号将无法解密。**

### 3. 启动

```powershell
cd sever
$env:DB_URL='jdbc:mysql://127.0.0.1:3306/login_system?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false'
$env:DB_USERNAME='entry'
$env:DB_PASSWORD='你的密码'
$env:APP_CRYPTO_KEY='第 2 步生成'
$env:APP_CRYPTO_INDEX_KEY='第 2 步生成'
$env:APP_JWT_SECRET='第 2 步生成'
$env:ADMIN_INIT_PASSWORD='管理员初始密码'

mvn spring-boot:run
# 或：java -jar target/entry-server-1.0.0.jar
```

启动后默认监听 `http://localhost:8080`。

也可以把环境变量写进本机 `.env.local.ps1`（已被 `.gitignore` 忽略），之后一条命令启动：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/start.ps1
```

### 4. 不装 MySQL 也能先跑通

```powershell
java -jar target/entry-server-1.0.0.jar --spring.profiles.active=demo
```

demo 模式使用 H2 文件库（`./data/demo`），OCR 为模拟实现，首次启动会打印随机管理员密码。

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | 8080 | 服务端口 |
| `DB_URL` | 本机 login_system | JDBC 地址 |
| `DB_USERNAME` / `DB_PASSWORD` | root / 空 | 数据库账号 |
| `APP_CRYPTO_KEY` | 必填（demo 模式有示例值） | 身份证 AES 密钥（Base64 或 ≥16 位口令），缺失拒绝启动 |
| `APP_CRYPTO_INDEX_KEY` | 由加密密钥派生 | 盲索引密钥（生产建议单独配置） |
| `APP_JWT_SECRET` | 必填（demo 模式有示例值） | 登录令牌签名密钥（≥16 位），缺失拒绝启动 |
| `APP_TOKEN_TTL` | 2h | 令牌有效期 |
| `APP_CORS_ORIGINS` | localhost:5173 等 | 允许跨域的管理端地址，逗号分隔 |
| `APP_TRUSTED_PROXIES` | `127.0.0.1,::1` | 可信反向代理 IP 或 CIDR（逗号分隔），仅信任其转发的 `X-Forwarded-For` / `X-Real-IP` |
| `ADMIN_INIT_USERNAME` / `ADMIN_INIT_PASSWORD` | admin / 随机并打印 | 首次启动创建的管理员 |
| `OCR_PROVIDER` | none | `none` / `mock` / `local` |
| `OCR_LOCAL_ENDPOINT` | `http://127.0.0.1:8090/ocr/id-card` | 本地 Python OCR Sidecar 地址 |
| `OCR_LOCAL_CONNECT_TIMEOUT` / `OCR_LOCAL_READ_TIMEOUT` | `3s` / `10s` | OCR Sidecar 超时时间 |
| `OCR_LOCAL_MAX_CONCURRENCY` | `3` | OCR 最大并发推理数 |

## 接口一览

统一响应：`{ "code": 0, "message": "成功", "data": ... }`，业务失败返回可直接展示的中文 `message`。

### 公开接口（小程序）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/entries` | 提交入场登记，返回 `entryId` |
| GET | `/api/entry-reasons` | 拉取已启用的入场事由（同步到小程序） |
| POST | `/api/ocr/id-card` | 身份证 OCR（备用接口；小程序已改用端侧识别，默认不调用） |
| GET | `/` | 服务信息页（浏览器直接打开 8080 时可见） |
| GET | `/api/health` | 健康检查，返回数据库连通状态 |

提交登记示例：

```json
{
  "name": "张三",
  "idCardNo": "11010519491231002X",
  "reasonId": 1,
  "entryTime": "2026-12-04 10:05:00",
  "source": "wechat-mini-program"
}
```

`reasonId` 必填；也兼容直接传 `reasonName`。服务端会校验身份证校验位、日期合法性、入场事由，
并对姓名/身份证号/时间做二次校验。

### 管理接口（需要 `Authorization: Bearer <token>`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/admin/login` | 登录，返回 token 与管理员信息 |
| POST | `/api/admin/logout` | 退出登录，递增 `token_version` 使当前令牌立即作废 |
| POST | `/api/admin/change-password` | 修改密码（需校验旧密码与强度），旧令牌立即作废 |
| GET | `/api/admin/entries` | 分页查询（默认返回脱敏身份证号，`pageSize` 上限 100） |
| GET | `/api/admin/entries/{entryId}/id-card` | 按需解密查看单条明文身份证号（写入 `ENTRY_VIEW_ID_CARD` 审计） |
| GET | `/api/admin/entries/export` | 分页导出接口（返回完整明文，单批上限 1000，总上限可配，写入 `ENTRY_EXPORT` 审计） |
| DELETE | `/api/admin/entries/{entryId}` | 软删除记录（保留操作日志） |
| GET | `/api/admin/reasons` | 全部入场事由（含已停用） |
| POST | `/api/admin/reasons` | 新增事由 `{ name, description, sortOrder }` |
| PUT | `/api/admin/reasons/{id}` | 修改事由或启用/停用 |
| DELETE | `/api/admin/reasons/{id}` | 停用事由（不物理删除，历史记录仍保留事由快照） |

## 数据与安全设计

1. **身份证照片不落库**：小程序压缩拍照后上传自有后端，服务端及同机 `ocr-service` 仅在内存中读取字节流，
   不写数据库、不写磁盘、不记日志；登记记录里只有识别出的姓名和身份证号，没有图片字段。
   小程序在识别结束后会立即删除本机临时文件。
2. **身份信息加密**：身份证号用 AES-256-GCM 加密后写入 `entry_record.id_card_cipher`，
   每条记录独立随机 IV，密文带认证标签，篡改会解密失败。
3. **检索能力**：密文无法 LIKE，因此同时保存：
   - `id_card_hash`：HMAC-SHA256 盲索引，支持完整身份证号精确检索；
   - `id_card_suffix`：后 4 位，支持按尾号搜索；
   - 姓名仍支持模糊搜索。管理后台的"姓名/身份证号"搜索框会自动识别输入类型。
4. **敏感信息脱敏**：列表接口默认仅下发脱敏值（`id_card_mask`），管理员点击显示时调用单条解密接口并记审计；
   专用导出接口提供完整明文并记录导出审计；日志与审计表均不写完整身份证号明文。
5. **密码安全**：PBKDF2-HMAC-SHA256 加盐哈希；连续 5 次失败锁定 15 分钟；登录接口按 IP 限流。
6. **审计**：登录成功/失败、删除记录、事由增改停用全部写入 `admin_audit_log`。
7. **软删除**：删除入场记录只置 `deleted = true`，保留 `deleted_at`、`deleted_by`。

## 与小程序同步入场事由

1. 管理后台新增/停用事由 → 写入 `entry_reason` 表；
2. 小程序每次进入登记页调用 `GET /api/entry-reasons`，拿到启用中的事由列表渲染选择器；
3. 提交登记时带上 `reasonId`，服务端写入 `reason_id` 与当次的事由名称快照 `reason_name`；
4. 事由被停用后，历史记录仍显示当时的名称，新登记不再出现在选项里。

小程序端配置：`client/config/api.js` 中的 `ENTRY_REASONS_URL` 填 `http://localhost:8080/api/entry-reasons`
（真机调试需 HTTPS 并加入微信后台 request 合法域名）。

## 测试

```powershell
mvn test
```

覆盖：身份证校验位/生日校验、AES-GCM 加解密与篡改检测、盲索引稳定性、
登录鉴权、无 token 拒绝、非法身份证拒绝、OCR 模拟、事由新增/同步/重复校验、记录查询/搜索/删除。

## 压力测试

仓库自带一个无依赖的 Node 压测脚本（默认打本机 8080，写入时每个请求用独立 X-Forwarded-For 模拟不同客户端）：

```powershell
node scripts/loadtest.js write 100 10   # 100 并发写 10 秒
node scripts/loadtest.js read 100 10    # 100 并发查询管理端列表
```

本机（同机 MySQL 8 / 连接池 20）实测参考：写入 100 并发约 1000 rps、200 并发约 1160 rps，
管理端列表查询 200 并发约 1500 rps，均 0 失败。压测产生的数据 `source=load-test`，可直接按此条件清理。

单号采用分段发号（一次从数据库领 100 个号缓存到内存），把行锁竞争从「每条一次」降到「每 100 条一次」。
注意：手动把 `entry_id_sequence` 重置回较小值后，必须重启服务，否则内存里的旧号段会与重置后的号段重叠。

## 部署注意

- 必须启用 HTTPS（小程序与身份证信息传输要求），建议由 Nginx 终止 TLS 后反代到 8080；若代理不在本机，通过 `APP_TRUSTED_PROXIES` 配置代理 IP 或网段（留空则忽略所有转发头）。
- `APP_CRYPTO_KEY` 等密钥通过环境变量或密钥管理服务注入，不要写进仓库。
- 管理端上线前把 `APP_CORS_ORIGINS` 收窄到真实域名。