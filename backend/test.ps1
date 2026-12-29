# Compiles the backend with its tests and runs them. Uses temporary folders only.
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$outputDir = Join-Path $root "out-test"
New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
$sourceFiles = Get-ChildItem -Path (Join-Path $root "src"), (Join-Path $root "test") -Filter *.java -Recurse | Select-Object -ExpandProperty FullName

javac -encoding UTF-8 -d $outputDir $sourceFiles
if ($LASTEXITCODE -ne 0) {
  exit $LASTEXITCODE
}

java --add-opens=java.base/sun.nio.ch=ALL-UNNAMED -cp $outputDir com.eventalpha.BackendTests
exit $LASTEXITCODE
