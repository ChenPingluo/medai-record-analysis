# scripts/start-mysql.ps1 —— 确保独立开发 MySQL（默认 3307）处于运行状态
. (Join-Path $PSScriptRoot 'env.ps1')

if (Test-PortListening 3307) {
    Write-Host "[MySQL] 端口 3307 已在运行，无需重复启动。" -ForegroundColor Green
    return
}

$mysqld = Join-Path $Global:MysqlBinDir 'mysqld.exe'
if (-not (Test-Path $mysqld)) { throw "未找到 mysqld.exe：$mysqld，请通过 MYSQL_BIN_DIR 环境变量指定 MySQL 的 bin 目录。" }
if (-not (Test-Path $Global:DevMysqlIni)) { throw "未找到开发库配置文件：$Global:DevMysqlIni，请通过 DEV_MYSQL_INI 环境变量指定。" }

Write-Host "[MySQL] 正在启动独立用户态 MySQL（3307，不影响系统 MySQL84 服务）..." -ForegroundColor Cyan
Start-Process -FilePath $mysqld -ArgumentList "--defaults-file=$Global:DevMysqlIni" -WindowStyle Hidden
for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 1
    if (Test-PortListening 3307) {
        Write-Host "[MySQL] 启动成功（127.0.0.1:3307）。" -ForegroundColor Green
        return
    }
}
throw "MySQL 3307 启动超时，请检查日志或 $Global:DevMysqlIni 配置。"
