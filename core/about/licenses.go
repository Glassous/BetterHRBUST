// Package about 提供 BetterHRBUST 的项目许可声明与各端第三方开源清单元数据。
package about

// 项目与协议基础信息。
const (
	ProjectName       = "BetterHRBUST"
	ProjectCopyright  = "Copyright (c) 2026 Glassous"
	ProjectLicense    = "MIT License"
	RepoURL           = "https://github.com/Glassous/BetterHRBUST"
	LicenseURL        = "https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE"
	DisclaimerSummary = "BetterHRBUST 为哈尔滨理工大学教务在线的开源第三方客户端，与学校官方无隶属关系；所有账号凭证、课表与成绩数据仅保存在用户本地。"
)

// MITLicenseText 为仓库根目录 LICENSE 的完整原文。
const MITLicenseText = `MIT License

Copyright (c) 2026 Glassous

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.`

// Dependency 描述一项第三方开源依赖。
type Dependency struct {
	Name        string
	Module      string
	Version     string
	License     string
	URL         string
	Description string
}

// CoreDependencies 返回 core 模块的直接第三方依赖。
func CoreDependencies() []Dependency {
	return []Dependency{
		{
			Name:        "golang.org/x/net",
			Module:      "golang.org/x/net",
			Version:     "v0.39.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/net",
			Description: "HTML 解析与扩展网络库",
		},
		{
			Name:        "golang.org/x/text",
			Module:      "golang.org/x/text",
			Version:     "v0.24.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/text",
			Description: "GBK / UTF-8 等字符编码转换",
		},
	}
}

// DesktopDependencies 返回桌面端使用的主要第三方开源依赖。
func DesktopDependencies() []Dependency {
	return []Dependency{
		{
			Name:        "Hrbust-Auto-Eva",
			Module:      "github.com/Leisurelybear/Hrbust-Auto-Eva",
			Version:     "1.8",
			License:     "MIT",
			URL:         "https://github.com/Leisurelybear/Hrbust-Auto-Eva",
			Description: "感谢 Leisurelybear 提供教务问卷预填与自动评教的实现参考",
		},
		{
			Name:        "mygo",
			Module:      "github.com/egoist/mygo",
			Version:     "v0.10.1",
			License:     "MIT",
			URL:         "https://github.com/egoist/mygo",
			Description: "跨平台 Go 原生 GUI 渲染与窗口引擎",
		},
		{
			Name:        "mygo-md3e",
			Module:      "github.com/imicola/mygo-md3e",
			Version:     "v0.2.1",
			License:     "MIT",
			URL:         "https://github.com/imicola/mygo-md3e",
			Description: "Material 3 Expressive 组件库与动态取色系统",
		},
		{
			Name:        "mygo-liquid-glass",
			Module:      "github.com/Glassous/mygo-liquid-glass",
			Version:     "main",
			License:     "Apache-2.0",
			URL:         "https://github.com/Glassous/mygo-liquid-glass",
			Description: "纯 Go 原生液态玻璃模糊、折射与高光材质库",
		},
		{
			Name:        "go-text/typesetting",
			Module:      "github.com/go-text/typesetting",
			Version:     "v0.3.5",
			License:     "Unlicense / BSD-3-Clause",
			URL:         "https://github.com/go-text/typesetting",
			Description: "文本排版与字体整形引擎",
		},
		{
			Name:        "purego",
			Module:      "github.com/ebitengine/purego",
			Version:     "v0.11.1",
			License:     "Apache-2.0",
			URL:         "https://github.com/ebitengine/purego",
			Description: "纯 Go 零 CGO 动态库调用支持",
		},
		{
			Name:        "golang.org/x/image",
			Module:      "golang.org/x/image",
			Version:     "v0.46.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/image",
			Description: "图像处理与格式解码",
		},
		{
			Name:        "golang.org/x/net",
			Module:      "golang.org/x/net",
			Version:     "v0.59.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/net",
			Description: "HTML 解析与扩展网络库",
		},
		{
			Name:        "golang.org/x/text",
			Module:      "golang.org/x/text",
			Version:     "v0.43.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/text",
			Description: "字符编码与国际化文本处理",
		},
		{
			Name:        "golang.org/x/sys",
			Module:      "golang.org/x/sys",
			Version:     "v0.48.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/sys",
			Description: "底层系统调用封装",
		},
		{
			Name:        "golang.org/x/crypto",
			Module:      "golang.org/x/crypto",
			Version:     "v0.57.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/crypto",
			Description: "密码学原语支持",
		},
		{
			Name:        "rpm",
			Module:      "go.digitalxero.dev/rpm",
			Version:     "v0.3.4",
			License:     "MIT",
			URL:         "https://go.digitalxero.dev/rpm",
			Description: "Linux RPM 安装包构建支持",
		},
		{
			Name:        "klauspost/compress",
			Module:      "github.com/klauspost/compress",
			Version:     "v1.18.6",
			License:     "BSD-3-Clause",
			URL:         "https://github.com/klauspost/compress",
			Description: "高性能压缩与归档算法",
		},
		{
			Name:        "ulikunitz/xz",
			Module:      "github.com/ulikunitz/xz",
			Version:     "v0.5.15",
			License:     "BSD-3-Clause",
			URL:         "https://github.com/ulikunitz/xz",
			Description: "XZ 压缩格式读写",
		},
		{
			Name:        "ProtonMail/go-crypto",
			Module:      "github.com/ProtonMail/go-crypto",
			Version:     "v1.4.1",
			License:     "BSD-3-Clause",
			URL:         "https://github.com/ProtonMail/go-crypto",
			Description: "OpenPGP 与扩展加密算法",
		},
		{
			Name:        "cloudflare/circl",
			Module:      "github.com/cloudflare/circl",
			Version:     "v1.6.2",
			License:     "BSD-3-Clause",
			URL:         "https://github.com/cloudflare/circl",
			Description: "密码学基础设施库",
		},
	}
}

