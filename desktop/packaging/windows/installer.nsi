; BetterHRBUST Windows 安装脚本（全程管理员权限运行，可选择「仅当前用户 / 全部用户」安装范围 + CLI / TUI / PATH 可选组件）

Unicode true
ManifestDPIAware true
SetCompressor /SOLID lzma

!ifndef APP_NAME
  !define APP_NAME "BetterHRBUST"
!endif
!ifndef APP_ID
  !define APP_ID "edu.hrbust.betterhrbust"
!endif
!ifndef APP_VERSION
  !define APP_VERSION "1.7.0"
!endif
!ifndef APP_PUBLISHER
  !define APP_PUBLISHER "Glassous"
!endif

!define APP_UNINST_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_ID}"

Name "${APP_NAME}"
OutFile "${OUT_FILE}"
; 安装器与卸载器一律以管理员权限运行：进入即触发 UAC，这样即使选择「仅当前用户」安装，
; 也具备结束残留进程、覆盖被占用文件的权限，不会出现「无法打开要写入的文件」。
RequestExecutionLevel admin
InstallDir "$PROGRAMFILES64\${APP_NAME}"
BrandingText " "

!define MUI_ICON "${ICON_FILE}"
!define MUI_UNICON "${ICON_FILE}"
!define MUI_ABORTWARNING
!define MUI_COMPONENTSPAGE_SMALLDESC

!define MUI_FINISHPAGE_RUN "$INSTDIR\BetterHRBUST.exe"
!define MUI_FINISHPAGE_SHOWREADME ""
!define MUI_FINISHPAGE_SHOWREADME_NOTCHECKED
!define MUI_FINISHPAGE_SHOWREADME_TEXT "创建桌面快捷方式"
!define MUI_FINISHPAGE_SHOWREADME_FUNCTION CreateDesktopShortcut

!include "MUI2.nsh"
!include "FileFunc.nsh"
!include "LogicLib.nsh"
!include "nsDialogs.nsh"
!include "Sections.nsh"
!include "WinMessages.nsh"

Var InstallScope
Var SkipScopePage
Var ScopeRadioUser
Var ScopeRadioAll
Var UserDirText
Var AllDirText
Var TauriUninstallExe
Var TauriInstallDir
Var TauriScope

; 页面顺序：欢迎 → 安装范围（权限墙） → 可选组件 → 安装目录 → 安装进度 → 完成
!insertmacro MUI_PAGE_WELCOME
Page custom ScopePageCreate ScopePageLeave
!insertmacro MUI_PAGE_COMPONENTS
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "SimpChinese"
!insertmacro MUI_LANGUAGE "English"

; 安装与卸载共享的命令行参数开关检测（内置指令，不依赖额外插件或 un.GetParameters）
!macro DefineHasCmdSwitch un
Function ${un}HasCmdSwitch
  Exch $0
  Push $1
  Push $2
  Push $3
  Push $4
  Push $5
  StrCpy $1 $CMDLINE
  StrLen $2 $0
  StrLen $3 $1
  StrCpy $4 0
  loop:
    IntCmp $4 $3 not_found not_found
    StrCpy $5 $1 $2 $4
    StrCmp $5 $0 found
    IntOp $4 $4 + 1
    Goto loop
  found:
    StrCpy $0 "1"
    Goto done
  not_found:
    StrCpy $0 "0"
  done:
  Pop $5
  Pop $4
  Pop $3
  Pop $2
  Pop $1
  Exch $0
FunctionEnd
!macroend
!insertmacro DefineHasCmdSwitch ""

Function ExtractExeFromReg
  Exch $0
  Push $1
  Push $2
  ${If} $0 != ""
    StrCpy $1 $0 1
    ${If} $1 == '"'
      StrCpy $0 $0 "" 1
      StrCpy $1 0
      StrLen $2 $0
      loop_quote:
        IntCmp $1 $2 done_quote done_quote
        Push $3
        StrCpy $3 $0 1 $1
        ${If} $3 == '"'
          Pop $3
          StrCpy $0 $0 $1
          Goto done_quote
        ${EndIf}
        Pop $3
        IntOp $1 $1 + 1
        Goto loop_quote
      done_quote:
    ${EndIf}
  ${EndIf}
  Pop $2
  Pop $1
  Exch $0
FunctionEnd

