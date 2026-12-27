# scripts/env.ps1 —— 公共环境变量与路径自举（被其他脚本 dot-source 引用）
# 所有配置均支持外部同名环境变量覆盖，不强制写死本机路径。

$ErrorActionPreference = 'Stop'
$Global:ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

# 1. JDK 17 定位：优先使用已有 JAVA_HOME，其次回退到本机 tools 目录安装的 Temurin 17
if (-not ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe')))) {
    $fallbackJdk = (Join-Path $HOME 'tools\jdk17\jdk-17.0.21.1+2')
    if (Test-Path (Join-Path $fallbackJdk 'bin\java.exe')) {
        $env:JAVA_HOME = $fallbackJdk
    }
}
if ($env:JAVA_HOME) {
    $env:PATH = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:PATH
}

# 2. Maven 定位（打包脚本使用）：优先 MAVEN_HOME，其次本机 tools 目录
if (-not ($env:MAVEN_HOME -and (Test-Path (Join-Path $env:MAVEN_HOME 'bin\mvn.cmd')))) {
    $fallbackMvn = (Join-Path $HOME 'tools\maven\apache-maven-3.9.9')
    if (Test-Path (Join-Path $fallbackMvn 'bin\mvn.cmd')) {
        $env:MAVEN_HOME = $fallbackMvn
    }
}
if ($env:MAVEN_HOME) {
    $env:PATH = (Join-Path $env:MAVEN_HOME 'bin') + ';' + $env:PATH
}

# 3. 数据库与 DeepSeek 模式默认值（可用系统环境变量覆盖）
# 默认连接本项目独立用户态开发实例（端口 3307，不占用系统自带 3306 MySQL84 服务）
if (-not $env:DB_URL) {
    $env:DB_URL = 'jdbc:mysql://localhost:3307/med_ai_db?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
}
if (-not $env:DB_USERNAME) { $env:DB_USERNAME = 'root' }
if (-not $env:DB_PASSWORD -or -not $env:JWT_SECRET) { throw "Set DB_PASSWORD and JWT_SECRET before startup." }
if (-not $env:DEEPSEEK_MOCK_ENABLED) { $env:DEEPSEEK_MOCK_ENABLED = 'true' }

# MySQL 客户端与服务端可执行文件路径（支持通过环境变量覆盖）
$Global:MysqlBinDir = $env:MYSQL_BIN_DIR
if (-not $Global:MysqlBinDir) { $Global:MysqlBinDir = 'C:\Program Files\MySQL\MySQL Server 8.4\bin' }
$Global:DevMysqlIni = $env:DEV_MYSQL_INI
if (-not $Global:DevMysqlIni) { $Global:DevMysqlIni = (Join-Path $HOME 'tools\mysql-dev.ini') }

function Test-PortListening([int]$Port) {
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    return [bool]$conn
}
