# 入场登记系统（Login_System）

微信小程序现场登记 + 管理后台查询导出 + Spring Boot 后端的完整入场登记系统。

- 小程序：拍身份证自动识别姓名与证件号、选择入场事由、一键提交，**照片不落库**
- 管理后台：登录、搜索筛选、查看详情、删除记录、导出 Excel、维护入场事由
- 后端：Spring Boot 3 + MySQL 8，负责鉴权、加密存储、单号生成、审计与限流

## 功能概览

### 微信小程序

- 拍摄身份证 → 压缩后上传自有后端 OCR Sidecar（RapidOCR / PP-OCRv4 本地推理，照片仅在内存识别后立即丢弃，不落盘、不入库）
- 入场事由下拉选择（默认选中排序第一的启用事由）
- 自动带入入场时间，提交后写入后端数据库
- 接口未配置时降级为本地缓存，方便离线联调

### 管理后台

- 管理员账号密码登录（JWT，2 小时有效）
- 入场记录分页、姓名/证件号搜索、日期范围筛选
- 身份证号默认打码，点击可查看、可复制
- 删除记录（软删除，保留操作日志）
- 导出入场记录 Excel
- 入场事由管理：新增、改名、排序、启用/停用，实时同步小程序

### 后端

- 统一响应结构 { code, message, data }
- 身份证号 AES-256-GCM 加密存储，HMAC 盲索引支持精确检索
- 单号分段发号（E + 日期 + 序号），高并发下不重复
- 登录失败锁定、按 IP 限流、管理端操作审计
- 身份证识别接入同机轻量 Python OCR Sidecar（RapidOCR + ONNX Runtime），照片纯内存流转不落盘

## 系统架构