Function TrimTrailingSlash
  Exch $0
  Push $1
  StrLen $1 $0
  ${If} $1 > 3
    IntOp $1 $1 - 1
    StrCpy $1 $0 1 $1
    ${If} $1 == "\"
      StrCpy $0 $0 -1
    ${EndIf}
  ${EndIf}
  Pop $1
  Exch $0
FunctionEnd

; 探测旧版 Tauri 安装（HKCU / HKLM 64/32 位 Uninstall\BetterHRBUST，以及默认目录兜底）
Function DetectLegacyTauri
  StrCpy $TauriUninstallExe ""
  StrCpy $TauriInstallDir ""
  StrCpy $TauriScope ""

  ; 1. 先查 HKCU（Tauri 默认 currentUser 安装）
  ReadRegStr $0 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "UninstallString"
  ${If} $0 != ""
    Push $0
    Call ExtractExeFromReg
    Pop $0
    ${If} $0 != ""
    ${AndIf} ${FileExists} "$0"
      StrCpy $TauriUninstallExe $0
      StrCpy $TauriScope "user"
      ReadRegStr $1 HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "InstallLocation"
      ${If} $1 == ""
        ${GetParent} "$0" $1
      ${EndIf}
      Push $1
      Call TrimTrailingSlash
      Pop $TauriInstallDir
      Return
    ${EndIf}
  ${EndIf}

  ; 2. 再查 HKLM（64 位视图与 32 位兼容视图）
  ReadRegStr $0 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "UninstallString"
  ${If} $0 != ""
    Push $0
    Call ExtractExeFromReg
    Pop $0
    ${If} $0 != ""
    ${AndIf} ${FileExists} "$0"
      StrCpy $TauriUninstallExe $0
      StrCpy $TauriScope "all"
      ReadRegStr $1 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "InstallLocation"
      ${If} $1 == ""
        ${GetParent} "$0" $1
      ${EndIf}
      Push $1
      Call TrimTrailingSlash
      Pop $TauriInstallDir
      Return
    ${EndIf}
  ${EndIf}

  SetRegView 32
  ReadRegStr $0 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "UninstallString"
  ReadRegStr $1 HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "InstallLocation"
  SetRegView 64
  ${If} $0 != ""
    Push $0
    Call ExtractExeFromReg
    Pop $0
    ${If} $0 != ""
    ${AndIf} ${FileExists} "$0"
      StrCpy $TauriUninstallExe $0
      StrCpy $TauriScope "all"
      ${If} $1 == ""
        ${GetParent} "$0" $1
      ${EndIf}
      Push $1
      Call TrimTrailingSlash
      Pop $TauriInstallDir
      Return
    ${EndIf}
  ${EndIf}

  ; 3. 默认路径兜底：Tauri 默认写在 %LOCALAPPDATA%\BetterHRBUST\uninstall.exe
  ${If} ${FileExists} "$LOCALAPPDATA\${APP_NAME}\uninstall.exe"
    StrCpy $TauriUninstallExe "$LOCALAPPDATA\${APP_NAME}\uninstall.exe"
    StrCpy $TauriInstallDir "$LOCALAPPDATA\${APP_NAME}"
    StrCpy $TauriScope "user"
  ${EndIf}
FunctionEnd

Function ApplyScopeDefaults
  ${If} $InstallScope == "all"
    SetShellVarContext all
    ReadRegStr $0 HKLM "${APP_UNINST_KEY}" "InstallLocation"
    ${If} $0 != ""
      StrCpy $INSTDIR $0
    ${ElseIf} $TauriInstallDir != ""
    ${AndIf} $TauriScope == "all"
      StrCpy $INSTDIR $TauriInstallDir
    ${Else}
      StrCpy $INSTDIR "$PROGRAMFILES64\${APP_NAME}"
    ${EndIf}
  ${Else}
    StrCpy $InstallScope "user"
    SetShellVarContext current
    ReadRegStr $0 HKCU "${APP_UNINST_KEY}" "InstallLocation"
    ${If} $0 != ""
      StrCpy $INSTDIR $0
    ${ElseIf} $TauriInstallDir != ""
    ${AndIf} $TauriScope != "all"
      StrCpy $INSTDIR $TauriInstallDir
    ${Else}
      StrCpy $INSTDIR "$LOCALAPPDATA\Programs\${APP_NAME}"
    ${EndIf}
  ${EndIf}
