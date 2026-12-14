param(
    [string]$AppVersion = "2.0.0",
    [string]$PackageVersion = "2.0.0",
    [ValidateSet("amd64", "arm64")]
    [string]$Arch = "amd64",
    [string]$OutputDir = "",
    [string]$OAuthPrivateKey = "",
    [switch]$SkipInstaller
)

$ErrorActionPreference = 'Stop'
$env:CGO_ENABLED = '0'

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..")).Path
$DesktopDir = Join-Path $RepoRoot "desktop"
$TuiDir = Join-Path $RepoRoot "tui"
if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    # 正式安装包与便携包默认输出到与主程序相同的分发目录
    $OutputDir = Join-Path $DesktopDir "dist\windows-$Arch"
}

$ArchSuffix = ""
if ($Arch -ne "amd64") {
    $ArchSuffix = "-$Arch"
}

New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$OutputDir = (Resolve-Path $OutputDir).Path
$WinStage = Join-Path $DesktopDir "dist\windows-$Arch"
New-Item -ItemType Directory -Force -Path $WinStage | Out-Null
$WinStage = (Resolve-Path $WinStage).Path

Write-Host "==> 构建桌面端 BetterHRBUST.exe (windows/$Arch, version=$AppVersion)"
Push-Location $DesktopDir
try {
    $ldflags = "-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=$AppVersion"
    if ([string]::IsNullOrWhiteSpace($OAuthPrivateKey)) {
        $OAuthPrivateKey = $env:BETTERHRBUST_OAUTH_PRIVATE_KEY
    }
    if (-not [string]::IsNullOrWhiteSpace($OAuthPrivateKey)) {
        $ldflags = "$ldflags -X github.com/Glassous/BetterHRBUST/core/oauth.embeddedPrivateKeyB64=$OAuthPrivateKey"
    }
    $env:MYGO_LDFLAGS = $ldflags
    go tool mygo build -platform "windows/$Arch" -skip-installer -version "$PackageVersion"
    if ($LASTEXITCODE -ne 0) {
        throw "mygo build 失败，退出码 $LASTEXITCODE"
    }
} finally {
    Pop-Location
}

$DesktopExe = Join-Path $WinStage "BetterHRBUST.exe"
if (-not (Test-Path $DesktopExe)) {
    throw "未找到桌面端输出：$DesktopExe"
}

Write-Host "==> 构建控制台程序 BetterHRBUSTCLI.exe 与 BetterHRBUSTTUI.exe (windows/$Arch)"
$CliExe = Join-Path $WinStage "BetterHRBUSTCLI.exe"
$TuiExe = Join-Path $WinStage "BetterHRBUSTTUI.exe"
Push-Location $TuiDir
try {
    $tuiLdflags = "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=$AppVersion"
    $env:GOOS = "windows"
    $env:GOARCH = $Arch
    go build -trimpath -ldflags $tuiLdflags -o $CliExe ./cmd/betterhrbust-cli
    if ($LASTEXITCODE -ne 0) { throw "BetterHRBUSTCLI 构建失败" }
    # 便携版允许单独复制和重命名 TUI。安装版只打包共享入口。
    go build -trimpath -ldflags $tuiLdflags -o $TuiExe ./cmd/betterhrbust-tui
    if ($LASTEXITCODE -ne 0) { throw "BetterHRBUSTTUI 构建失败" }
} finally {
    Remove-Item Env:GOOS -ErrorAction SilentlyContinue
    Remove-Item Env:GOARCH -ErrorAction SilentlyContinue
    Pop-Location
}

$PortableZip = Join-Path $OutputDir "BetterHRBUST-$PackageVersion-windows$ArchSuffix-portable.zip"
Write-Host "==> 打包便携版压缩包：$PortableZip"
# 保持 Explorer 可直接解压的 Deflate 格式。
if (Get-Command 7z.exe -ErrorAction SilentlyContinue) {
    if (Test-Path $PortableZip) { Remove-Item -LiteralPath $PortableZip }
    & 7z.exe a -tzip -mm=Deflate -mx=9 $PortableZip $DesktopExe $CliExe $TuiExe
    if ($LASTEXITCODE -ne 0) { throw "便携包压缩失败" }
} else {
    Compress-Archive -Path $DesktopExe, $CliExe, $TuiExe -DestinationPath $PortableZip -Force
}

if ($SkipInstaller) {
    Write-Host "==> 已跳过安装包构建（-SkipInstaller）"
    exit 0
}

try {
    Write-Host "==> 使用 mygo + mygo-md3e 构建图形卸载程序 Uninstall.exe"
    Push-Location $DesktopDir
    try {
        $env:MYGO_LDFLAGS = "-X main.version=$AppVersion"
        go tool mygo build `
            -platform "windows/$Arch" `
            -skip-installer `
            -skip-dmg `
            -version "$PackageVersion" `
            packaging/windows/uninstall
        if ($LASTEXITCODE -ne 0) { throw "Uninstall.exe 构建失败" }
    } finally {
        Remove-Item Env:MYGO_LDFLAGS -ErrorAction SilentlyContinue
        Pop-Location
    }

    $RawUninstall = Join-Path $DesktopDir "dist\uninstall\windows-$Arch\BetterHRBUST Uninstall.exe"
    if (-not (Test-Path $RawUninstall)) {
        throw "未找到卸载程序输出：$RawUninstall"
    }
    Write-Host "==> 使用 mygo + mygo-md3e 构建图形安装程序"
    Push-Location $DesktopDir
    try {
        $env:MYGO_LDFLAGS = "-X main.version=$AppVersion"
        go tool mygo build `
            -platform "windows/$Arch" `
            -skip-installer `
            -skip-dmg `
            -version "$PackageVersion" `
            packaging/windows/setup
        if ($LASTEXITCODE -ne 0) { throw "安装程序构建失败，退出码 $LASTEXITCODE" }
    } finally {
        Remove-Item Env:MYGO_LDFLAGS -ErrorAction SilentlyContinue
        Pop-Location
    }

    $RawSetup = Join-Path $DesktopDir "dist\winsetup\windows-$Arch\BetterHRBUST Setup.exe"
    if (-not (Test-Path $RawSetup)) {
        throw "未找到安装程序输出：$RawSetup"
    }

    $SetupExe = Join-Path $OutputDir "BetterHRBUST-$PackageVersion-windows$ArchSuffix-setup.exe"
    Push-Location $DesktopDir
    try {
        go run ./cmd/packsetup $SetupExe $RawSetup $DesktopExe $CliExe $RawUninstall
        if ($LASTEXITCODE -ne 0) { throw "安装负载打包失败" }
    } finally {
        Pop-Location
    }
} finally {
    Remove-Item (Join-Path $DesktopDir "dist\winsetup") -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item (Join-Path $DesktopDir "dist\uninstall") -Recurse -Force -ErrorAction SilentlyContinue
}
