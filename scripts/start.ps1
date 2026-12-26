$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $projectRoot "target\cantonese-coach-agent-0.1.0-SNAPSHOT.jar"
if (-not (Test-Path -LiteralPath $jar)) {
    throw "JAR not found: $jar. Run 'mvn package' in the project root first."
}

$candidates = @()
$candidates += @(
    "D:\devsoftware\JDK17\bin\java.exe",
    "D:\devSoftware\jdk-17\bin\java.exe"
)
if ($env:JAVA_HOME) {
    $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe")
}

$java = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $java) {
    $command = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($command) {
        $java = $command.Source
    }
}
if (-not $java) {
    throw "JDK 17 was not found. Install JDK 17 or set JAVA_HOME."
}

Write-Host "Using Java: $java"
Write-Host "URL: http://localhost:8080"
Write-Host "Demo account: demo / demo123"
& $java -jar $jar @args
