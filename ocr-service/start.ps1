# 启动本地 Python OCR Sidecar（默认监听 127.0.0.1:8090）
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
Push-Location $root
try {
    $venvPython = Join-Path $root '.venv\Scripts\python.exe'
    if (-not (Test-Path $venvPython)) {
        Write-Host '未检测到虚拟环境，正在创建 .venv 并安装依赖...'
        python -m venv .venv
        & $venvPython -m pip install --upgrade pip
        & $venvPython -m pip install -r requirements.txt
    }

    $bindHost = if ($env:OCR_HOST) { $env:OCR_HOST } else { '127.0.0.1' }
    $bindPort = if ($env:OCR_PORT) { $env:OCR_PORT } else { '8090' }
    Write-Host "正在启动 OCR Sidecar（${bindHost}:${bindPort}）..."
    & $venvPython -m app.main
} finally {
    Pop-Location
}
