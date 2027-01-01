# 桌面端发布体积分析

2026-12-14，单位为十进制 MB。下载量按压缩文件统计，安装占用按文件内容统计，硬链接只计一次，忽略文件系统分配单元。

## 已发布版本与主线的区别

[GitHub v1.9.1](https://github.com/Glassous/BetterHRBUST/releases/tag/v1.9.1) 的 Windows x64 安装版为 46.59 MB，便携 ZIP 为 27.57 MB，Linux amd64 DEB 为 12.74 MB，Android APK 为 17.56 MB。176.83 MB 的 desktop-all.zip 汇总两个架构的 Windows 安装版和便携版、Linux DEB 和 RPM 共八份文件。单机只需下载对应平台的一份。

主线 9f2a1ea 已将桌面节日图片从 4.49 MB 压至 1.40 MB，新增引导图 0.81 MB。Android 的 app/src/main/res 从 v1.8.0 的 0.46 MB 增至 v1.9.1 的 8.44 MB，主线已降至 5.01 MB。这里统计 Git 跟踪的资源文件，无法直接换算 APK 体积。Android release 已启用代码和资源裁剪，本次保留原图和各密度资源。

## 第三轮 · Zstd 压缩与 Windows 安装提速

以 v2.4.0 主线 `dd9e3ebe` 为基线，在 Windows amd64 本机实测（`BetterHRBUST.exe` 26.82 MB、`BetterHRBUSTCLI.exe` 21.49 MB、`SetupStub.exe` 14.17 MB → 14.30 MB）。

| Windows amd64 | 安装包体积 | 负载解压写入（GUI + CLI/TUI + 卸载器） | 停止旧进程 | 创建快捷方式 |
| --- | ---: | ---: | ---: | ---: |
| 改造前（XZ `-6e`，未缓冲串行 + PowerShell / taskkill / CLI 子进程） | 29.58 MB | 137.1 s（2m17s） | 2.17 s | 2.80 s |
| 改造后（Zstd `-19`，256 KB 缓冲 + 3 路并行 + 原生 Win32 / COM / 进程内 PATH） | 30.86 MB（+1.28 MB） | 0.19 s（180–190 ms） | 11.5 ms | 184 ms |

- 原先安装慢的主因是 `setupzip` 将 `archive/zip` 未缓冲的 `SectionReader` 直接传给纯 Go `ulikunitz/xz`，在 Windows 下退化为每字节一次 `ReadAt`（3 次内核系统调用），解压 15.40 MB 压缩数据触发约 1,540 万次 `ReadFile`，耗时超过 2 分钟，同时拖慢 `packsetup` 的打包后校验。
- `packsetup` 现改为 ZIP Method 93（Zstandard）：构建机优先调用 `PATH` 中的 `zstd -19 -T0 -c`，缺失时自动回退至纯 Go `klauspost/compress/zstd`（`SpeedBestCompression`）；安装端使用 256 KB 读写缓冲并以 3 路并发写入主程序、终端入口（CLI/TUI 硬链接）与 `Uninstall.exe`，同时按已写字节平滑刷新进度条。
- `wininstall` 移除了安装/卸载路径中的外部进程依赖：`KillRunning` 改用 Win32 进程快照 API，`CreateShortcuts` 改用原生 COM（`IShellLinkW` + `IPersistFile`），`InstallPath` / `RemovePath` 改为进程内直接更新注册表并广播环境变量变更，且快捷方式、注册表与 PATH 写入在文件落盘后并行执行。
- 卸载防呆升级为「注册安装清单 + 定向卸载」：安装时在卸载注册表项登记 `InstalledFiles`、`InstalledShortcuts`、`InstalledPathScope`；卸载时优先按注册目录与清单严格校验后定向删除（拒绝越界、绝对路径、目录与符号链接，无清单旧版回退固定白名单），同时为静默 `/S /D=` 补齐目录防呆并为 `BETTERHRBUST_DATA_DIR` 清空增加系统/用户目录保护。

## 第二轮 · 共用安装与卸载程序

以第一轮提交 ff2ebd7 为基线。两个架构均使用相同的 2.0.0 版本参数、原生 xz 和 Linux 交叉构建环境。全选安装占用按硬链接可用计算。

| Windows | 安装包 | 全选安装占用 |
| --- | ---: | ---: |
| amd64 | 28.15 MB | 58.10 MB |
| arm64 | 25.03 MB | 52.86 MB |

amd64 相比第一轮安装包再减 4.26 MB（13.1%），全选安装占用增加 0.36 MB。安装与卸载使用同一个 mygo 可执行文件，沿用两套窗口布局及卸载插画，标题栏共用应用图标。安装时从安装包开头复制维护程序，附加卸载标记，生成 Uninstall.exe。该文件也带有安装界面代码，因此比原独立卸载器略大。安装包只需压缩主程序和终端程序。

安装和卸载使用不同的 24 字节尾部记录。卸载入口校验文件名、角色标记、长度及安装位置，避免将损坏或重命名的安装包当作卸载器。标记只用于分派，不提供数字签名。卸载仅移除本应用程序文件，PowerShell 等待卸载器退出后清理自身和空目录。显式选择清空数据的行为保留。

已在临时目录用两个架构的完整安装包验证组件解压、PE 架构、卸载角色、程序内容和原始构建文件逐字节一致。回归测试覆盖错误标记、截断、组件组合和非应用文件保留。Windows 提权、快捷方式、注册表和退出后自删除仍需原生环境验证。

导览图集由播放中的会话持有，结束、提前关闭和切换减少动态效果时释放引用。按 2048 × 1792 × 4 计算，基础像素约 14 MiB，实际回收受 GC 和渲染器缓存影响。假期卡片只解码当前季节图片，展开课表后再构建周次和考试单元格。

## 第一轮 · 同版本对比

Linux amd64，Go 1.27.5，CGO_ENABLED=0，mygo 打包 GUI 和安装、卸载程序，终端用 -trimpath 和 -s -w。Windows 为交叉构建的测量样本，未注入正式发布密钥。旧安装包按原布局重建，使用 zlib Deflate 6 模拟 PowerShell Optimal，压缩器和时间戳会带来小幅差异。

| 项目 | 原体积 | 优化后 | 减少 |
| --- | ---: | ---: | ---: |
| Windows x64 安装包，构建机有 xz | 44.43 | 32.41 | 27.1% |
| Windows x64 安装包，纯 Go 压缩 | 44.43 | 35.73 | 19.6% |
| Windows x64 全选，支持硬链接 | 77.98 | 57.74 | 26.0% |
| Linux amd64 桌面 DEB | 11.05 | 9.01 | 18.4% |
| Linux amd64 独立 CLI DEB | 7.12 | 6.45 | 9.4% |

Windows 原安装程序自身占 12.80 MB。压缩后的 GUI 占 11.09 MB，两个终端程序各占 7.19 MB，图形卸载器占 6.16 MB。GUI 本体解压后为 24.16 MB。mygo 已剥离调试信息。为保留离线安装、同风格安装和卸载界面，仍独立提供图形程序。

## 第一轮 · 打包与验证

- Windows 继续使用 desktop/packaging/windows/build-installer.ps1。packsetup 将 GUI、共用终端和卸载器分项 XZ 压缩，打包后用安装器的解码器读取并校验全部内容。构建机优先使用 PATH 中的 xz，缺少时使用纯 Go。安装机无需外部解压软件。XZ 增加构建时间和解压成本。
- 安装版根据 BetterHRBUSTCLI 与 BetterHRBUSTTUI 文件名选择默认模式。两个都选时优先创建硬链接，不支持时多写一份，实际占用会比界面预估值多约 20 MB。请保留入口名称。便携 ZIP 保留三个独立程序，使用标准 Deflate，优先调用 7-Zip。
- Linux CI 用 packaging/linux/compress-deb.sh 重压 mygo 的 DEB，并逐字节比较解压后的 data.tar。桌面 RPM 仍由 mygo 生成。另行执行 make release-bundle VERSION=2.0.0 可构建含终端的 tar.gz 和独立终端 DEB、RPM。tar 只对内容相同的两个终端入口使用硬链接。
- 已验证 Go 测试、Windows amd64 和 arm64 交叉编译、两种压缩路径的实际负载回读、组件组合和损坏数据处理，以及 Linux 临时目录安装与终端入口。尚未在 Windows 实机执行 PowerShell、提权、升级与卸载，也未在目标发行版通过包管理器安装。未重新构建 Android。
