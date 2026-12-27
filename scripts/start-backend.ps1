# scripts/start-backend.ps1 —— 启动后端 Spring Boot 服务（默认 8080，默认 MOCK 模式）
# 用法：powershell -ExecutionPolicy Bypass -File scripts\start-backend.ps1 [-Build] [-Mode REAL]
param(
    [switch]$Build,
    [ValidateSet('MOCK', 'REAL')]
    [string]$Mode
)
. (Join-Path $PSScriptRoot 'env.ps1')

if ($Mode -eq 'REAL') {
    $env:DEEPSEEK_MOCK_ENABLED = 'false'
    if (-not $env:DEEPSEEK_API_KEY) {
        Write-Host "[警告] 当前为 REAL 模式但未检测到 DEEPSEEK_API_KEY 环境变量，调用 DeepSeek 将返回 502！" -ForegroundColor Yellow
    }
} elseif ($Mode -eq 'MOCK') {
    $env:DEEPSEEK_MOCK_ENABLED = 'true'
}

$jarPath = Join-Path $Global:ProjectRoot 'backend\target\med-ai-backend-1.0.0.jar'
if ($Build -or -not (Test-Path $jarPath)) {
    Write-Host "[后端] 正在执行 mvn -B package -DskipTests 构建可执行 Jar..." -ForegroundColor Cyan
    Push-Location (Join-Path $Global:ProjectRoot 'backend')
    try {
        mvn -B package -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Maven 打包失败" }
    } finally {
        Pop-Location
    }
}

if (Test-PortListening 8080) {
    throw "端口 8080 已被占用（后端可能已在运行）。如需重启请先执行 scripts\stop-all.ps1。"
}

Write-Host "[后端] 数据源：$env:DB_URL" -ForegroundColor Gray
Write-Host "[后端] DeepSeek Mock 模式：$env:DEEPSEEK_MOCK_ENABLED" -ForegroundColor Gray
Write-Host "[后端] 启动 http://localhost:8080 （Swagger: http://localhost:8080/swagger-ui/index.html）..." -ForegroundColor Green

Set-Location (Join-Path $Global:ProjectRoot 'backend')
& (Join-Path $env:JAVA_HOME 'bin\java.exe') "-Dfile.encoding=UTF-8" -jar $jarPath
