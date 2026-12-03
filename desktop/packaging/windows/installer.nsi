; BetterHRBUST Windows 安装脚本（支持「给我安装 / 给全部用户安装」双作用域权限墙 + CLI / TUI / PATH 可选组件）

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
  !define APP_VERSION "0.0.0-dev"
!endif
!ifndef APP_PUBLISHER
  !define APP_PUBLISHER "Glassous"
!endif

!define APP_UNINST_KEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_ID}"

Name "${APP_NAME}"
OutFile "${OUT_FILE}"
; 启动阶段保持普通用户权限，「给我安装」绝不弹出 UAC；仅当选择「给全部用户安装」时按需提权重启
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\Programs\${APP_NAME}"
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
!insertmacro DefineHasCmdSwitch "un."

Function ApplyScopeDefaults
  ${If} $InstallScope == "all"
    SetShellVarContext all
    ReadRegStr $0 HKLM "${APP_UNINST_KEY}" "InstallLocation"
    ${If} $0 != ""
      StrCpy $INSTDIR $0
    ${Else}
      StrCpy $INSTDIR "$PROGRAMFILES64\${APP_NAME}"
    ${EndIf}
  ${Else}
    StrCpy $InstallScope "user"
    SetShellVarContext current
    ReadRegStr $0 HKCU "${APP_UNINST_KEY}" "InstallLocation"
    ${If} $0 != ""
      StrCpy $INSTDIR $0
    ${Else}
      StrCpy $INSTDIR "$LOCALAPPDATA\Programs\${APP_NAME}"
    ${EndIf}
  ${EndIf}
FunctionEnd

Function .onInit
  SetRegView 64
  StrCpy $InstallScope "user"
  StrCpy $SkipScopePage "0"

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
    UserInfo::GetAccountType
    Pop $1
    ${If} $1 != "Admin"
      ${If} ${Silent}
        SetErrorLevel 740
        Quit
      ${EndIf}
    ${EndIf}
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

  ; 静默默认走 current-user；交互模式若本机已存在全部用户安装则默认高亮「给全部用户安装」
  ${IfNot} ${Silent}
    ReadRegStr $0 HKLM "${APP_UNINST_KEY}" "InstallLocation"
    ReadRegStr $1 HKCU "${APP_UNINST_KEY}" "InstallLocation"
    ${If} $0 != ""
    ${AndIf} $1 == ""
      StrCpy $InstallScope "all"
    ${EndIf}
  ${EndIf}
  Call ApplyScopeDefaults
FunctionEnd

Function ScopePageCreate
  ${If} $SkipScopePage == "1"
    Abort
  ${EndIf}

  !insertmacro MUI_HEADER_TEXT "选择安装范围" "请选择仅为当前用户安装，或为计算机上的全部用户安装"
  nsDialogs::Create 1018
  Pop $0
  ${If} $0 == error
    Abort
  ${EndIf}

  ${NSD_CreateLabel} 0u 4u 290u 20u "BetterHRBUST 默认推荐为当前用户安装（无需管理员权限）。如需让所有 Windows 账户共享程序与命令行，请选择全部用户安装。"
  Pop $0

  ${NSD_CreateRadioButton} 10u 34u 270u 14u "给我安装（仅当前用户，推荐）"
  Pop $ScopeRadioUser
  ${NSD_AddStyle} $ScopeRadioUser ${WS_GROUP}

  ${NSD_CreateLabel} 24u 50u 260u 22u "安装到 %LOCALAPPDATA%\Programs\${APP_NAME}，不需要 UAC 管理员授权；命令行加入当前用户 PATH。"
  Pop $0

  ${NSD_CreateRadioButton} 10u 82u 270u 14u "给全部用户安装（需要管理员权限）"
  Pop $ScopeRadioAll

  ${NSD_CreateLabel} 24u 98u 260u 22u "安装到 Program Files\${APP_NAME}，点击“下一步”时将触发 UAC 提权并配置系统级 PATH 与快捷方式。"
  Pop $0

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
    Call ApplyScopeDefaults
    UserInfo::GetAccountType
    Pop $1
    ${If} $1 != "Admin"
      System::Call 'shell32::ShellExecuteW(p $HWNDPARENT, w "runas", w "$EXEPATH", w "/ALLUSERS /SKIP_SCOPE", w "", i 1) p .r2'
      IntCmpU $2 32 elevate_failed elevate_failed elevate_ok
      elevate_ok:
        Quit
      elevate_failed:
        MessageBox MB_OK|MB_ICONEXCLAMATION "需要管理员权限才能为全部用户安装。如果您取消了 UAC 授权，请选择「给我安装（仅当前用户）」或重新点击下一步。"
        Abort
    ${EndIf}
  ${Else}
    StrCpy $InstallScope "user"
    Call ApplyScopeDefaults
  ${EndIf}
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
  ${GetFileName} $INSTDIR $0
  StrCmp $0 "${APP_NAME}" done
  ${DirState} $INSTDIR $0
  StrCmp $0 1 0 done
  StrCpy $INSTDIR "$INSTDIR\${APP_NAME}"
  done:
  Pop $0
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
  SetOutPath "$INSTDIR"
  File "${DESKTOP_EXE}"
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
  File "${CLI_EXE}"
SectionEnd

Section "终端界面（BetterHRBUSTTUI.exe）" SecTUI
  SetOutPath "$INSTDIR"
  File "${TUI_EXE}"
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
  StrCpy $InstallScope "user"

  Push "/ALLUSERS"
  Call un.HasCmdSwitch
  Pop $0
  ReadRegStr $1 HKLM "${APP_UNINST_KEY}" "InstallLocation"
  ReadRegStr $2 HKCU "${APP_UNINST_KEY}" "InstallLocation"

  ${If} $0 == "1"
    StrCpy $InstallScope "all"
  ${ElseIf} $1 != ""
  ${AndIf} $1 == $INSTDIR
    StrCpy $InstallScope "all"
  ${ElseIf} $1 != ""
  ${AndIf} $2 == ""
    StrCpy $InstallScope "all"
  ${EndIf}

  ${If} $InstallScope == "all"
    SetShellVarContext all
    UserInfo::GetAccountType
    Pop $3
    ${If} $3 != "Admin"
      ${If} $0 == "1"
        ; 避免提权后依旧不是管理员时死循环
        MessageBox MB_OK|MB_ICONSTOP "卸载全部用户安装的 BetterHRBUST 需要管理员权限。"
        Abort
      ${EndIf}
      System::Call 'shell32::ShellExecuteW(p $HWNDPARENT, w "runas", w "$EXEPATH", w "/ALLUSERS", w "", i 1) p .r4'
      IntCmpU $4 32 un_elevate_failed un_elevate_failed un_elevate_ok
      un_elevate_ok:
        Quit
      un_elevate_failed:
        MessageBox MB_OK|MB_ICONSTOP "需要管理员权限才能卸载全部用户安装的 ${APP_NAME}。"
        Abort
    ${EndIf}
  ${Else}
    SetShellVarContext current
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
