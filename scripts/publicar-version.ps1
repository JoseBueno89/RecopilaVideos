<#
.SYNOPSIS
  Publica una nueva versión de RecopilaVideos en GitHub Releases.

.DESCRIPTION
  1. Lee la versión de app/build.gradle.kts (val appVersion = "x.y.z").
  2. Ejecuta las pruebas y compila la APK de release firmada.
  3. Verifica la firma de la APK.
  4. Hace commit de los cambios, crea la etiqueta vX.Y.Z y la sube a GitHub.
  5. Crea la Release con la APK adjunta (RecopilaVideos.apk).
  Las apps instaladas detectarán la nueva versión al abrirse o en la comprobación diaria.

.EXAMPLE
  .\scripts\publicar-version.ps1 -Notas "- Corregido el filtro por hashtags"
#>
param(
    [Parameter(Mandatory = $true)][string]$Notas
)
# 'Continue': git y gh escriben mensajes normales en stderr; los errores se detectan por $LASTEXITCODE.
$ErrorActionPreference = 'Continue'
Set-Location (Split-Path $PSScriptRoot -Parent)

# Herramientas (instaladas en %LOCALAPPDATA%; si están en el PATH también sirven)
$jdk = Get-ChildItem "$env:LOCALAPPDATA\DevTools\jdk" -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
$git = if (Test-Path "$env:LOCALAPPDATA\DevTools\git\cmd\git.exe") { "$env:LOCALAPPDATA\DevTools\git\cmd\git.exe" } else { "git" }
$gh = if (Test-Path "$env:LOCALAPPDATA\DevTools\gh\bin\gh.exe") { "$env:LOCALAPPDATA\DevTools\gh\bin\gh.exe" } else { "gh" }
$buildTools = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $env:RECOPILA_BUILD_DIR) { $env:RECOPILA_BUILD_DIR = "$env:LOCALAPPDATA\RecopilaVideosBuild" }

$version = [regex]::Match((Get-Content app\build.gradle.kts -Raw), 'val appVersion = "([0-9]+\.[0-9]+\.[0-9]+)"').Groups[1].Value
if (-not $version) { throw "No se encontró appVersion en app/build.gradle.kts" }
$tag = "v$version"
Write-Host "== Publicando RecopilaVideos $version ==" -ForegroundColor Cyan

& $gh release view $tag *> $null
if ($LASTEXITCODE -eq 0) { throw "La Release $tag ya existe. Sube appVersion en app/build.gradle.kts." }
if (-not (Test-Path signing\keystore.properties)) { throw "Falta signing/keystore.properties (clave de firma). Ver docs/FIRMA_Y_ACTUALIZACIONES.md" }

Write-Host "-> Pruebas y compilación release"
cmd /c ".\gradlew.bat testDebugUnitTest assembleRelease --console=plain"
if ($LASTEXITCODE -ne 0) { throw "La compilación o las pruebas han fallado." }

New-Item -ItemType Directory -Force release | Out-Null
Copy-Item "$env:RECOPILA_BUILD_DIR\app\outputs\apk\release\app-release.apk" release\RecopilaVideos.apk -Force

Write-Host "-> Verificando firma"
cmd /c "`"$($buildTools.FullName)\apksigner.bat`" verify --print-certs release\RecopilaVideos.apk"
if ($LASTEXITCODE -ne 0) { throw "La APK no está correctamente firmada." }

Write-Host "-> Commit, etiqueta y subida"
& $git add -A
& $git diff --cached --quiet
if ($LASTEXITCODE -ne 0) { & $git commit -m "RecopilaVideos $version" }
& $git tag -a $tag -m "RecopilaVideos $version"
if ($LASTEXITCODE -ne 0) { throw "No se pudo crear la etiqueta $tag." }
& $git push origin HEAD
if ($LASTEXITCODE -ne 0) { throw "No se pudo subir el código a GitHub." }
& $git push origin $tag
if ($LASTEXITCODE -ne 0) { throw "No se pudo subir la etiqueta $tag." }

Write-Host "-> Creando Release en GitHub"
& $gh release create $tag "release\RecopilaVideos.apk#RecopilaVideos.apk" --title "RecopilaVideos $version" --notes $Notas
if ($LASTEXITCODE -ne 0) { throw "No se pudo crear la Release." }

$repo = (& $gh repo view --json nameWithOwner -q .nameWithOwner)
Write-Host ""
Write-Host "Publicada: https://github.com/$repo/releases/tag/$tag" -ForegroundColor Green
Write-Host "Descarga directa: https://github.com/$repo/releases/latest/download/RecopilaVideos.apk"
