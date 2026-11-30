# Simlect 单体版一键启动（8G 内存档）
# 用法：
#   powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1
#   powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1 -StartFrontend
#   powershell -ExecutionPolicy Bypass -File .\deploy\start-monolith.ps1 -MigrateData
#
# 前置：
#   1. 已构建单体：mvn -pl Simlect-monolith -am package -DskipTests
#   2. Agent 虚拟环境已安装依赖
#   3. LLM_API_KEY 通过环境变量提供（不写入仓库）

param(
    [switch]$SkipMiddleware,
    [switch]$MigrateData,
    [switch]$StartFrontend
)

$ErrorActionPreference = "Stop"
$Root = Split-Path $PSScriptRoot -Parent
$Backend = Join-Path $Root "Simlect-backend"
$AgentDir = Join-Path $Backend "Simlect-agent"
$LogDir = Join-Path $env:TEMP "simlect-monolith-logs"
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
$Compose = Join-Path $PSScriptRoot "monolith\docker-compose.yml"
$SchemaSql = Join-Path $Root "sql\monolith\00_simlect_all.sql"
$MigrateSql = Join-Path $Root "sql\monolith\10_migrate_from_microservices.sql"
$MonolithJar = Join-Path $Backend "Simlect-monolith\target\simlect-monolith.jar"

$env:MYSQL_HOST = "127.0.0.1"
$env:MYSQL_USER = "root"
$env:MYSQL_PASSWORD = "root"
$env:REDIS_HOST = "127.0.0.1"
$env:REDIS_PORT = "6379"
$env:RABBIT_HOST = "127.0.0.1"
$env:RABBIT_PORT = "5672"
$env:RABBIT_USER = "simlect"
$env:RABBIT_PASSWORD = "simlect"
$env:ES_URIS = "http://127.0.0.1:9200"
# 本地一键启动用随机凭据，避免把固定令牌和密码写进仓库；需要固定值时提前设置环境变量
if (-not $env:SIMLECT_INTERNAL_TOKEN) {
    $tokenBytes = New-Object byte[] 24
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($tokenBytes)
    $env:SIMLECT_INTERNAL_TOKEN = (($tokenBytes | ForEach-Object { $_.ToString("x2") }) -join "")
}
if (-not $env:ADMIN_PASSWORD) {
    $pwdBytes = New-Object byte[] 8
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($pwdBytes)
    $env:ADMIN_PASSWORD = (($pwdBytes | ForEach-Object { $_.ToString("x2") }) -join "")
}
$env:AGENT_BASE_URL = "http://127.0.0.1:7050"
$env:PROJECT_FOLDER = Join-Path $Backend "data\simlect\upload"
$env:SEATA_ENABLED = "false"

if (-not (Test-Path $MonolithJar)) {
    throw "未找到单体 jar：$MonolithJar，请先执行 mvn -pl Simlect-monolith -am package -DskipTests"
}