FunctionEnd

Function .onInit
  SetRegView 64
  StrCpy $InstallScope "user"
  StrCpy $SkipScopePage "0"
  Call DetectLegacyTauri

  Push "/SKIP_SCOPE"
  Call HasCmdSwitch
  Pop $0
  ${If} $0 == "1"
    StrCpy $SkipScopePage "1"
  ${EndIf}

  Push "/ALLUSERS"
  Call HasCmdSwitch
  Pop $0
  ${If} $0 == "1"
    StrCpy $InstallScope "all"
    Call ApplyScopeDefaults
    Return
  ${EndIf}

  Push "/CURRENTUSER"
  Call HasCmdSwitch
  Pop $0
  ${If} $0 == "1"
    StrCpy $InstallScope "user"
    Call ApplyScopeDefaults
    Return
  ${EndIf}

  ; 升级/重装默认沿用已有安装：优先既有「全部用户」安装，其次「仅当前用户」安装；
  ; 两者都不存在时回退推荐项「仅当前用户」。沿用后 ApplyScopeDefaults 会套用注册表记录的安装目录。
  ReadRegStr $0 HKLM "${APP_UNINST_KEY}" "InstallLocation"
  ${If} $0 != ""
    StrCpy $InstallScope "all"
  ${ElseIf} $TauriScope == "all"
    StrCpy $InstallScope "all"
  ${Else}
    StrCpy $InstallScope "user"
  ${EndIf}
  Call ApplyScopeDefaults
FunctionEnd

Function ScopePageCreate
  ${If} $SkipScopePage == "1"
    Abort
  ${EndIf}

  !insertmacro MUI_HEADER_TEXT "选择安装范围" "安装器已获得管理员授权；升级时会沿用已有安装位置并就地覆盖"

  nsDialogs::Create 1018
  Pop $0
  ${If} $0 == error
    Abort
  ${EndIf}

  ; 提前解析两种范围各自的落地目录，供页面展示（已装过则显示原目录）
  ReadRegStr $UserDirText HKCU "${APP_UNINST_KEY}" "InstallLocation"
  ${If} $UserDirText == ""
    StrCpy $UserDirText "$LOCALAPPDATA\Programs\${APP_NAME}"
  ${EndIf}
  ReadRegStr $AllDirText HKLM "${APP_UNINST_KEY}" "InstallLocation"
  ${If} $AllDirText == ""
    StrCpy $AllDirText "$PROGRAMFILES64\${APP_NAME}"
  ${EndIf}

  ${NSD_CreateLabel} 0u 4u 290u 20u "升级或重新安装会直接覆盖已有安装，无需先卸载旧版本。"
  Pop $0

  ${NSD_CreateRadioButton} 10u 30u 270u 14u "给我安装（仅当前用户）"
  Pop $ScopeRadioUser
  ${NSD_AddStyle} $ScopeRadioUser ${WS_GROUP}
  ${NSD_CreateLabel} 24u 46u 260u 22u "安装到 $UserDirText；命令行加入当前用户 PATH。"
  Pop $0

  ${NSD_CreateRadioButton} 10u 76u 270u 14u "给全部用户安装"
  Pop $ScopeRadioAll
  ${NSD_CreateLabel} 24u 92u 260u 22u "安装到 $AllDirText；配置系统级 PATH 与公共快捷方式。"
  Pop $0

  ${If} $TauriInstallDir != ""
    ${NSD_CreateLabel} 0u 122u 290u 16u "检测到旧版 Tauri 安装（$TauriInstallDir），安装时会自动卸载旧版并保留登录数据。"
    Pop $0
  ${EndIf}

  ${If} $InstallScope == "all"
    ${NSD_Check} $ScopeRadioAll
  ${Else}
    ${NSD_Check} $ScopeRadioUser
  ${EndIf}

  nsDialogs::Show
FunctionEnd

Function ScopePageLeave
  ${NSD_GetState} $ScopeRadioAll $0
  ${If} $0 == ${BST_CHECKED}
    StrCpy $InstallScope "all"
  ${Else}
    StrCpy $InstallScope "user"
  ${EndIf}
  ; 安装器本身已是管理员权限，切换范围只需要重算落地目录
  Call ApplyScopeDefaults
FunctionEnd

