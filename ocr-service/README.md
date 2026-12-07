# 身份证 OCR Sidecar 服务（ocr-service）

基于 `FastAPI` + `rapidocr-onnxruntime`（离线内置 PP-OCRv4 中文 ONNX 模型）的轻量本地身份证识别服务，仅在内存中处理照片字节流，不写磁盘、不联网调用任何第三方 API。

## 本地启动（Windows PowerShell）

```powershell
cd ocr-service

# 1. 创建独立虚拟环境（首次）
python -m venv .venv

# 2. 安装依赖（首次；如网速慢可加 -i https://pypi.tuna.tsinghua.edu.cn/simple）
.\.venv\Scripts\pip install -r requirements.txt

# 3. 启动服务（默认监听 http://127.0.0.1:8090）
.\.venv\Scripts\python -m app.main
```

也可以直接运行 `powershell -ExecutionPolicy Bypass -File start.ps1`。

## 健康检查与测试

```powershell
# 运行单元测试
.\.venv\Scripts\pytest -q

# 健康检查
Invoke-RestMethod http://127.0.0.1:8090/health
```

## 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `OCR_HOST` | `127.0.0.1` | 监听地址（容器内设 `0.0.0.0`，禁止直接暴露公网） |
| `OCR_PORT` | `8090` | 监听端口 |
| `OCR_MAX_SIDE` | `1280` | 推理前缩放的最大边长（像素） |
| `OCR_MAX_BYTES` | `10485760` | 允许上传的最大图片字节数（10MB） |
| `OCR_LOG_LEVEL` | `INFO` | 日志级别 |
| `OCR_DET_MODEL_PATH` / `OCR_CLS_MODEL_PATH` / `OCR_REC_MODEL_PATH` | 空（使用内置模型） | 可选：自定义离线 ONNX 模型路径 |

## 内部接口

- `GET /health`：返回 `{ "status": "UP", "engine": "rapidocr-onnxruntime" }`
- `POST /ocr/id-card`：`multipart/form-data`（字段 `file`），返回 `{ "name": "张三", "idCardNo": "11010519491231002X", "partial": false }`