if (-not $SkipMiddleware) {
    Write-Host "==> 启动单体中间件（MySQL/Redis/RabbitMQ/ES）"
    docker compose -f $Compose up -d
    $ok = $false
    for ($i = 0; $i -lt 90; $i++) {
        $st = docker inspect -f "{{.State.Health.Status}}" simlect-mono-mysql 2>$null
        if ($st -eq "healthy") { $ok = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $ok) { throw "MySQL 未在超时内 healthy" }

    foreach ($container in @("simlect-mono-redis", "simlect-mono-rabbitmq", "simlect-mono-es")) {
        $healthy = $false
        for ($i = 0; $i -lt 90; $i++) {
            $st = docker inspect -f "{{.State.Health.Status}}" $container 2>$null
            if ($st -eq "healthy") { $healthy = $true; break }
            Start-Sleep -Seconds 2
        }
        if (-not $healthy) { throw "$container 未在超时内 healthy" }
    }
}

Write-Host "==> 初始化单体库 simlect"
Get-Content $SchemaSql -Raw -Encoding UTF8 | docker exec -i simlect-mono-mysql mysql -uroot -proot --default-character-set=utf8mb4 --max-allowed-packet=64M

if ($MigrateData) {
    Write-Host "==> 迁移 10 个微服务库数据到 simlect"
    Get-Content $MigrateSql -Raw -Encoding UTF8 | docker exec -i simlect-mono-mysql mysql -uroot -proot --default-character-set=utf8mb4 --max-allowed-packet=64M
}

Write-Host "==> 启动电商单体 :8080"
$mono = Start-Process -FilePath "java" `
    -ArgumentList "-Xms256m", "-Xmx1024m", "-jar", $MonolithJar `
    -WorkingDirectory $Backend `
    -RedirectStandardOutput (Join-Path $LogDir "monolith.out.log") `
    -RedirectStandardError (Join-Path $LogDir "monolith.err.log") `
    -PassThru -WindowStyle Hidden
Set-Content (Join-Path $LogDir "monolith.pid") $mono.Id

$healthy = $false
for ($i = 0; $i -lt 120; $i++) {
    try {
        $h = Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health" -TimeoutSec 3
        if ($h.status -eq "UP") { $healthy = $true; break }
    } catch { }
    Start-Sleep -Seconds 2
}
if (-not $healthy) {
    Write-Host "单体未在超时内 UP，请查看 $LogDir\monolith.out.log"
    exit 1
}

Write-Host "==> 启动 Agent :7050"
$env:MYSQL_DATABASE = "simlect"
$agent = Start-Process -FilePath (Join-Path $AgentDir ".venv\Scripts\python.exe") `
    -ArgumentList "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "7050" `
    -WorkingDirectory $AgentDir `
    -RedirectStandardOutput (Join-Path $LogDir "agent.out.log") `
    -RedirectStandardError (Join-Path $LogDir "agent.err.log") `
    -PassThru -WindowStyle Hidden
Set-Content (Join-Path $LogDir "agent.pid") $agent.Id

Write-Host "==> 启动 MCP :7060"
$env:FASTMCP_HOST = "127.0.0.1"
$env:FASTMCP_PORT = "7060"
$mcp = Start-Process -FilePath (Join-Path $AgentDir ".venv\Scripts\python.exe") `
    -ArgumentList "-m", "app.mcp_server" `
    -WorkingDirectory $AgentDir `
    -RedirectStandardOutput (Join-Path $LogDir "mcp.out.log") `
    -RedirectStandardError (Join-Path $LogDir "mcp.err.log") `
    -PassThru -WindowStyle Hidden
Set-Content (Join-Path $LogDir "mcp.pid") $mcp.Id

if ($StartFrontend) {
    Write-Host "==> 启动前端 dev server"
    $env:VITE_DEV_PORT = "6001"
    $env:VITE_API_PROXY_TARGET = "http://127.0.0.1:8080"
    $env:VITE_AGENT_PROXY_TARGET = "http://127.0.0.1:7050"
    $env:VITE_WS_PROXY_TARGET = "ws://127.0.0.1:7050"
    Start-Process -FilePath "npm.cmd" -ArgumentList "run", "dev" `
        -WorkingDirectory (Join-Path $Root "Simlect-front\Simlect-web") `
        -RedirectStandardOutput (Join-Path $LogDir "web.out.log") `
        -RedirectStandardError (Join-Path $LogDir "web.err.log") `
        -PassThru -WindowStyle Hidden | Out-Null
    Start-Process -FilePath "npm.cmd" -ArgumentList "run", "dev" `
        -WorkingDirectory (Join-Path $Root "Simlect-front\Simlect-admin") `
        -RedirectStandardOutput (Join-Path $LogDir "admin-web.out.log") `
        -RedirectStandardError (Join-Path $LogDir "admin-web.err.log") `
        -PassThru -WindowStyle Hidden | Out-Null
}

Write-Host ""
Write-Host "单体启动完成："
Write-Host "  电商单体    http://127.0.0.1:8080"
Write-Host "  Agent      http://127.0.0.1:7050/health"
Write-Host "  MCP        http://127.0.0.1:7060/mcp"
Write-Host "  用户端     http://127.0.0.1:6001"
Write-Host "  管理端     http://127.0.0.1:6002/admin/login"
Write-Host "  管理账号   admin / $env:ADMIN_PASSWORD"
Write-Host "日志目录：$LogDir"