; 目录安全保护：避免用户误选公共上级目录导致卸载误删同级文件
Function OwnFolder
  Push $0
  ${If} $InstallScope == "all"
    ReadRegStr $0 HKLM "${APP_UNINST_KEY}" "InstallLocation"
  ${Else}
    ReadRegStr $0 HKCU "${APP_UNINST_KEY}" "InstallLocation"
  ${EndIf}
  StrCmp $0 $INSTDIR done
  ${If} $TauriInstallDir != ""
    StrCmp $TauriInstallDir $INSTDIR done
  ${EndIf}
  ${GetFileName} $INSTDIR $0
  StrCmp $0 "${APP_NAME}" done
  ${DirState} $INSTDIR $0
  StrCmp $0 1 0 done
  StrCpy $INSTDIR "$INSTDIR\${APP_NAME}"
  done:
  Pop $0
FunctionEnd

; 同步执行旧版 Tauri 卸载程序（_?= 保证等待卸载彻底完成后再覆盖安装同目录）
Function UninstallLegacyTauri
  ${If} $TauriUninstallExe == ""
  ${OrIfNot} ${FileExists} "$TauriUninstallExe"
    Return
  ${EndIf}

  DetailPrint "检测到旧版 Tauri 安装（$TauriInstallDir），正在先执行卸载（保留个人缓存数据）..."
  ClearErrors
  ${If} $TauriScope == "all"
    UserInfo::GetAccountType
    Pop $1
    ${If} $1 == "Admin"
      ExecWait '"$TauriUninstallExe" /S _?=$TauriInstallDir' $0
    ${Else}
      ExecShellWait "runas" "$TauriUninstallExe" "/S _?=$TauriInstallDir" SW_SHOWNORMAL
    ${EndIf}
  ${Else}
    ExecWait '"$TauriUninstallExe" /S _?=$TauriInstallDir' $0
  ${EndIf}

  Sleep 300
  Delete "$TauriUninstallExe"
  ${If} $TauriInstallDir != ""
  ${AndIf} $TauriInstallDir != $INSTDIR
    RMDir "$TauriInstallDir"
  ${EndIf}
  StrCpy $TauriUninstallExe ""
FunctionEnd

