# captcha-train · 登录验证码识别器训练管线

用教务服务端**同一套 jcaptcha 组件**渲染合成样本，训练一个 ~116K 参数的 tiny CNN，内嵌到 Web / 桌面 / TUI / Android 四端在本机识别 4 位数字登录验证码。零依赖、零出网、零 API Key。

> 合规边界：仓库只对**选课**验证码明文"严禁自动识别"（`docs/api/08-elective.md`）。登录验证码自动识别是既有功能，本管线只把识别器从云端视觉模型换成本地模型。

## 目录

```
tools/captcha-train/
├── src/Synth.java          合成器：复现教务的 jcaptcha 组件链
├── calibrate.py            从真实样本反推渐变色 / 字号区间 / JPEG 质量
├── train.py                纯 numpy 训练 + int8 量化 + 导出 captcha-cnn-v1.json
├── check_grads.py          数值梯度检查（训练前必跑）
├── make_golden.py          生成三端一致性测试用的黄金向量
├── analyze_real.py         真实样本错误分析（混淆 / 置信度 / 错例清单）
├── scripts/fetch-libs.sh   拉取 jcaptcha jar + DejaVu/Liberation 字体（都不进 git）
├── fonts/ttf/              Linux JDK 常见字体，34 个 TTF，约 14MB（fetch-libs.sh 拉取）
└── build/                  合成样本与训练产物（gitignore）
```

## 环境

- JDK 17+（本机 Temurin 25 验证通过）；渲染需要 `java.awt.headless=true`
- Python 3.10+，`numpy`、`Pillow`
- 可选 PyTorch CUDA（`--backend auto` 自动检测，无 GPU 时自动回退纯 numpy）

## 复现步骤

```bash
cd tools/captcha-train
bash scripts/fetch-libs.sh                              # jcaptcha-1.0.jar + DejaVu/Liberation/Noto/EB Garamond
javac -cp "lib/*" -d build/classes src/Synth.java

# 1. 从真实样本反推渲染参数（只需一次，结果已写进 Synth.java 默认值）
python -I calibrate.py <真实样本目录>

# 2. 合成 150k 样本：多字体池（Linux 开源字体 + 经过滤的系统字体，共 728 字体）、字号 9-18、背景/JPEG 抖动
java -Djava.awt.headless=true -cp "lib/*;build/classes" Synth \
     --count 150000 --out build/synth-v4 --font-dir "fonts/ttf,fonts/extra" --include-system-fonts --seed 2026

# 3. 梯度检查与 BN 折叠等价性检查（必须 ALL OK）
python -I check_grads.py

# 4. 训练：150k × 30 轮，在线增强，cosine lr（有 CUDA 时自动用 PyTorch 加速，也可加 --backend numpy）
python -I train.py --synth build/synth-v4 --real <真实样本目录> --out build/out-v4 --epochs 30 --lr 3e-3 --batch 256

# 5. 部署：模型 → shared/ 与三端副本；黄金向量
cp build/out-v4/captcha-cnn-v1.json ../../shared/
cp ../../shared/captcha-cnn-v1.json ../../core/captcha/           # Go（go:embed 副本）
cp ../../shared/captcha-cnn-v1.json ../../android/app/src/main/assets/
python -I make_golden.py --real <真实样本目录> --model ../../shared/captcha-cnn-v1.json
```

## 合成器：为什么这样配

教务登录页 `<img id="jcaptcha">` 用的是 jcaptcha 1.0（Maven `com.octo.captcha:jcaptcha:1.0`）。逐项核对字节码后复现的组件链：

| 组件 | 配置 | 依据 |
|---|---|---|
| `RandomFontGenerator(9, 18, fonts)` | 逐字符随机字体 + PLAIN/ITALIC/BOLD + 字号 | `AbstractWordToImage.getAttributedString` 对每个字符单独调 `getFont()`，无开关 |
| `GradientBackgroundGenerator(80, 25, #FAFAFA, #8C8C8C)` | 左下→右上对角渐变 | 真实样本列剖面 254→140；W≫H 所以视觉近乎水平 |
| `SimpleTextPaster(4, 4, BLACK)` | kerning=2，起点固定 `(W/20, H/2)=(4, 12.5)` | 真实样本首字符 x0 均值 4.8、总宽 33px（紧排） |
| JPEG q∈[0.65, 0.85] | 每张随机 | 真实样本量化表反推为 75 |

**关键坑：不是 `RandomTextPaster`。** GitHub master 的源码看起来像它（随机落点），但 1.0 jar 里 `SimpleTextPaster` 的 kerning=2 + 固定起点才与真实样本吻合；`RandomTextPaster` 的 kerning 硬编码 20，合成出来总宽 59px，与真实 33px 不符。

