# scripts/start-all.ps1 —— 一键启动：MySQL(3307) + 后端(8080) + 前端(5173)，并自动等待初始化完成
param([switch]$NoBrowser)
. (Join-Path $PSScriptRoot 'env.ps1')

# 1. 确保开发数据库运行
& (Join-Path $PSScriptRoot 'start-mysql.ps1')

# 2. 确保后端 Jar 已打包
$jarPath = Join-Path $Global:ProjectRoot 'backend\target\med-ai-backend-1.0.0.jar'
if (-not (Test-Path $jarPath)) {
    Write-Host "[一键启动] 未找到后端 Jar，先执行打包（含跳过测试）..." -ForegroundColor Cyan
    Push-Location (Join-Path $Global:ProjectRoot 'backend')
    try {
        mvn -B package -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Maven 打包失败" }
    } finally { Pop-Location }
}

# 3. 启动后端（独立窗口展示实时日志）
if (Test-PortListening 8080) {
    Write-Host "[一键启动] 后端 8080 已在运行。" -ForegroundColor Yellow
} else {
    Write-Host "[一键启动] 打开后端服务窗口..." -ForegroundColor Cyan
    Start-Process powershell -ArgumentList '-NoExit', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'start-backend.ps1')
}

Write-Host "[一键启动] 等待后端健康检查与初始密码 BCrypt 自举完成..." -ForegroundColor Cyan
$ready = $false
for ($i = 0; $i -lt 90; $i++) {
    Start-Sleep -Seconds 1
    try {
        $body = @{ username = 'dr_zhang'; password = '123456' } | ConvertTo-Json
        $resp = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/auth/login' `
            -ContentType 'application/json; charset=UTF-8' -Body $body -TimeoutSec 3
        if ($resp.code -eq 200) { $ready = $true; break }
    } catch {}
}
if (-not $ready) {
    throw "后端在 90 秒内未就绪，请查看后端窗口日志（若是首次导入 PLAIN 密码，请确认数据库账号密码正确）。"
}
Write-Host "[一键启动] 后端就绪（初始密码已完成 BCrypt 自举）。" -ForegroundColor Green

# 4. 启动前端
if (Test-PortListening 5173) {
    Write-Host "[一键启动] 前端 5173 已在运行。" -ForegroundColor Yellow
} else {
    Write-Host "[一键启动] 打开前端开发服务器窗口..." -ForegroundColor Cyan
    Start-Process powershell -ArgumentList '-NoExit', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'start-frontend.ps1')
}

for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 1
    try {
        $r = Invoke-WebRequest -Uri 'http://localhost:5173/login' -UseBasicParsing -TimeoutSec 2
        if ($r.StatusCode -eq 200) { break }
    } catch {}
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Green
Write-Host "  系统已启动完成！请在浏览器访问：http://localhost:5173" -ForegroundColor Green
Write-Host "  演示账号（密码均为 123456）：" -ForegroundColor Green
Write-Host "    admin     —— 系统管理员（用户/Prompt/日志管理）" -ForegroundColor Green
Write-Host "    dr_zhang  —— 张明远（心血管内科，预置高危病历 1001）" -ForegroundColor Green
Write-Host "    dr_li     —— 李静雅（呼吸内科，用于验证数据归属隔离）" -ForegroundColor Green
Write-Host "  Swagger 接口文档：http://localhost:8080/swagger-ui/index.html" -ForegroundColor Green
Write-Host "============================================================" -ForegroundColor Green

if (-not $NoBrowser) { Start-Process 'http://localhost:5173' }