; 结束正在从安装目录运行的 BetterHRBUST / CLI / TUI 进程
!macro DefineCloseApp un
Function ${un}CloseApp
  Exch $0
  Push $1
  Push $2
  StrCpy $1 "$WINDIR\Sysnative\WindowsPowerShell\v1.0\powershell.exe"
  IfFileExists $1 +2
  StrCpy $1 "$SYSDIR\WindowsPowerShell\v1.0\powershell.exe"
  IfFileExists $1 0 done

  InitPluginsDir
  FileOpen $2 "$PLUGINSDIR\close-app.ps1" w
  FileWrite $2 "$$ErrorActionPreference = 'SilentlyContinue'$\r$\n"
  FileWrite $2 "$$dir = $$env:MYGO_APP_DIR.TrimEnd('\') + '\'$\r$\n"
  FileWrite $2 "$$installer = (Get-CimInstance Win32_Process -Filter $\"ProcessId=$$PID$\").ParentProcessId$\r$\n"
  FileWrite $2 "function Get-AppProcess {$\r$\n"
  FileWrite $2 "  @(Get-CimInstance Win32_Process | Where-Object { $$_.ExecutablePath -and $$_.ProcessId -ne $$PID -and $$_.ProcessId -ne $$installer -and $$_.ExecutablePath.StartsWith($$dir, [StringComparison]::OrdinalIgnoreCase) } | ForEach-Object { Get-Process -Id $$_.ProcessId })$\r$\n"
  FileWrite $2 "}$\r$\n"
  FileWrite $2 "$$running = Get-AppProcess$\r$\n"
  FileWrite $2 "if ($$running.Count -eq 0) { exit 0 }$\r$\n"
  FileWrite $2 "if ($$env:MYGO_APP_CHECK -eq '1') { exit 2 }$\r$\n"
  FileWrite $2 "foreach ($$p in $$running) { [void]$$p.CloseMainWindow() }$\r$\n"
  FileWrite $2 "$$deadline = (Get-Date).AddSeconds(10)$\r$\n"
  FileWrite $2 "foreach ($$p in $$running) { $$left = [int]($$deadline - (Get-Date)).TotalMilliseconds; if ($$left -lt 0) { $$left = 0 }; [void]$$p.WaitForExit($$left) }$\r$\n"
  FileWrite $2 "$$running = @(Get-AppProcess)$\r$\n"
  FileWrite $2 "if ($$running.Count -eq 0) { exit 0 }$\r$\n"
  FileWrite $2 "$$running | Stop-Process -Force$\r$\n"
  FileWrite $2 "$$deadline = (Get-Date).AddSeconds(10)$\r$\n"
  FileWrite $2 "foreach ($$p in $$running) { $$left = [int]($$deadline - (Get-Date)).TotalMilliseconds; if ($$left -lt 0) { $$left = 0 }; [void]$$p.WaitForExit($$left) }$\r$\n"
  FileWrite $2 "if (@(Get-AppProcess).Count -gt 0) { exit 1 }$\r$\n"
  FileWrite $2 "exit 0$\r$\n"
  FileClose $2

  System::Call 'Kernel32::SetEnvironmentVariable(t "MYGO_APP_SCRIPT", t "$PLUGINSDIR\close-app.ps1")'
  System::Call 'Kernel32::SetEnvironmentVariable(t "MYGO_APP_DIR", t r0)'

  IfSilent close
  System::Call 'Kernel32::SetEnvironmentVariable(t "MYGO_APP_CHECK", t "1")'
  nsExec::Exec '"$1" -NoProfile -NonInteractive -ExecutionPolicy Bypass -Command "& ([scriptblock]::Create([IO.File]::ReadAllText($$env:MYGO_APP_SCRIPT)))"'
  Pop $2
  System::Call 'Kernel32::SetEnvironmentVariable(t "MYGO_APP_CHECK", t "")'
  StrCmp $2 "2" 0 done
  MessageBox MB_OKCANCEL|MB_ICONEXCLAMATION "${APP_NAME} 或命令行工具正在运行，是否自动关闭并继续？" IDOK close
  Abort

  close:
  nsExec::Exec '"$1" -NoProfile -NonInteractive -ExecutionPolicy Bypass -Command "& ([scriptblock]::Create([IO.File]::ReadAllText($$env:MYGO_APP_SCRIPT)))"'
  Pop $2
  StrCmp $2 "1" 0 done
  MessageBox MB_OK|MB_ICONSTOP "${APP_NAME} 仍在运行，请手动关闭后重试。" /SD IDOK
  SetErrorLevel 2
  Quit

  done:
  ; 管理员权限兜底：强制结束仍占用安装目录的实例，避免出现「无法打开要写入的文件」
  nsExec::ExecToLog 'taskkill /IM BetterHRBUST.exe /T /F'
  nsExec::ExecToLog 'taskkill /IM BetterHRBUSTCLI.exe /T /F'
  nsExec::ExecToLog 'taskkill /IM BetterHRBUSTTUI.exe /T /F'
  Sleep 500
  Pop $2
  Pop $1
  Pop $0
FunctionEnd
!macroend
!insertmacro DefineCloseApp ""
!insertmacro DefineCloseApp "un."

Function CreateDesktopShortcut
  SetOutPath "$INSTDIR"
  CreateShortCut "$DESKTOP\${APP_NAME}.lnk" "$INSTDIR\BetterHRBUST.exe"
FunctionEnd