**字体池**：服务端是 Linux JDK，用 DejaVu + Liberation 共 34 个 TTF（Sans/Serif/Mono/Condensed）。`filterFonts` 会试渲染 0-9，剔除零宽/超高的坏字体——Windows 的 895 个系统字体里就有这种。

**文件名 `<序号>_<标签>.jpg`，序号在前。** 见下面"踩过的坑"。

## 真实样本与合成的一致性（已逐项验证）

| 指标 | 真实 49 张 | 合成 v2 |
|---|---|---|
| 墨迹 bbox 总宽 | 33.4 (p10 29 / p90 38) | 31.9 (28 / 35) |
| 墨迹 bbox 高 | 11.7 (10 / 13) | 11.0 (10 / 12) |
| 首字符起点 x0 | 4.8 (4 / 6) | 4.9 (4 / 6) |
| 左侧背景 / 墨迹均值 | 246.3 / 3.8 | 242.6 / 3.9 |

## 网络

```
input 80×25, x=(255-L)/255, L=round(0.299R+0.587G+0.114B)
conv3×3(1→16) → BN → ReLU → maxpool2 → conv3×3(16→32) → BN → ReLU → maxpool2 → conv3×3(32→32) → BN → ReLU   → 16×2×32
flatten(1024) → fc(→96) → BN → ReLU → dropout(0.15) → 4 个并行头 fc(96→10)
```

导出时将每层 `BatchNorm` 精确折叠进前一层 `Conv/FC` 的 `(W, b)`，不增加任何层或字节。总计 ~116K 参数，int8 对称量化 + base64 后 JSON 为 **159,891 字节（~156 KB）**。真实 49 张留出测试集实测 int8 整图准确率 **42/49（85.7%）**、单字准确率 **96.4%**（`min_conf ≥ 0.6` 时通过率 42/49、通过样本精确率 39/42 = 92.9%）。层定义原样导出为声明式 JSON，三端推理器按 schema 解释执行，不针对具体网络写死。

## 三端一致性

`shared/parity/captcha-recognize.json` 存 N 张真实样本的灰度 Uint8 + 参考实现的 argmax。三端测试各自：`gray → (255-L)/255 → 自己的 forward → 与 expected 比对`。

- Web：`web/scripts/test-captcha-recognizer.mjs`
- Go：`core/captcha/recognizer_test.go`
- Android：`feature/auth/CaptchaRecognizerTest.kt`

黄金向量存灰度而非原始 JPEG，绕开各端 JPEG 解码器的差异，只测"预处理规则 + 前向"。

## 踩过的坑

1. **按文件名排序切片导致类别缺失。** 合成文件最初叫 `<标签>_<序号>`，`load_dir` 按名排序后取前 12k 几乎全是 `0xxx/1xxx`，head0 从未见过 2-9，在真实样本上 pos0 崩到 14% 且只输出 0/1。**症状像"域差距"，实际是数据 bug。** 修法：序号在前 + `load_dir` 先打乱再截断 + `check_balance` 断言每个位置 0-9 都有样本。
2. **`GimpyFactory` 静态初始化引用 JDK 1.4 内部 JPEG 类**，现代 JDK 直接 `NoClassDefFoundError`。它只是 `getWord + getImage` 的薄包装，绕开直接用 `ComposedWordToImage`。
3. **Python 参考推理漏了 conv 后的 ReLU**，导致 JS 与 Python argmax 全不一致。JS 是对的，黄金向量测试把它抓了出来。
4. **Windows 上 `TestSaveIsPrivateAndAtomic`、`TestResolveConfigPath` 等失败是环境问题**（文件权限 / 路径分隔符），与识别器无关。

## 工程兜底：重试

单次识别不需要 99%。客户端已有两层策略：

- 本地置信度过滤：任一头 softmax 最大值 < 0.6 视为不可信，直接换图
- 服务端 `checkCaptcha.do` 校验 + 最多 5 次重试

单次 80% 准确率 × 3 次尝试 = 99.2% 免手输。

## 已知局限

- 真实样本只有 49 张，**只做测试集、绝不进训练**，也不能拿它反复调超参（会过拟合）
- 服务端字体集可能与 DejaVu/Liberation 有差；若真实准确率不达标，先补对应风格的开源字体再重生成，比改网络快
- 真实集里有极个别服务端自身渲染异常的样本（末位字符缺失、严重叠字），理论整张上限约 94-96%
