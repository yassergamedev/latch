$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$env:JAVA_HOME = Join-Path $projectRoot ".jdk"
if (Test-Path $env:JAVA_HOME) {
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
}
Set-Location $projectRoot
if (Test-Path ".\gradlew.bat") {
    .\gradlew.bat --stop 2>$null | Out-Null
}
.\gradlew.bat @args
