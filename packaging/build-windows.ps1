# Builds Sports Betting Assistant as a Windows program, and puts a shortcut with its icon on your desktop.
#
#   packaging\build-windows.bat        (or: powershell -ExecutionPolicy Bypass -File packaging\build-windows.ps1)
#
# Makes, in dist\:
#   Sports Betting Assistant\Sports Betting Assistant.exe   the program, with its icon and its own Java
#                                                           (copy the whole folder to share it; no Java needed)
#   Sports Betting Assistant.jar                            the same app as one file: double-click it to run it
#                                                           (needs Java 25+ installed)
# Either way it opens your browser at http://localhost:8080 and puts an icon by the clock (Open, Quit).
# Your data stays where it is (the database chosen on the Settings page).
#
# Needs: a JDK 25+ (its jpackage tool) and Maven on the PATH. Add -SkipTests to build without running the tests.

param([switch]$SkipTests)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$name = 'Sports Betting Assistant'
Set-Location $root

Write-Host "1/3  Building $name.jar ..." -ForegroundColor Cyan
$mvnArgs = @('-q', 'clean', 'package')
if ($SkipTests) { $mvnArgs += '-DskipTests' }
& mvn @mvnArgs
if ($LASTEXITCODE -ne 0) { throw 'The Maven build failed (see above).' }
$jar = Join-Path $root "target\$name.jar"
if (-not (Test-Path $jar)) { throw "No $jar after the build." }

Write-Host "2/3  Making $name.exe with its icon (jpackage) ..." -ForegroundColor Cyan
$dist = Join-Path $root 'dist'
$inputDir = Join-Path $root 'target\jpackage-input'
if (Test-Path (Join-Path $dist $name)) { Remove-Item -Recurse -Force (Join-Path $dist $name) }
if (Test-Path $inputDir) { Remove-Item -Recurse -Force $inputDir }
New-Item -ItemType Directory -Force -Path $dist, $inputDir | Out-Null
Copy-Item $jar $inputDir
& jpackage --type app-image `
    --name $name `
    --input $inputDir `
    --main-jar "$name.jar" `
    --icon (Join-Path $PSScriptRoot 'icon.ico') `
    --app-version 1.0.0 `
    --description 'Betting research: odds, stats and live matches' `
    --java-options '-Dsba.desktop=true' `
    --dest $dist
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed (see above). It comes with the JDK: check that "jpackage --version" works.' }
Copy-Item $jar $dist -Force
$exe = Join-Path $dist "$name\$name.exe"

Write-Host "3/3  Putting a shortcut on your desktop ..." -ForegroundColor Cyan
$desktop = [Environment]::GetFolderPath('Desktop')
$shell = New-Object -ComObject WScript.Shell
$link = $shell.CreateShortcut((Join-Path $desktop "$name.lnk"))
$link.TargetPath = $exe
$link.WorkingDirectory = Split-Path -Parent $exe
$link.IconLocation = "$exe,0"
$link.Description = 'Opens Sports Betting Assistant in your browser'
$link.Save()

Write-Host ''
Write-Host "Done. Double-click '$name' on your desktop." -ForegroundColor Green
Write-Host "  Program: $exe"
Write-Host "  Jar:     $(Join-Path $dist "$name.jar")"
Write-Host "  Log:     $env:USERPROFILE\.sports-betting-assistant\app.log"
