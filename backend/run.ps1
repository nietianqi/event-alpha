$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$outputDir = Join-Path $root "out"
New-Item -ItemType Directory -Force -Path $outputDir | Out-Null

$sourceFiles = Get-ChildItem -Path (Join-Path $root "src") -Filter *.java -Recurse | Select-Object -ExpandProperty FullName

javac -encoding UTF-8 -d $outputDir $sourceFiles
if ($LASTEXITCODE -ne 0) {
  exit $LASTEXITCODE
}

java --add-opens=java.base/sun.nio.ch=ALL-UNNAMED -cp $outputDir com.eventalpha.Application
