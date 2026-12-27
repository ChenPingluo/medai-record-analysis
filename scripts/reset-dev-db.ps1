# scripts/reset-dev-db.ps1 —— 重置演示数据库为初始种子数据（会清空测试期新增数据，需交互确认）
# 自动先停后端，重新导入 sql/schema.sql + sql/init_data.sql，然后重新启动后端并完成 BCrypt 自举
param([switch]$Force)
. (Join-Path $PSScriptRoot 'env.ps1')

if (-not $Force) {
    $answer = Read-Host "警告：此操作将清空演示库 med_ai_db 并恢复初始种子数据！确认请输入 YES"
    if ($answer -ne 'YES') {
        Write-Host "已取消重置。" -ForegroundColor Yellow
        exit 0
    }
}

Write-Host "[重置数据库] 停止后端以便重建连接池..." -ForegroundColor Yellow
foreach ($c in (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)) {
    Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
}
Start-Sleep -Seconds 2

& (Join-Path $PSScriptRoot 'start-mysql.ps1')

$mysql = Join-Path $Global:MysqlBinDir 'mysql.exe'
if (-not (Test-Path $mysql)) { throw "未找到 mysql 客户端：$mysql" }

# 关键：指定 PowerShell 管道向原生进程输入时的编码为 UTF-8（无 BOM），防止中文 SQL 被转码为问号
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$sqlDir = Join-Path $Global:ProjectRoot 'sql'
$commonArgs = @('-h127.0.0.1', '-P3307', "-u$env:DB_USERNAME", "--default-character-set=utf8mb4")
$env:MYSQL_PWD = $env:DB_PASSWORD

try {
    Write-Host "[重置数据库] 重建 med_ai_db ..." -ForegroundColor Cyan
    & $mysql @commonArgs -e "DROP DATABASE IF EXISTS med_ai_db; CREATE DATABASE med_ai_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    if ($LASTEXITCODE -ne 0) { throw "重建数据库失败，请检查账号密码" }
    Get-Content (Join-Path $sqlDir 'schema.sql') -Raw -Encoding UTF8 | & $mysql @commonArgs 'med_ai_db'
    if ($LASTEXITCODE -ne 0) { throw "导入 schema.sql 失败" }
    Get-Content (Join-Path $sqlDir 'init_data.sql') -Raw -Encoding UTF8 | & $mysql @commonArgs 'med_ai_db'
    if ($LASTEXITCODE -ne 0) { throw "导入 init_data.sql 失败" }
} finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

Write-Host "[重置数据库] 导入完成！重新启动后端..." -ForegroundColor Cyan
Start-Process powershell -ArgumentList '-NoExit', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $PSScriptRoot 'start-backend.ps1')

for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 1
    try {
        $body = @{ username = 'dr_zhang'; password = '123456' } | ConvertTo-Json
        $resp = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/auth/login' `
            -ContentType 'application/json; charset=UTF-8' -Body $body -TimeoutSec 3
        if ($resp.code -eq 200) {
            Write-Host "[重置数据库] 初始种子数据已就绪（含高危待复核报告 3001），后端可正常登录。" -ForegroundColor Green
            return
        }
    } catch {}
}
Write-Host "[提示] 后端仍在启动中，请稍后自行访问 http://localhost:5173" -ForegroundColor Yellow
