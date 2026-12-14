# 桌面端发布体积分析

2026-12-14，单位为十进制 MB。下载量按压缩文件统计，安装占用按文件内容统计，硬链接只计一次，忽略文件系统分配单元。

## 已发布版本与主线的区别

[GitHub v1.9.1](https://github.com/Glassous/BetterHRBUST/releases/tag/v1.9.1) 的 Windows x64 安装版为 46.59 MB，便携 ZIP 为 27.57 MB，Linux amd64 DEB 为 12.74 MB，Android APK 为 17.56 MB。176.83 MB 的 desktop-all.zip 汇总两个架构的 Windows 安装版和便携版、Linux DEB 和 RPM 共八份文件。单机只需下载对应平台的一份。

主线 9f2a1ea 已将桌面节日图片从 4.49 MB 压至 1.40 MB，新增引导图 0.81 MB。Android 的 app/src/main/res 从 v1.8.0 的 0.46 MB 增至 v1.9.1 的 8.44 MB，主线已降至 5.01 MB。这里统计 Git 跟踪的资源文件，无法直接换算 APK 体积。Android release 已启用代码和资源裁剪，本次保留原图和各密度资源。

## 同版本对比

Linux amd64，Go 1.27.5，CGO_ENABLED=0，mygo 打包 GUI 和安装、卸载程序，终端用 -trimpath 和 -s -w。Windows 为交叉构建的测量样本，未注入正式发布密钥。旧安装包按原布局重建，使用 zlib Deflate 6 模拟 PowerShell Optimal，压缩器和时间戳会带来小幅差异。

| 项目 | 原体积 | 优化后 | 减少 |
| --- | ---: | ---: | ---: |
| Windows x64 安装包，构建机有 xz | 44.43 | 32.41 | 27.1% |
| Windows x64 安装包，纯 Go 压缩 | 44.43 | 35.73 | 19.6% |
| Windows x64 全选，支持硬链接 | 77.98 | 57.74 | 26.0% |
| Linux amd64 桌面 DEB | 11.05 | 9.01 | 18.4% |
| Linux amd64 独立 CLI DEB | 7.12 | 6.45 | 9.4% |

Windows 原安装程序自身占 12.80 MB。压缩后的 GUI 占 11.09 MB，两个终端程序各占 7.19 MB，图形卸载器占 6.16 MB。GUI 本体解压后为 24.16 MB。mygo 已剥离调试信息。为保留离线安装、同风格安装和卸载界面，仍独立提供图形程序。

## 打包与验证

- Windows 继续使用 desktop/packaging/windows/build-installer.ps1。packsetup 将 GUI、共用终端和卸载器分项 XZ 压缩，打包后用安装器的解码器读取并校验全部内容。构建机优先使用 PATH 中的 xz，缺少时使用纯 Go。安装机无需外部解压软件。XZ 增加构建时间和解压成本。
- 安装版根据 BetterHRBUSTCLI 与 BetterHRBUSTTUI 文件名选择默认模式。两个都选时优先创建硬链接，不支持时多写一份，实际占用会比界面预估值多约 20 MB。请保留入口名称。便携 ZIP 保留三个独立程序，使用标准 Deflate，优先调用 7-Zip。
- Linux CI 用 packaging/linux/compress-deb.sh 重压 mygo 的 DEB，并逐字节比较解压后的 data.tar。桌面 RPM 仍由 mygo 生成。另行执行 make release-bundle VERSION=2.0.0 可构建含终端的 tar.gz 和独立终端 DEB、RPM。tar 只对内容相同的两个终端入口使用硬链接。
- 已验证 Go 测试、Windows amd64 和 arm64 交叉编译、两种压缩路径的实际负载回读、组件组合和损坏数据处理，以及 Linux 临时目录安装与终端入口。尚未在 Windows 实机执行 PowerShell、提权、升级与卸载，也未在目标发行版通过包管理器安装。未重新构建 Android。
