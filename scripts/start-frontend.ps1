# scripts/start-frontend.ps1 —— 启动前端 Vite 开发服务器（端口 5173，代理 /api 到 8080）
. (Join-Path $PSScriptRoot 'env.ps1')

$frontendDir = Join-Path $Global:ProjectRoot 'frontend'
Set-Location $frontendDir

if (-not (Test-Path (Join-Path $frontendDir 'node_modules'))) {
    Write-Host "[前端] 首次运行，正在 npm install 安装依赖..." -ForegroundColor Cyan
    npm install
}

Write-Host "[前端] 启动开发服务器 http://localhost:5173 ..." -ForegroundColor Green
npm run dev
