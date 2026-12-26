$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $projectRoot "target\cantonese-coach-agent-0.1.0-SNAPSHOT.jar"
if (-not (Test-Path -LiteralPath $jar)) {
    throw "请先在项目根目录执行 mvn package，当前未找到 $jar"
}

$candidates = @()
if ($env:JAVA_HOME) {
    $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe")
}
$candidates += @(
    "D:\devsoftware\JDK17\bin\java.exe",
    "D:\devSoftware\jdk-17\bin\java.exe"
)

$java = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $java) {
    $command = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($command) {
        $java = $command.Source
    }
}
if (-not $java) {
    throw "未找到 JDK 17。请安装 JDK 17 或设置 JAVA_HOME。"
}

Write-Host "使用 Java: $java"
Write-Host "项目地址: http://localhost:8080"
Write-Host "演示账号: demo / demo123"
& $java -jar $jar @args