// TUIDependencies 返回 TUI 端使用的主要第三方开源依赖。
func TUIDependencies() []Dependency {
	return []Dependency{
		{
			Name:        "Bubble Tea v2",
			Module:      "charm.land/bubbletea/v2",
			Version:     "v2.1.1",
			License:     "MIT",
			URL:         "https://github.com/charmbracelet/bubbletea",
			Description: "Elm 架构终端用户界面框架",
		},
		{
			Name:        "Bubbles v2",
			Module:      "charm.land/bubbles/v2",
			Version:     "v2.2.1",
			License:     "MIT",
			URL:         "https://github.com/charmbracelet/bubbles",
			Description: "Bubble Tea 常用终端交互组件",
		},
		{
			Name:        "Lip Gloss v2",
			Module:      "charm.land/lipgloss/v2",
			Version:     "v2.1.0",
			License:     "MIT",
			URL:         "https://github.com/charmbracelet/lipgloss",
			Description: "终端样式、色彩与布局引擎",
		},
		{
			Name:        "Glamour v2",
			Module:      "charm.land/glamour/v2",
			Version:     "v2.0.1",
			License:     "MIT",
			URL:         "https://github.com/charmbracelet/glamour",
			Description: "终端 Markdown 渲染器",
		},
		{
			Name:        "goldmark",
			Module:      "github.com/yuin/goldmark",
			Version:     "v1.7.8",
			License:     "MIT",
			URL:         "https://github.com/yuin/goldmark",
			Description: "CommonMark 兼容 Markdown 解析器",
		},
		{
			Name:        "Chroma v2",
			Module:      "github.com/alecthomas/chroma/v2",
			Version:     "v2.14.0",
			License:     "MIT",
			URL:         "https://github.com/alecthomas/chroma",
			Description: "语法高亮引擎",
		},
		{
			Name:        "bluemonday",
			Module:      "github.com/microcosm-cc/bluemonday",
			Version:     "v1.0.27",
			License:     "BSD-3-Clause",
			URL:         "https://github.com/microcosm-cc/bluemonday",
			Description: "HTML 安全清洗与过滤",
		},
		{
			Name:        "go-colorful",
			Module:      "github.com/lucasb-eyer/go-colorful",
			Version:     "v1.4.1",
			License:     "MIT",
			URL:         "https://github.com/lucasb-eyer/go-colorful",
			Description: "色彩空间转换与处理",
		},
		{
			Name:        "go-runewidth",
			Module:      "github.com/mattn/go-runewidth",
			Version:     "v0.0.30",
			License:     "MIT",
			URL:         "https://github.com/mattn/go-runewidth",
			Description: "东亚字符终端显示宽度计算",
		},
		{
			Name:        "uniseg",
			Module:      "github.com/rivo/uniseg",
			Version:     "v0.4.7",
			License:     "MIT",
			URL:         "https://github.com/rivo/uniseg",
			Description: "Unicode 字素簇与文本分段",
		},
		{
			Name:        "golang.org/x/net",
			Module:      "golang.org/x/net",
			Version:     "v0.39.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/net",
			Description: "HTML 解析与扩展网络库",
		},
		{
			Name:        "golang.org/x/text",
			Module:      "golang.org/x/text",
			Version:     "v0.24.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/text",
			Description: "GBK / UTF-8 等字符编码转换",
		},
		{
			Name:        "golang.org/x/sync",
			Module:      "golang.org/x/sync",
			Version:     "v0.22.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/sync",
			Description: "并发原语与协调工具",
		},
		{
			Name:        "golang.org/x/sys",
			Module:      "golang.org/x/sys",
			Version:     "v0.47.0",
			License:     "BSD-3-Clause",
			URL:         "https://pkg.go.dev/golang.org/x/sys",
			Description: "终端与底层系统调用封装",
		},
	}
}

// LicenseSummary 返回常见开源许可证的简要说明。
func LicenseSummary(license string) string {
	switch license {
	case "MIT":
		return "允许自由使用、复制、修改、合并、发布、分发、再许可及销售，需保留版权声明与许可声明。"
	case "Apache-2.0":
		return "允许商业使用、修改与分发，授予专利许可，需保留版权与修改说明。"
	case "BSD-3-Clause":
		return "允许以源码或二进制形式再分发与使用，需保留版权声明与免责声明，不得未经许可使用作者名义背书。"
	default:
		return "遵循对应项目仓库中声明的开源许可协议。"
	}
}
