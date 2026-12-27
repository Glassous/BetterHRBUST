# iPhone Duo 概览开合镜头

这是一段单独导入剪辑软件的静音素材。只运行本目录的工作流，不会改动主片的 `index.html`、`plan.json`、分镜或音轨。

| 时间 | 画面 |
| --- | --- |
| 0–0.50 s | 合盖，镜头转正对准铰链 |
| 0.50–2.15 s | 翻盖从 0° 到 90°，外屏与右侧内屏共享投影，右侧导航逐渐露出 |
| 2.15–3.80 s | 由 90° 展至 180°，内屏从中缝向左恢复清晰，概览变为宽屏布局 |
| 3.80–4.80 s | 展开正视，可在此截断、延长或接其他镜头 |
| 4.80–8.10 s | 反向收拢，窄屏概览从内屏右侧连续过渡到外屏 |
| 8.10–8.60 s | 合盖回到首帧姿态 |

## 生成与检查

在 `promo/` 下运行。准备 Node.js 22.12+、Python 3.10+、可建立 OpenGL 3.3 上下文的显卡驱动、Chrome 或 Edge，以及包含 libx264、prores_ks、ffprobe 的 FFmpeg。浏览器路径可用环境变量 `CAPTURE_BROWSER_PATH` 指定。FFmpeg 从 PATH 或 Windows 的 WinGet 安装目录查找。

```sh
npm ci
python -m pip install -r duo/requirements.txt
npm run render:duo
npm run check:duo
```

联动版文件在 `out/duo/linked/`，之前的 `out/duo/` 同名文件保留。重新运行会覆盖同名文件。该目录与 `build/duo/linked/` 缓存按主片惯例不进入 Git，源码和参数保留在 `duo/`。

| 产物 | 用法 |
| --- | --- |
| `iphone-duo.mp4` | H.264，1080×1920，30 fps，BT.709，带深蓝背景和柔影，与主片帧率相同 |
| `iphone-duo-alpha.mov` | ProRes 4444，1080×1920，60 fps，直通 Alpha，透明底。按原速导入或在 30 fps 时间线按 50% 速度使用 |
| `iphone-duo-review.jpg` | 15 格审片图，检查两端画面、翻盖、排版、遮挡和构图 |
| `iphone-duo-handoff.jpg` | 上下两排分别为展开和闭合时最接近 59°、63°、67°、71° 的帧，按角度对齐 |

检查脚本核对编码、时长对应的帧数、帧率、色彩空间和透明像素格式。它解码 MOV 的每帧透明通道并检查边界，空帧或机身触碰画面边缘会报错。脚本还会在 MP4 八个交接帧中检测雪夜背景与浅色卡片区的分界线，比较翻盖和右侧内屏的边界高度，允许误差 3 像素。该检查随当前概览布局和正面机位标定，替换页面或修改视角后，应同步调整 `check_handoff` 的采样位置。字形和遮挡仍需看审片图。

## 内外屏联动原理