~~~mermaid
flowchart LR
  MP[微信小程序] -->|POST /api/ocr/id-card<br/>POST /api/entries| API[Spring Boot 后端]
  WEB[管理后台 React] -->|/api/admin/** Bearer Token| API
  API -->|JPA + HikariCP| DB[(MySQL 8)]
  API -->|本机 HTTP| OCR[Python OCR Sidecar<br/>RapidOCR ONNX]
~~~

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、Spring Data JPA、Hibernate 6、HikariCP |
| 数据库 | MySQL 8（本地可用 H2 demo 模式） |
| 鉴权 | 自签 JWT（HS256）、PBKDF2-HMAC-SHA256 密码哈希 |
| 管理后台 | React 19、Vite 6、lucide-react、write-excel-file |
| 小程序 | 微信原生小程序（WXML / WXSS / JS） |
| OCR | 同机 Python Sidecar（FastAPI + RapidOCR ONNX / PP-OCRv4，离线本地推理，照片不落盘） |

## 目录结构

~~~text
Login_System/
├─ admin-web/                 管理后台（React + Vite）
│  ├─ src/api/               接口封装
│  ├─ src/components/        页面与弹窗组件
│  └─ src/utils/             Excel 导出、格式化
├─ client/                    微信小程序
│  ├─ api/entry.js            登记、OCR 上传、事由同步
│  ├─ config/api.js           接口地址配置
│  └─ pages/index/            登记页
├─ ocr-service/               轻量 Python OCR Sidecar（FastAPI + RapidOCR ONNX）
│  ├─ app/                    HTTP 接口、图像预处理与身份证字段提取
│  ├─ tests/                  字段提取与接口单测
│  └─ Dockerfile              容器化部署配置
├─ sever/                     Spring Boot 后端
│  ├─ src/main/java/…         控制器、服务、加密、鉴权
│  ├─ src/main/resources/     application.yml、schema-mysql.sql
│  ├─ src/test/               集成测试与并发测试
│  └─ scripts/                启动脚本、压测脚本
├─ ADMIN_API_REQUIREMENTS.md  管理端接口约定
└─ ENTRY_API_REQUIREMENTS.md  小程序端接口约定
~~~

## 快速开始

### 1. 准备数据库

~~~sql
CREATE DATABASE login_system DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE USER 'entry_app'@'localhost' IDENTIFIED BY '换成强密码';
GRANT ALL PRIVILEGES ON login_system.* TO 'entry_app'@'localhost';
FLUSH PRIVILEGES;
~~~

表结构由后端启动时执行 sever/src/main/resources/schema-mysql.sql 自动创建（幂等，可重复执行）。

### 2. 启动后端

~~~powershell
cd sever

# 生成 AES 密钥（APP_CRYPTO_KEY 与 APP_CRYPTO_INDEX_KEY 各生成一次）
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)

$env:DB_URL='jdbc:mysql://127.0.0.1:3306/login_system?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false'
$env:DB_USERNAME='entry_app'
$env:DB_PASSWORD='你的数据库密码'
$env:APP_CRYPTO_KEY='第一步生成的密钥'
$env:APP_CRYPTO_INDEX_KEY='另一次生成的密钥'
$env:APP_JWT_SECRET='随机字符串'
$env:ADMIN_INIT_PASSWORD='管理员初始密码'
$env:OCR_PROVIDER='local'
$env:OCR_LOCAL_ENDPOINT='http://127.0.0.1:8090/ocr/id-card'

mvn spring-boot:run
~~~

### 2.5 启动本地 OCR Sidecar（可选，开启 OCR_PROVIDER=local 时需要）

~~~powershell
cd ocr-service
python -m venv .venv
.\.venv\Scripts\pip install -r requirements.txt
.\.venv\Scripts\python -m app.main
~~~

默认监听 http://127.0.0.1:8090，详见 ocr-service/README.md。

默认监听 http://localhost:8080。首次启动会创建管理员并写入三条默认入场事由（应急局考试、外来宾客、施工后勤人员）。

没有 MySQL 时可以直接体验：

~~~powershell
java -jar target/entry-server-1.0.0.jar --spring.profiles.active=demo
~~~

demo 模式使用 H2 文件库，管理员随机密码会打印在日志里。

### 3. 启动管理后台

~~~powershell
cd admin-web
npm install
# .env.development 中设置 VITE_DEMO_MODE=false
# VITE_ADMIN_API_BASE_URL=http://localhost:8080
npm run dev
~~~

访问 http://127.0.0.1:4173。

### 4. 配置小程序

编辑 client/config/api.js 中的 `ENV_BASE_URLS`（自动按微信 `envVersion` 区分环境）：

~~~js
const ENV_BASE_URLS = {
  develop: 'http://127.0.0.1:8080',
  trial: 'https://你的备案域名',
  release: 'https://你的备案域名'
}
~~~

- 开发者工具（`develop`）：详情 → 本地设置 → 勾选「不校验合法域名」
- 真机预览：把 `develop` 里的 `127.0.0.1` 换成电脑局域网 IP（手机与电脑同一 Wi-Fi）
- 体验版 / 正式版（`trial` / `release`）：强制要求 `https://` 域名且自动关闭本地 Mock，并在微信公众平台配置 `request` 与 `uploadFile` 合法域名

## 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| SERVER_PORT | 8080 | 服务端口 |
| DB_URL | 本机 login_system | JDBC 连接串 |
| DB_USERNAME / DB_PASSWORD | root / 空 | 数据库账号 |
| APP_CRYPTO_KEY | 必填（demo 模式有示例值） | 身份证 AES-256-GCM 密钥（至少 16 位），缺失拒绝启动 |
| APP_CRYPTO_INDEX_KEY | 由加密密钥派生 | 盲索引密钥（建议单独配置） |
| APP_JWT_SECRET | 必填（demo 模式有示例值） | 登录令牌签名密钥（至少 16 位），缺失拒绝启动 |
| APP_TOKEN_TTL | 2h | 令牌有效期 |
| APP_CORS_ORIGINS | localhost:5173 等 | 允许跨域的管理端地址 |
| APP_TRUSTED_PROXIES | 127.0.0.1,::1 | 可信反向代理 IP/CIDR（逗号分隔），仅信任其转发的 X-Forwarded-For / X-Real-IP |
| ADMIN_INIT_USERNAME / ADMIN_INIT_PASSWORD | admin / 随机并打印 | 首次启动创建的管理员 |
| OCR_PROVIDER | none | 后端 OCR 模式：none / mock / local |
| OCR_LOCAL_ENDPOINT | http://127.0.0.1:8090/ocr/id-card | OCR_PROVIDER=local 时的 Sidecar 接口地址 |
| OCR_LOCAL_CONNECT_TIMEOUT / OCR_LOCAL_READ_TIMEOUT | 3s / 10s | OCR Sidecar 连接与读取超时 |
| OCR_LOCAL_MAX_CONCURRENCY | 3 | OCR 并发推理上限 |

密钥只在服务端环境变量中保存，不要提交到仓库。加密密钥一旦更换，历史身份证号将无法解密。

## 接口一览

统一响应：{ "code": 0, "message": "成功", "data": … }，失败返回可直接展示的中文 message。

### 小程序端

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /api/entries | 提交入场登记，返回单号 |
| GET | /api/entry-reasons | 拉取启用的入场事由 |
| POST | /api/ocr/id-card | 身份证识别（备用接口，小程序默认不调用） |

提交登记示例：

~~~json
{
  "name": "张三",
  "idCardNo": "11010519491231002X",
  "reasonId": 1,
  "entryTime": "2026-12-04 10:05:00",
  "entryTimestamp": 1796364300000,
  "source": "wechat-mini-program"
}
~~~

### 管理端（需 Authorization: Bearer token）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /api/admin/login | 管理员登录 |
| POST | /api/admin/logout | 退出登录（立即使当前令牌失效） |
| POST | /api/admin/change-password | 修改当前管理员密码（旧令牌立即失效） |
| GET | /api/admin/entries | 分页查询（默认返回脱敏身份证号，pageSize 上限 100） |
| GET | /api/admin/entries/{entryId}/id-card | 按需查看单条明文身份证号（记审计日志） |
| GET | /api/admin/entries/export | 专用分页导出接口（含明文身份证号，记审计日志） |
| DELETE | /api/admin/entries/{entryId} | 软删除记录 |
| GET | /api/admin/reasons | 全部入场事由（含停用） |
| POST | /api/admin/reasons | 新增事由 |
| PUT | /api/admin/reasons/{id} | 修改事由 / 启用停用 |
| DELETE | /api/admin/reasons/{id} | 停用事由 |

另有 GET / 返回服务信息，GET /api/health 返回数据库健康状态。

## 身份证识别（本地 Python Sidecar）

后端通过同机轻量 Python Sidecar（`ocr-service/`，基于 `FastAPI` + `rapidocr-onnxruntime` 离线内置 PP-OCRv4 中文 ONNX 模型）识别身份证文字，再结合坐标框定位与 GB 11643-1999 校验位提取姓名和身份证号；识别失败或服务未启动时自动降级为手动填写。

- 照片在小程序端压缩后通过 HTTPS 上传到自有后端，**不经过任何第三方公网 OCR API**
- 后端与 OCR Sidecar 均仅在内存中解码推理，**不写磁盘、不写数据库、不记录原始照片与完整证件号日志**
- 小程序在识别结束（成功或失败）后立即删除本机临时照片文件

## 数据与安全

- 身份证号使用 AES-256-GCM 加密后存入 entry_record.id_card_cipher，每条记录随机 IV
- 同时保存 HMAC-SHA256 盲索引与后 4 位：支持完整证件号精确搜索、尾号搜索，姓名支持模糊搜索
- 身份证照片只在手机本地参与识别：不上传、不写数据库、不写磁盘、不记日志，识别后立即删除临时文件
- 密码使用 PBKDF2-HMAC-SHA256 加盐哈希；连续 5 次失败锁定 15 分钟
- 管理端操作（登录、删除、事由变更）写入 admin_audit_log，不记录完整身份证号
- 删除入场记录为软删除，保留 deleted_at / deleted_by

## 测试与压测

~~~powershell
cd sever
mvn test
~~~

覆盖身份证校验、AES 加解密与篡改检测、盲索引、登录鉴权、事由同步、记录查询删除、16 线程并发单号唯一性等，共 22 个用例。

压测脚本（无第三方依赖，默认打本机 8080）：

~~~powershell
node scripts/loadtest.js write 100 10
node scripts/loadtest.js read 100 10
~~~

本机单实例实测（Node 压测器、后端、MySQL 同机）：写入约 1000–1160 RPS、管理端查询约 1300–1500 RPS，0 失败。压测数据标记 source=load-test，可直接按此条件清理。

注意：手动重置 entry_id_sequence 后必须重启服务，否则内存中的旧号段会与重置后的号段重叠。

## 部署建议

- 全站 HTTPS（小程序要求，且身份证信息属敏感数据）
- Nginx 终止 TLS 后反代到 8080，配置 client_max_body_size 与上传限速；若代理不在本机，通过 APP_TRUSTED_PROXIES 配置代理 IP/网段
- 收窄 APP_CORS_ORIGINS 到真实管理端域名
- 密钥通过环境变量或密钥管理服务注入；数据库使用最小权限账号
- 生产建议开启 MySQL 慢查询日志，并为 entry_time、id_card_hash、deleted 等字段保留索引

## 相关文档

- 管理端接口约定：ADMIN_API_REQUIREMENTS.md
- 小程序接口约定：ENTRY_API_REQUIREMENTS.md
- 后端详细说明：sever/README.md