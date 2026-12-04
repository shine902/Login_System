# 启动本地后端服务：读取 .env.local.ps1（若存在）后运行可执行 jar
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    if (Test-Path '.env.local.ps1') {
        . (Join-Path $root '.env.local.ps1')
        Write-Host '已加载 .env.local.ps1'
    } else {
        Write-Host '未找到 .env.local.ps1，将使用 application.yml 默认配置'
    }

    $jar = Join-Path $root 'target/entry-server-1.0.0.jar'
    if (-not (Test-Path $jar)) {
        throw '未找到 jar，请先执行：mvn package -DskipTests'
    }

    java -jar $jar
} finally {
    Pop-Location
}