参考[掘金文章第 10 节](https://juejin.cn/post/7688737629098999843)。本工程以毫米计算投影，并为概览的动态排版做了调整。

1. 外屏和内屏从同一个网页帧取色。紧凑布局占画布右侧 466 点，完整内屏宽 951 点。展开至 `reflow_degrees` 的起始角度后，卡片和标题才开始重排。
2. `device.vert` 把折弯后的顶点换算到右侧固定机身的坐标系。`render.py` 中的 `ui_frame` 计算外屏靠铰链一侧的投影锚点和玻璃厚度补偿，并将相同的取景范围交给两块屏幕。用于竖版构图的平移发生在透视投影之后。
3. `linkedDisplay` 从距离 400 mm 的正面视点把两块玻璃投到同一平面，按方向和折叠角改变模糊半径与暗部强度。5×5 加权采样将投影范围之外的黑色也纳入过滤，在上下角形成自然暗边。`blur_px` 是以网页纹理像素为单位的模糊半径上限。

## 改镜头或页面

- 直接打开 [dashboard.html](dashboard.html) 并拖动滑块，检查布局从 466×678 到 951×669 点的变化。改文案和卡片样式在 HTML/CSS，改时间、换行和布局轨迹在 `layout(p, inner)`。采集时只截取页面，不会录入滑块。
- [sky.js](sky.js) 参照 [ScenicLandscapeView.swift](../../ios/BetterHRBUST/Features/ScenicLandscapeView.swift) 的冬季夜景、随机种子和渐变，用 Canvas 随容器重画。布局依据 [DashboardView.swift](../../ios/BetterHRBUST/Features/DashboardView.swift) 及 [合盖截图](../../landing/public/screenshots/ios-duo-closed-dashboard-light.png)、[展开截图](../../landing/public/screenshots/ios-duo-open-dashboard-light.png)。默认视频采用网页，保留截图中的示例数据。系统图标用 SVG 近似。Windows 版本使用 Segoe UI 和工程的 `assets/fonts/NotoSansSC-VF.ttf`，字体缺失时由本机字体回退，字形和字距可能不同。
- [shot.json](shot.json) 的 `open` 和 `close` 分别给出开始和结束秒数。`camera` 每行依次是时间、水平旋转角、俯仰角、画面旋转角、每毫米像素数和垂直偏移。改时长时一并调整镜头关键帧。`shutter` 是曝光时长占帧间隔的比例。
- [capture.mjs](capture.mjs) 用 Puppeteer 以 3 倍像素密度输出每个布局。`render.py` 由时间计算开合角和对应的布局进度。两片刚性机身和中间连续弯曲的 OLED 网格见 [model.py](model.py) 与 [device.vert](device.vert)。玻璃、钛金属、镜头孔、屏幕接续和折痕明暗在 [device.frag](device.frag)，背景及透明输出在 [post.frag](post.frag)。
- 外形尺寸参照 [Apple 技术规格](https://www.apple.com/iphone-duo/specs/)，开合顺序和虚实变化参照 [Apple 产品页](https://www.apple.com/iphone-duo/) 的显示屏演示。参考片段没有用于合成。机身细节、转轴曲线、光照和中间布局均为模拟，未使用实机录像或官方 CAD。

## 快速迭代

```sh
# 只检查几个角度，输出 build/duo/linked/秒数.png
python duo/render.py --still 0 1.5 1.9 3.5 5.4 6.9

# 只出 MP4
python duo/render.py

# 已经完整采集 60 fps 网页，只调整材质或相机时可以复用缓存
npm run render:duo -- --reuse-ui

# 需要快速换成别的页面时，可改 shot.json 的 cover 和 inside 路径
# 此模式在交接时共享外屏贴图，之后淡入展开图，不执行网页布局动画
python duo/render.py --screenshots --still 0 1.9 3.5
```

修改网页、字体、开合时间或输出帧率后，重新运行完整命令以更新纹理。单独输出 MP4 时不会更新 MOV，请在核对两个版本之前一起导出。

## 生成主片中的设备镜头

在 `promo/` 下运行 `npm run render:devices`。脚本从 `out/duo/linked/` 读取同一批次的 MP4 和 MOV，缺少任一文件时重新渲染两份。主片使用 MP4 的前 4 秒和 MOV 第 4 秒的透明展开帧。第 7 幕的 [GSAP 时间轴](../compositions/07-multiplatform.html) 在展开停顿时接到透明机身，随后将其缩小至 iPad 的位置。改动开合时间后，请核对 [platforms.py](platforms.py) 的 `hold` 位于展开停顿内，并同步调整第 7 幕的交接时间。

[platforms.py](platforms.py) 中的 `PLATES` 指定六张源图，`SHELLS` 指定机身尺寸、边框和机位。iPhone 18 Pro、小米 18、13 英寸 iPad Pro M5、带灵动岛的 MacBook Pro 和通用 Windows 笔记本共用 [model.py](model.py) 的倒角建模函数。Mac 外观参考 [Apple 的 PROLED XDR 机型](https://www.apple.com/newsroom/2026/10/apple-unveils-groundbreaking-macbook-pro-with-proled-xdr-display/)，画面无芯片型号。Web 和 TUI 的笔记本使用相反的水平视角。

脚本按原图宽高比计算屏幕高度，同步调整机身，保留边框厚度。图片铺满有效显示区，圆角和摄像头由几何模型遮挡。如果高度调整超过 9%，脚本提示重新采集相近比例的截图。终端画面可用 `npm run refresh-assets:tui` 重新生成，按 128 列、36 行网格对齐字符和边框。刷新后再运行 `npm run render:devices`。

六端透明 PNG、展开帧及记录实际屏幕尺寸的 `models.json` 输出到 `assets/screens/devices/`，展开片段写入 `assets/videos/duo-opening.mp4`。整片混音和导出步骤见 [主工程说明](../README.md)。