Section "桌面应用（BetterHRBUST 图形界面）" SecDesktop
  SectionIn RO
  Call OwnFolder
  Push "$INSTDIR"
  Call CloseApp
  ${If} $TauriInstallDir != ""
  ${AndIf} $TauriInstallDir != $INSTDIR
    Push "$TauriInstallDir"
    Call CloseApp
  ${EndIf}
  Call UninstallLegacyTauri
  SetOutPath "$INSTDIR"

  ; 文件可能被残留进程或杀毒软件短暂占用：失败时强制结束进程并重试，避免弹出 NTFS 写入错误框
  ClearErrors
  File /nonfatal "${DESKTOP_EXE}"
  IfErrors 0 desktop_exe_ready
    Push "$INSTDIR"
    Call CloseApp
    Sleep 800
    ClearErrors
    File /nonfatal "${DESKTOP_EXE}"
    IfErrors 0 desktop_exe_ready
      MessageBox MB_RETRYCANCEL|MB_ICONSTOP "无法写入 $INSTDIR\BetterHRBUST.exe：文件被占用或访问被拒绝。请关闭正在运行的程序后点击「重试」。" IDRETRY desktop_exe_retry
      Abort
    desktop_exe_retry:
      ClearErrors
      File /nonfatal "${DESKTOP_EXE}"
      IfErrors 0 desktop_exe_ready
      MessageBox MB_OK|MB_ICONSTOP "仍然无法写入 $INSTDIR。请重启系统后再次运行安装程序。"
      Abort
  desktop_exe_ready:

  WriteUninstaller "$INSTDIR\Uninstall.exe"

  CreateShortCut "$SMPROGRAMS\${APP_NAME}.lnk" "$INSTDIR\BetterHRBUST.exe"

  ${If} $InstallScope == "all"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "DisplayName" "${APP_NAME}"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "DisplayVersion" "${APP_VERSION}"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "DisplayIcon" "$INSTDIR\BetterHRBUST.exe"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "Publisher" "${APP_PUBLISHER}"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "InstallScope" "all"
    WriteRegStr HKLM "${APP_UNINST_KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
    WriteRegStr HKLM "${APP_UNINST_KEY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
    WriteRegDWORD HKLM "${APP_UNINST_KEY}" "NoModify" 1
    WriteRegDWORD HKLM "${APP_UNINST_KEY}" "NoRepair" 1
  ${Else}
    WriteRegStr HKCU "${APP_UNINST_KEY}" "DisplayName" "${APP_NAME}"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "DisplayVersion" "${APP_VERSION}"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "DisplayIcon" "$INSTDIR\BetterHRBUST.exe"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "Publisher" "${APP_PUBLISHER}"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "InstallScope" "user"
    WriteRegStr HKCU "${APP_UNINST_KEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
    WriteRegStr HKCU "${APP_UNINST_KEY}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
    WriteRegDWORD HKCU "${APP_UNINST_KEY}" "NoModify" 1
    WriteRegDWORD HKCU "${APP_UNINST_KEY}" "NoRepair" 1
  ${EndIf}
SectionEnd

Section "命令行工具（BetterHRBUSTCLI.exe）" SecCLI
  SetOutPath "$INSTDIR"
  ClearErrors
  File /nonfatal "${CLI_EXE}"
  IfErrors 0 cli_ready
    nsExec::ExecToLog 'taskkill /IM BetterHRBUSTCLI.exe /T /F'
    Sleep 500
    ClearErrors
    File /nonfatal "${CLI_EXE}"
    IfErrors 0 cli_ready
      MessageBox MB_OK|MB_ICONEXCLAMATION "无法写入 $INSTDIR\BetterHRBUSTCLI.exe，请关闭正在使用的命令行窗口后重新安装。" /SD IDOK
  cli_ready:
SectionEnd

Section "终端界面（BetterHRBUSTTUI.exe）" SecTUI
  SetOutPath "$INSTDIR"
  ClearErrors
  File /nonfatal "${TUI_EXE}"
  IfErrors 0 tui_ready
    nsExec::ExecToLog 'taskkill /IM BetterHRBUSTTUI.exe /T /F'
    Sleep 500
    ClearErrors
    File /nonfatal "${TUI_EXE}"
    IfErrors 0 tui_ready
      MessageBox MB_OK|MB_ICONEXCLAMATION "无法写入 $INSTDIR\BetterHRBUSTTUI.exe，请关闭正在使用的终端窗口后重新安装。" /SD IDOK
  tui_ready:
SectionEnd

Section "将命令工具添加到 PATH 环境变量" SecPath
  ${If} $InstallScope == "all"
    StrCpy $0 "machine"
  ${Else}
    StrCpy $0 "user"
  ${EndIf}

  ${If} ${FileExists} "$INSTDIR\BetterHRBUSTCLI.exe"
    nsExec::ExecToLog '"$INSTDIR\BetterHRBUSTCLI.exe" path --install --scope $0 --dir "$INSTDIR"'
  ${ElseIf} ${FileExists} "$INSTDIR\BetterHRBUSTTUI.exe"
    nsExec::ExecToLog '"$INSTDIR\BetterHRBUSTTUI.exe" path --install --scope $0 --dir "$INSTDIR"'
  ${EndIf}
SectionEnd

