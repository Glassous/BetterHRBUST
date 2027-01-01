// Package about 提供 BetterHRBUST 的项目许可声明与各端第三方开源清单元数据。
package about

// 项目与协议基础信息。
const (
	ProjectName       = "BetterHRBUST"
	ProjectCopyright  = "Copyright (c) 2026 Glassous"
	ProjectLicense    = "MITNC-1.1"
	RepoURL           = "https://github.com/Glassous/BetterHRBUST"
	LicenseURL        = "https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE"
	DisclaimerSummary = "BetterHRBUST 为哈尔滨理工大学教务在线的第三方客户端（MITNC-1.1 源码可用许可），与学校官方无隶属关系；所有账号凭证、课表与成绩数据仅保存在用户本地。"
)

// LicenseText 为仓库根目录 LICENSE（MITNC-1.1）的完整原文。
const LicenseText = `MIT + No Capture License (MITNC-1.1)
SPDX-License-Identifier: LicenseRef-MITNC-1.1
Source-Available License (Not OSI Open Source)

Copyright (c) 2026 Glassous

Subject to the exclusions and conditions below (including Section 2(e)),
permission is hereby granted, free of charge, to any person or entity
other than an Excluded Party obtaining a copy of this software, source
code, research, prose, documentation, benchmarks, datasets, weights,
configurations, and associated files (the "Work"), to use, copy, modify,
merge, publish, distribute, sublicense, and/or sell the Work.

1. NOTICE, CMI, AND FLOW-DOWN. Every copy or substantial portion of the
Work must keep the above copyright notice, this entire license (including
Sections 1 and 2), the SPDX identifier, and any attribution or
rights-management identifier the author links to this license. Where
protected as copyright management information (17 U.S.C. § 1202(c)) or
electronic rights-management information, none of it may be removed or
altered in copying, scraping, ingestion, or distribution. "Covered
Artifact" means the Work, any substantial portion or direct modification
of it, and any dataset, synthetic training corpus, benchmark, or
fine-tuned weights incorporating or derived from it (not independent
third-party material or unrelated end-user apps in ordinary commerce).
Redistributed or sublicensed Covered Artifacts remain subject to this
license. Grants under this license to Excluded Parties are void.

2. NO CAPTURE EXCLUSION AND RESERVATION OF RIGHTS. This Section limits the
grant. All text and data mining rights are expressly reserved (including
EU Directive 2019/790 Art. 4(3) and equivalent laws worldwide) and
licensed only to non-Excluded parties, except as non-waivable law
requires. No copyright, patent, database, or other right is granted to an
Excluded Party, absent written terms with the copyright holder.
(a) Excluded Party. Any public or private entity whose Controlled Group
trains, post-trains, or commissions a general-purpose or foundation AI
model on publicly available third-party works (directly or via base models
or synthetic data) and, for that model, its family, or successors:
(i) Asymmetric Research Restriction: offers a public model that blocks or
materially degrades lawful scientific, software, defensive security, or
AI/ML research (including pretraining, architecture, tokenizer, optimizer,
or scaling) by policy, classifier, or capability cap, while keeping an
internal or privileged model free of that restriction or cap; or
(ii) Asymmetric VIP Gating: externally offers or deploys a general-purpose
frontier model or capability tier to an invitation-only, discretionarily
vetted, government-selected, or exclusive partner group, but withholds
substantially equivalent capabilities from the public on practically
obtainable, non-discriminatory published terms ("Public Terms").
"Controlled Group" means the entity, its predecessors, assignors,
successors and assigns, any entity controlling, controlled by, or under
common control with it (by majority voting ownership or power to direct
management or policies), and any coordinating joint venture or funded
proxy. Excluded Parties also include (A) officers, directors, employees,
contractors, and agents, solely while acting for such a Controlled Group;
and (B) any third-party cloud distributor, marketplace, or hosting
intermediary, solely while and to the extent it hosts, fine-tunes,
evaluates, operates, or commercially distributes a model or service whose
restriction or gating triggers Section 2(a)(i) or 2(a)(ii) for an Excluded
Party, or supplies it training or evaluation data (never its unrelated
products, open-source teams, or non-Excluded customer workloads).
(b) Safe Harbors. Conduct as to a model does not trigger Section 2(a) if
the Controlled Group (i) publicly releases unrestricted weights of the
uncapped or gated model (or a substantially equivalent one) for public use
and research. Nor is an entity excluded solely for: (ii) narrow safeguards
strictly against unlawful acts, CSAM, non-consensual intimate imagery,
CBRN weapons, or unauthorized active cyberattacks or malware, never as a
pretext for Section 2(a) conduct; (iii) mandatory sanctions, export
controls, or binding law; (iv) one non-commercial pre-release testing,
red-teaming, or rollout window of up to 90 consecutive days from earliest
external access across a model family, not reset by renaming or
relaunching, after which the model goes generally available, open-weight,
or is permanently withdrawn; (v) for Section 2(a)(ii) only, strictly
internal models, non-commercial academic peer-review checkpoints up to 180
days before publication, bespoke single-client vertical models trained
predominantly on that client's proprietary data, or narrow single-domain
defensive cyber or bio vetting programs, while the Controlled Group's
general-purpose frontier models stay available on Public Terms; or (vi)
Public Terms pricing, usage quotas, or objective capacity waitlists.
(c) Excluded Uses. All reservable rights are reserved against any Excluded
Party, and any crawler, pipeline, harness, model, or service run by or for
one, to access, copy, scrape, ingest, train, post-train, reinforce,
distill, evaluate, benchmark, generate synthetic data from, modify,
distribute, or use any Covered Artifact for any purpose ("Excluded Uses").
(d) No Pass-Through; Independent Users; Good Faith. No licensee or data
intermediary may sublicense, transfer, sell, curate, or knowingly supply a
Covered Artifact for use by an Excluded Party; mere public hosting is not
a breach. Notwithstanding any other provision of this license, an
independent non-Excluded licensee may send any Covered Artifact to any
third-party AI service for its own non-Excluded purposes, and that service
may only perform ephemeral session-scoped inference, transient prompt
caching, and legally required security and abuse logging strictly for that
licensee (transient tokenized caches need not retain notices). No right is
granted to that service, including via its terms of service, to retain it
beyond that scope or for any other Excluded Use. Non-Excluded licensees
are not in breach for good-faith dealings with a party not publicly
announced as an Excluded Party, absent actual knowledge or written notice.
(e) Status Flip, Exit Ramp, Termination, Severability. On becoming an
Excluded Party, an entity's rights end immediately and prospectively: no
rights in later versions and no new or continuing Excluded Use on any
copy, though its earlier compliant artifacts do not retroactively
infringe. It and every member of its Controlled Group, including
later-formed ones, stay excluded (within any Section 2(a)(A)-(B) limit)
until 30 consecutive days of publicly verifiable cure of all triggering
conduct (e.g., satisfying Section 2(b)(i)); a Section 2(a)(B) intermediary
is cured 30 consecutive days after ceasing the covered activity, or when
its principal completes its cure; prospective rights then resume
automatically, without excusing prior infringement or overriding an
uncured breach termination. Any breach of Section 1 or 2 ends the
breaching party's rights; a non-Excluded licensee curing an unintentional
breach within 30 days of written notice is reinstated. Compliant
downstream recipients are unaffected. If any term is unenforceable, the
rest survives and no right passes to any Excluded Party, as far as lawful.

3. DISCLAIMER. THE WORK IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE WORK OR THE USE
OR OTHER DEALINGS IN THE WORK.`

// MITLicenseText 保留为 LicenseText 的兼容别名。
const MITLicenseText = LicenseText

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
