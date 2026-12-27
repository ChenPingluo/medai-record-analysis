# scripts/stop-all.ps1 —— 停止前端与后端进程（默认保留 MySQL 数据库服务以便数据留存）
param([switch]$IncludeMySQL)
. (Join-Path $PSScriptRoot 'env.ps1')

$ports = @(8080, 8081, 5173)
if ($IncludeMySQL) { $ports += 3307 }

foreach ($p in $ports) {
    $conns = Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue
    if ($conns) {
        foreach ($c in $conns) {
            $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
            if ($proc) {
                Write-Host "[停止] 关闭端口 $p 上的进程 $($proc.ProcessName) (PID=$($proc.Id))" -ForegroundColor Yellow
                Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
            }
        }
    }
}
Write-Host "[停止] 完成（默认未停止 3307 MySQL，如需彻底关闭数据库请加 -IncludeMySQL 参数）。" -ForegroundColor Green