; 若用户取消勾选某些可选组件并覆盖升级安装，清理取消选择的可执行文件
Section -CleanupUnselected
  ${IfNot} ${SectionIsSelected} ${SecCLI}
    Delete "$INSTDIR\BetterHRBUSTCLI.exe"
  ${EndIf}
  ${IfNot} ${SectionIsSelected} ${SecTUI}
    Delete "$INSTDIR\BetterHRBUSTTUI.exe"
  ${EndIf}
SectionEnd

Function .onSelChange
  ${If} ${SectionIsSelected} ${SecCLI}
  ${OrIf} ${SectionIsSelected} ${SecTUI}
    !insertmacro ClearSectionFlag ${SecPath} ${SF_RO}
  ${Else}
    !insertmacro UnselectSection ${SecPath}
    !insertmacro SetSectionFlag ${SecPath} ${SF_RO}
  ${EndIf}
FunctionEnd

!insertmacro MUI_FUNCTION_DESCRIPTION_BEGIN
  !insertmacro MUI_DESCRIPTION_TEXT ${SecDesktop} "必选：BetterHRBUST 原生桌面图形界面应用，包含全部教务查询、课表与桌面登录功能。"
  !insertmacro MUI_DESCRIPTION_TEXT ${SecCLI} "可选：安装 BetterHRBUSTCLI.exe 命令行工具，支持文本表格、--json 输出、sync 与内嵌 tui 子命令。"
  !insertmacro MUI_DESCRIPTION_TEXT ${SecTUI} "可选：安装 BetterHRBUSTTUI.exe 全屏交互式终端界面（亦支持所有 CLI 子命令）。"
  !insertmacro MUI_DESCRIPTION_TEXT ${SecPath} "可选：使用 32767 字符安全注册表写入把安装目录加入用户或系统 PATH（不会截断原有 PATH）。"
!insertmacro MUI_FUNCTION_DESCRIPTION_END

Function un.onInit
  SetRegView 64
  ; 卸载器 manifest 同样要求管理员权限，直接按注册表记录作用域处理，无需二次提权
  ReadRegStr $1 HKLM "${APP_UNINST_KEY}" "InstallLocation"
  ReadRegStr $2 HKCU "${APP_UNINST_KEY}" "InstallLocation"

  ${If} $1 != ""
    StrCpy $InstallScope "all"
    SetShellVarContext all
    StrCpy $INSTDIR $1
  ${ElseIf} $2 != ""
    StrCpy $InstallScope "user"
    SetShellVarContext current
    StrCpy $INSTDIR $2
  ${Else}
    StrCpy $InstallScope "all"
    SetShellVarContext all
  ${EndIf}
FunctionEnd

Function un.DeleteShortcut
  Exch $0
  Push $1
  StrCpy $1 50
  retry:
    ClearErrors
    Delete $0
    IfErrors 0 done
    IntOp $1 $1 - 1
    IntCmp $1 0 done
    Sleep 100
    Goto retry
  done:
  Pop $1
  Pop $0
FunctionEnd

Section "Uninstall"
  Push "$INSTDIR"
  Call un.CloseApp

  ${If} $InstallScope == "all"
    StrCpy $0 "machine"
  ${Else}
    StrCpy $0 "user"
  ${EndIf}

  ${If} ${FileExists} "$INSTDIR\BetterHRBUSTCLI.exe"
    nsExec::ExecToLog '"$INSTDIR\BetterHRBUSTCLI.exe" path --uninstall --scope $0 --dir "$INSTDIR"'
  ${ElseIf} ${FileExists} "$INSTDIR\BetterHRBUSTTUI.exe"
    nsExec::ExecToLog '"$INSTDIR\BetterHRBUSTTUI.exe" path --uninstall --scope $0 --dir "$INSTDIR"'
  ${EndIf}

  Push "$SMPROGRAMS\${APP_NAME}.lnk"
  Call un.DeleteShortcut
  Push "$DESKTOP\${APP_NAME}.lnk"
  Call un.DeleteShortcut

  ${If} $InstallScope == "all"
    DeleteRegKey HKLM "${APP_UNINST_KEY}"
  ${Else}
    DeleteRegKey HKCU "${APP_UNINST_KEY}"
  ${EndIf}

  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "${APP_ID}"
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run" "${APP_ID}"

  RMDir /r "$INSTDIR"
SectionEnd
