param(
    [string]$AppVersion = "1.7.0",
    [string]$PackageVersion = "1.7.0",
    [ValidateSet("amd64", "arm64")]
    [string]$Arch = "amd64",
    [string]$OutputDir = "",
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
    $env:MYGO_LDFLAGS = "-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=$AppVersion"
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
    go build -trimpath -ldflags $tuiLdflags -o $TuiExe ./cmd/betterhrbust-tui
    if ($LASTEXITCODE -ne 0) { throw "BetterHRBUSTTUI 构建失败" }
} finally {
    Remove-Item Env:GOOS -ErrorAction SilentlyContinue
    Remove-Item Env:GOARCH -ErrorAction SilentlyContinue
    Pop-Location
}

$PortableZip = Join-Path $OutputDir "BetterHRBUST-$PackageVersion-windows$ArchSuffix-portable.zip"
Write-Host "==> 打包便携版压缩包：$PortableZip"
Compress-Archive -Path $DesktopExe, $CliExe, $TuiExe -DestinationPath $PortableZip -Force

if ($SkipInstaller) {
    Write-Host "==> 已跳过 NSIS 安装包构建（-SkipInstaller）"
    exit 0
}

function Find-MakeNSIS {
    $cmd = Get-Command makensis -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $candidates = @(
        (Join-Path $env:ProgramFiles "NSIS\makensis.exe"),
        (Join-Path ${env:ProgramFiles(x86)} "NSIS\makensis.exe"),
        (Join-Path $env:LOCALAPPDATA "mygo\nsis-3.13\Bin\makensis.exe"),
        (Join-Path $env:LOCALAPPDATA "mygo\nsis-3.13\makensis.exe")
    )
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) {
            return $candidate
        }
    }

    $cacheRoot = Join-Path $env:LOCALAPPDATA "mygo\nsis-3.13"
    $expectedSha = "ba63dffc4410ee89193e1cb5a41989991bd77c61068da17e3156d136b7b0b3d8"
    $urls = @(
        "https://github.com/egoist/mygo/releases/download/nsis-3.13/nsis-3.13.zip",
        "https://downloads.sourceforge.net/project/nsis/NSIS%203/3.13/nsis-3.13.zip"
    )
    $tmpZip = Join-Path ([System.IO.Path]::GetTempPath()) "nsis-3.13-$([Guid]::NewGuid().ToString('N')).zip"
    $downloaded = $false
    foreach ($url in $urls) {
        try {
            Write-Host "==> 下载 NSIS 3.13：$url"
            Invoke-WebRequest -Uri $url -OutFile $tmpZip -UseBasicParsing -TimeoutSec 120
            $actual = (Get-FileHash -Path $tmpZip -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actual -ne $expectedSha) {
                throw "SHA256 校验失败：期望 $expectedSha，实际 $actual"
            }
            $downloaded = $true
            break
        } catch {
            Write-Warning "下载 $url 失败：$($_.Exception.Message)"
        }
    }
    if (-not $downloaded) {
        throw "无法获取 NSIS 3.13（makensis.exe）"
    }

    $unpackTmp = "$cacheRoot.tmp.$([Guid]::NewGuid().ToString('N'))"
    Expand-Archive -Path $tmpZip -DestinationPath $unpackTmp -Force
    Remove-Item $tmpZip -Force -ErrorAction SilentlyContinue
    # 处理解压后带一层 nsis-3.13 子目录的情况
    $entries = @(Get-ChildItem $unpackTmp)
    if ($entries.Count -eq 1 -and $entries[0].PSIsContainer -and (Test-Path (Join-Path $entries[0].FullName "makensis.exe"))) {
        $srcRoot = $entries[0].FullName
    } else {
        $srcRoot = $unpackTmp
    }
    New-Item -ItemType Directory -Force -Path (Split-Path $cacheRoot -Parent) | Out-Null
    if (Test-Path $cacheRoot) { Remove-Item $cacheRoot -Recurse -Force }
    Move-Item $srcRoot $cacheRoot
    if (Test-Path $unpackTmp) { Remove-Item $unpackTmp -Recurse -Force -ErrorAction SilentlyContinue }

    foreach ($p in @((Join-Path $cacheRoot "Bin\makensis.exe"), (Join-Path $cacheRoot "makensis.exe"))) {
        if (Test-Path $p) { return $p }
    }
    throw "NSIS 解压后未找到 makensis.exe"
}

$WorkDir = Join-Path ([System.IO.Path]::GetTempPath()) "betterhrbust-nsis-$([Guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null
try {
    $IconIco = Join-Path $WorkDir "installer.ico"
    Push-Location $DesktopDir
    try {
        go run ./cmd/png2ico -in (Join-Path $DesktopDir "resources\icon.png") -out $IconIco
        if ($LASTEXITCODE -ne 0) { throw "png2ico 生成图标失败" }
    } finally {
        Pop-Location
    }

    # NSIS `Unicode true` 要求脚本文件带 UTF-8 BOM，避免非中文区域 Windows Runner 误按 ANSI 解析中文
    $SrcNsi = Join-Path $PSScriptRoot "installer.nsi"
    $WorkNsi = Join-Path $WorkDir "installer.nsi"
    $utf8Bom = [System.Text.UTF8Encoding]::new($true)
    $nsiContent = [System.IO.File]::ReadAllText($SrcNsi, [System.Text.Encoding]::UTF8)
    [System.IO.File]::WriteAllText($WorkNsi, $nsiContent, $utf8Bom)

    $MakeNSIS = Find-MakeNSIS
    $SetupExe = Join-Path $OutputDir "BetterHRBUST-$PackageVersion-windows$ArchSuffix-setup.exe"
    Write-Host "==> 使用 $MakeNSIS 编译管理员权限安装包：$SetupExe"

    & $MakeNSIS `
        "-V3" `
        "-DAPP_NAME=BetterHRBUST" `
        "-DAPP_ID=edu.hrbust.betterhrbust" `
        "-DAPP_VERSION=$AppVersion" `
        "-DAPP_PUBLISHER=Glassous" `
        "-DARCH=$Arch" `
        "-DOUT_FILE=$SetupExe" `
        "-DDESKTOP_EXE=$DesktopExe" `
        "-DCLI_EXE=$CliExe" `
        "-DTUI_EXE=$TuiExe" `
        "-DICON_FILE=$IconIco" `
        $WorkNsi
    if ($LASTEXITCODE -ne 0) {
        throw "makensis 编译失败，退出码 $LASTEXITCODE"
    }
} finally {
    Remove-Item $WorkDir -Recurse -Force -ErrorAction SilentlyContinue
}
