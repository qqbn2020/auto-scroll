<#
    一键构建 release APK（R8 混淆 + 资源压缩），并输出到 dist/ 目录

    用法：
        powershell -ExecutionPolicy Bypass -File scripts\build-release.ps1
        powershell -ExecutionPolicy Bypass -File scripts\build-release.ps1 -SdkPath "D:\Android\Sdk" -JavaHome "C:\Program Files\Java\jdk-17"

    需要：JDK 17、Android SDK（platform 34 + build-tools）。未设置 ANDROID_HOME 时会尝试用默认安装路径。
#>
param(
    [string]$SdkPath = "",
    [string]$JavaHome = ""
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not $env:JAVA_HOME) {
    if ($JavaHome) {
        $env:JAVA_HOME = $JavaHome
    } else {
        throw "未找到 JAVA_HOME，请安装 JDK 17 或用 -JavaHome 指定"
    }
}

if (-not $env:ANDROID_HOME) {
    if ($SdkPath) {
        $env:ANDROID_HOME = $SdkPath
    } elseif (Test-Path "$env:LOCALAPPDATA\Android\Sdk") {
        $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
    } else {
        throw "未找到 Android SDK，请设置 ANDROID_HOME 或用 -SdkPath 指定"
    }
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}

Write-Host "JAVA_HOME   = $env:JAVA_HOME"
Write-Host "ANDROID_HOME= $env:ANDROID_HOME"

& (Join-Path $root 'gradlew.bat') assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) {
    throw "构建失败，请检查上方 Gradle 输出"
}

$gradleText = Get-Content (Join-Path $root 'app\build.gradle.kts') -Raw
$version = if ($gradleText -match 'versionName\s*=\s*"([^"]+)"') { $matches[1] } else { 'dev' }

$source = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
$distDir = Join-Path $root 'dist'
New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$target = Join-Path $distDir "auto-scroll-v$version.apk"
Copy-Item $source $target -Force

$size = [math]::Round((Get-Item $target).Length / 1MB, 2)
$sha256 = (Get-FileHash $target -Algorithm SHA256).Hash

Write-Host ""
Write-Host "构建完成"
Write-Host "  产物: $target"
Write-Host "  版本: v$version"
Write-Host "  体积: $size MB"
Write-Host "  SHA256: $sha256"
