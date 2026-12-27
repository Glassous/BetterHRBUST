# promo · BetterHRBUST 宣传片制作工作流

独立于主业务代码的宣传片制作工程（与 `poster/` 同级，不触发任何 GitHub Actions CI 工作流）。
融合 **HyperFrames**（HTML/CSS/GSAP 确定性渲染与 Studio 时间轴预览）、**归藏 Product Video Skill**（中文产品宣传片导演规范、原创编曲与闪避混音、联系表审片）与 **Remotion 最佳实践**（弹簧曲线与字幕节拍规范）。

## 目录结构

```text
promo/
├── DIRECTION.md            # 导演文档：产品气质、专属视觉手法与 7 处丝滑转场设计
├── SPEC.md                 # 技术规格：1080×1920 竖屏、9:16 社媒安全区、色彩与字体 Token
├── plan.json               # 8 幕时间轴 + 22 处精确音效 Cue
├── duo/                    # Duo 开合、概览网页与六端设备建模
├── index.html              # HyperFrames 根合成（挂载 8 个场景与混音音轨）
├── compositions/           # 8 个独立场景组件（可单独预览、单独调整）
├── scripts/
│   ├── capture-web.mjs     # Web 端全量模拟脱敏数据截图脚本
│   ├── refresh-assets.mjs  # 一键重采 Desktop / TUI / Web / Android 并导入 iOS / 品牌资产
│   └── export-cover.mjs    # 导出 3:4（小红书）与 9:16（抖音/视频号）封面图
├── audio/
│   ├── compose_bgm.py      # Python 120 BPM 分段原创配乐合成器（对齐 8 幕边界）
│   ├── generate_sfx.py     # 清脆动作音效合成器（光刃、甩镜、超级岛叮咚、AI 微光等）
│   └── mix_audio.py        # 自动闪避混音（Ducking）并输出 assets/audio/mix.wav
└── assets/                 # 100% 模拟脱敏素材仓（含 manifest.json 溯源清单）
```

## 常用命令

```bash
cd promo
npm install
python -m pip install -r duo/requirements.txt

# 1. 重采全平台最新模拟脱敏素材（Desktop / TUI / Web / Android + 导入 iOS & 品牌资源）
npm run refresh-assets

# 生成六端机身和 Duo 展开素材。缺少 Duo 母片时会先自动渲染。
npm run render:devices

# 2. 生成原创配乐 + 动作音效 + 自动闪避混音（如需使用自定义 BGM，放 promo/audio/custom-bgm.wav 即可）
npm run audio

# 3. 实时可视化时间轴 Studio 预览
npm run preview

# 4. 静态契约与 9:16 短视频安全区检查
npm run check

# 5. 生成审片联系表（Contact Sheet）
npm run snapshot

# 6. 渲染最终 1080×1920 30fps 高清 MP4，保留旧版
npm run render -- out/betterhrbust-vertical-v2.3.0-duo.mp4 high

# 7. 导出 3:4 / 9:16 视频封面图 -> out/cover-*.png
npm run cover
```

## 换版本更新宣传片

1. 运行 `npm run refresh-assets` 更新脱敏截图。只改终端时可单独运行 `npm run refresh-assets:tui`。
2. 改过 Duo 网页、模型或动作时，先运行 `npm run render:duo`。更新任何设备画面后运行 `npm run render:devices`。
3. 修改 `index.html` 和分镜。时间或音效有变化时同步更新 `plan.json` 并运行 `npm run audio`。
4. 按上面的第 4 至 6 步检查和导出新版。

## iPhone Duo 与六端展示

主片共 52 秒。第 3 幕只用小米 18 演示 Android 上课提醒。第 7 幕从 35 秒开始，先展示 Duo 从合盖到完全展开，39.1 秒开始拉远并过渡到 iPad，其余五端依次入画，46.5 秒进入片尾。

从 `promo/` 运行 `npm run render:duo` 和 `npm run check:duo`，可独立生成并验证深蓝底 MP4、透明 ProRes 4444 和审片图。此流程不会修改主片时间轴。环境准备、镜头参数和网页复用方式见 [duo/README.md](duo/README.md)。
