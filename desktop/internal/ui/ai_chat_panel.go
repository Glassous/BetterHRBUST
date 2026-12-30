package ui

import (
	"fmt"
	"strings"
	"time"

	liquidglass "github.com/Glassous/mygo-liquid-glass"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// 1:1 复刻 Android 端 AiChatPanel + GlesCompose ChatPanel：
// - 顶部悬浮头像 + 液态玻璃名称胶囊（ChatProfileHeader）
// - 点击头像区域展开全屏覆盖层（ChatPanelOverlay）：背后聊天区缩放景深 + 高斯模糊，
//   头像与名称胶囊连续形变，上滑滚动时自动收拢到顶部贴顶返回栏；
// - 展开头部点击头像可编辑静态图/动图（动图播完暂停）、本地抠图与圆形边框；点击名称可自定义助手名称；
// - 下方液态玻璃分段控件切换「历史记录」与「设置」。

var (
	aiCameraSymbol = symbols.Custom("M9 2 7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z")
	aiWandSymbol   = symbols.Custom("M7.5 5.6 10 7 8.6 4.5 10 2 7.5 3.4 5 2l1.4 2.5L5 7zm12 9.8L17 14l1.4 2.5L17 19l2.5-1.4L22 19l-1.4-2.5L22 14zM22 2l-2.5 1.4L17 2l1.4 2.5L17 7l2.5-1.4L22 7l-1.4-2.5zm-7.63 5.29a.996.996 0 0 0-1.41 0L1.29 18.96a.996.996 0 0 0 0 1.41l2.34 2.34c.39.39 1.02.39 1.41 0L16.7 11.05a.996.996 0 0 0 0-1.41l-2.33-2.35zm-1.03 5.49-2.12-2.12 2.44-2.44 2.12 2.12-2.44 2.44z")
	aiImageSymbol  = symbols.Custom("M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z")
)

const (
	aiHeaderAvatarSize float32 = 80
	aiPanelAvatarLarge float32 = 92
	aiPanelAvatarSmall float32 = 36
	aiPanelHeaderRange float32 = 112
)

type aiPanelAnimKey struct{}

type aiPanelAnimState struct {
	initialized bool
	lastOpen    bool
	animating   bool
	opening     bool
	startedAt   time.Time
	from        float32
	amount      float32
}

func tickAIPanelAmount(c *ui.Context, host ui.Element, open, reduceMotion bool) float32 {
	st := ui.Local(host, aiPanelAnimKey{}, func() aiPanelAnimState { return aiPanelAnimState{} })
	now := c.Now()
	const durMs float32 = 320
	if !st.initialized {
		st.initialized = true
		st.lastOpen = open
		if open {
			st.amount = 1
		}
		return st.amount
	}
	if open != st.lastOpen {
		st.lastOpen = open
		if reduceMotion {
			st.animating = false
			if open {
				st.amount = 1
			} else {
				st.amount = 0
			}
			return st.amount
		}
		st.from = st.amount
		st.opening = open
		st.startedAt = now
		st.animating = true
	}
	if st.animating {
		elapsed := float32(now.Sub(st.startedAt).Seconds() * 1000)
		t := clampF32(elapsed/durMs, 0, 1)
		// FastOutSlowIn 近似三次贝塞尔 (0.4, 0, 0.2, 1)
		eased := fastOutSlowIn(t)
		target := float32(0)
		if st.opening {
			target = 1
		}
		st.amount = st.from + (target-st.from)*eased
		if t >= 1 {
			st.amount = target
			st.animating = false
		} else {
			c.AnimationFrame()
		}
	}
	return st.amount
}

func fastOutSlowIn(t float32) float32 {
	if t <= 0 {
		return 0
	}
	if t >= 1 {
		return 1
	}
	return t * t * (3 - 2*t)
}

func buildGlassTopIconButton(c *ui.Context, th *md3e.Theme, key, label string, size float32, icon md3e.IconDraw, onClick func()) ui.Element {
	cs := th.Colors
	btn := ui.ButtonBase(c.Key(key)).
		Size(size, size).
		Radius(size / 2).
		Justify(ui.Center).
		AlignItems(ui.Center).
		FocusRing(false).
		Label(label)
	if c.Preferences().ReduceTransparency {
		btn.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.5))
	} else {
		btn.Material(dashboardDockGlass(th, liquidglass.CapsuleShape())).
			Border(0.75, cs.OutlineVariant.Alpha(0.45))
	}
	if btn.Pressed() {
		btn.Scale(0.94, 0.94).TransformOrigin(0.5, 0.5)
	}
	btn.Children(func() {
		ui.Box(c).Size(19, 19).Draw(func(p *ui.Painter, r ui.Rect) {
			icon(p, r, cs.OnSurface)
		})
	})
	if btn.Clicked() && onClick != nil {
		onClick()
	}
	return btn
}

func buildChatNicknamePill(c *ui.Context, th *md3e.Theme, key, name string, fontSize float32, padH, padV float32, onClick func()) ui.Element {
	cs := th.Colors
	tint := cs.SurfaceContainerLowest.Alpha(0.72)
	if th.Dark {
		tint = cs.SurfaceContainerHigh.Alpha(0.64)
	}
	pill := ui.ButtonBase(c.Key(key)).
		Radius(999).
		Padding(padV, padH, padV, padH).
		MaxWidth(240).
		Justify(ui.Center).
		AlignItems(ui.Center).
		FocusRing(false).
		Label(name)
	if c.Preferences().ReduceTransparency {
		pill.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.65))
	} else {
		pill.Material(liquidglass.Glass{
			Shape: liquidglass.CapsuleShape(),
			Effects: liquidglass.Effects{
				Blur: 14,
				Lens: liquidglass.Lens{
					Height: 10,
					Amount: 18,
					Depth:  true,
				},
				Color: liquidglass.VibrancyColorMatrix(),
			},
			Surface: tint,
		}).Border(0.75, cs.OutlineVariant.Alpha(0.60))
	}
	if pill.Hovered() && onClick != nil {
		pill.Scale(1.02, 1.02).TransformOrigin(0.5, 0.5)
	}
	if pill.Pressed() && onClick != nil {
		pill.Scale(0.97, 0.97).TransformOrigin(0.5, 0.5)
	}
	role := tokens.TitleSmall
	if fontSize >= 19 {
		role = tokens.TitleMedium
	}
	pill.Children(func() {
		md3e.TextWith(c, name, md3e.TextOptions{
			Role:       role,
			Emphasized: true,
			Color:      cs.OnSurface,
			MaxLines:   1,
		})
	})
	if pill.Clicked() && onClick != nil {
		onClick()
	}
	return pill
}

func buildAIAvatarImage(c *ui.Context, s *app.State, th *md3e.Theme, key string, size float32, showCameraBadge bool, onClick func()) {
	cs := th.Colors
	bmp, needsFrame := s.AssistantAvatarBitmap(c.Now())
	if needsFrame {
		c.AnimationFrame()
	}
	showFrame := s.AssistantShowBorder()
	wrap := ui.ButtonBase(c.Key(key)).
		Size(size, size).
		Justify(ui.Center).
		AlignItems(ui.Center).
		FocusRing(false).
		Label(s.T("desktop.ai.avatarLabel"))
	if showFrame {
		bg := cs.SurfaceContainerLowest
		if th.Dark {
			bg = cs.SurfaceContainerHigh
		}
		wrap.Radius(size/2).Background(bg).Border(1.5, cs.OutlineVariant).Clip()
	}
	if onClick != nil && wrap.Pressed() {
		wrap.Scale(0.96, 0.96).TransformOrigin(0.5, 0.5)
	}
	wrap.Children(func() {
		if bmp != nil {
			fit := ui.Contain
			if showFrame {
				fit = ui.Cover
			}
			md3e.Image(c.Key(key+"-img"), bmp, md3e.ImageOptions{
				Width:  size,
				Height: size,
				Fit:    fit,
				Label:  s.T("desktop.ai.assistantName"),
			})
		} else {
			theme.OrganicIconBadge(c, symbols.AutoAwesome.Draw, theme.OrganicIconBadgeOptions{
				Shape: theme.OrganicCookie9Sided,
				Size:  size * 0.8,
			})
		}
		if showCameraBadge {
			inset := float32(2)
			if showFrame {
				inset = 5
			}
			ui.Box(c.Key(key+"-badge")).
				Absolute().
				Right(inset).
				Bottom(inset).
				Size(26, 26).
				Radius(13).
				Background(cs.PrimaryContainer.Alpha(0.94)).
				Border(1, cs.Surface).
				Justify(ui.Center).
				AlignItems(ui.Center).
				IgnoreInput(true).
				Children(func() {
					ui.Box(c).Size(14, 14).Draw(func(p *ui.Painter, r ui.Rect) {
						aiCameraSymbol.Draw(p, r, cs.OnPrimaryContainer)
					})
				})
		}
	})
	if wrap.Clicked() && onClick != nil {
		onClick()
	}
}

// buildAIChatTopBar 1:1 复刻 Android AiAssistantTopBar + ChatProfileHeader。
func buildAIChatTopBar(c *ui.Context, s *app.State, th *md3e.Theme, hasConversation bool, panelAmount float32) {
	cs := th.Colors
	bg := cs.SurfaceContainerLow
	barH := float32(132)
	topFade := ui.Box(c.Key("ai-top-bar")).
		Absolute().
		Top(0).
		Left(0).
		Right(0).
		Height(barH).
		ZIndex(10).
		Draw(func(p *ui.Painter, r ui.Rect) {
			p.FillGradient(r, ui.LinearGradient{
				Angle: 180,
				Stops: []ui.GradientStop{
					{At: 0.0, Color: bg.Alpha(0.92)},
					{At: 0.55, Color: bg.Alpha(0.74)},
					{At: 0.84, Color: bg.Alpha(0.36)},
					{At: 1.0, Color: bg.Alpha(0)},
				},
			}, 0)
		})
	topFade.Children(func() {
		// 中间头像 + 液态玻璃名称胶囊（面板展开时平滑淡出交给面板共享头部接力）
		headerAlpha := 1 - clampF32(panelAmount*2.5, 0, 1)
		if headerAlpha > 0.01 {
			profile := ui.Column(c.Key("ai-profile-header")).
				Absolute().
				Top(10).
				Left(60).
				Right(60).
				AlignItems(ui.Center).
				Gap(6).
				Opacity(headerAlpha)
			if panelAmount > 0.1 {
				profile.IgnoreInput(true)
			}
			profile.Children(func() {
				buildAIAvatarImage(c, s, th, "ai-header-avatar", aiHeaderAvatarSize, false, func() {
					s.OpenAIPanel(false)
				})
				buildChatNicknamePill(c, th, "ai-header-name", s.AssistantName(), 15.5, 14, 4, func() {
					s.OpenAIPanel(false)
				})
			})
		}

		// 左侧关闭按钮 & 右侧新建对话按钮（独立绝对定位，绝不遮挡中间头像区域）
		ui.Box(c).Absolute().Top(8).Left(14).ZIndex(3).Children(func() {
			buildGlassTopIconButton(c, th, "ai-close-sheet-btn", s.T("desktop.ai.closeDrawer"), 40, symbols.Close.Draw, func() {
				s.AISheetOpen = false
			})
		})
		if hasConversation {
			ui.Box(c).Absolute().Top(9).Right(14).ZIndex(3).Children(func() {
				buildGlassTopIconButton(c, th, "ai-new-session-btn", s.T("desktop.ai.newChat"), 38, symbols.Add.Draw, func() {
					s.NewAISession()
				})
			})
		}
	})
}

// buildAISuggestionsWaterfall 1:1 复刻 Android AiSuggestions 双列瀑布流卡片。
func buildAISuggestionsWaterfall(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c.Key("ai-suggestions-root")).FillWidth().Gap(12).Children(func() {
		// 未就绪时顶部全宽提示卡片（点击直达面板「设置」页）
		if !s.CanUseAI() {
			theme.TonalSurfaceCard(c.Key("ai-setup-card"), func() {
				ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(12).Children(func() {
					ui.Box(c).Size(32, 32).Radius(10).Background(cs.Surface).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
						ui.Box(c).Size(18, 18).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.AutoAwesome.Draw(p, r, cs.Primary)
						})
					})
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TextWith(c, s.T("desktop.ai.configKey"), md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      cs.OnSecondaryContainer,
						})
						md3e.TextWith(c, s.AIReadinessReason(), md3e.TextOptions{
							Role:     tokens.LabelSmall,
							Color:    cs.OnSecondaryContainer.Alpha(0.82),
							MaxLines: 2,
						})
					})
					ui.Box(c).Size(18, 18).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.ChevronRight.Draw(p, r, cs.OnSecondaryContainer)
					})
				})
			}, theme.TonalSurfaceCardOptions{
				ContainerColor: cs.SecondaryContainer,
				Padding:        14,
				Radius:         theme.RadiusBentoCard,
				Label:          s.T("desktop.ai.configKey"),
				OnClick:        func() { s.OpenAIPanel(true) },
			})
		}

		type suggestionItem struct {
			key         string
			title       string
			subtitle    string
			prompt      string
			icon        md3e.IconDraw
			tint        ui.Color
			onTint      ui.Color
			highlighted bool
			customClick func()
		}

		triggerPrompt := func(prompt string) {
			if !s.CanUseAI() {
				s.OpenAIPanel(true)
				return
			}
			s.SendAIMessage(prompt)
		}

		leftCol := []suggestionItem{
			{
				key:         "grades",
				title:       s.T("desktop.ai.sug.progress.t"),
				subtitle:    s.T("desktop.ai.sug.progress.s"),
				prompt:      s.T("desktop.ai.sug.progress.p"),
				icon:        symbols.Analytics.Draw,
				tint:        cs.Primary,
				onTint:      cs.OnPrimary,
				highlighted: true,
			},
			{
				key:      "exams",
				title:    s.T("desktop.ai.sug.exams.t"),
				subtitle: s.T("desktop.ai.sug.exams.s"),
				prompt:   s.T("desktop.ai.sug.exams.p"),
				icon:     symbols.Schedule.Draw,
				tint:     cs.Secondary,
				onTint:   cs.OnSecondary,
			},
			{
				key:      "notices",
				title:    s.T("desktop.ai.sug.notices.t"),
				subtitle: s.T("desktop.ai.sug.notices.s"),
				prompt:   s.T("desktop.ai.sug.notices.p"),
				icon:     symbols.Notifications.Draw,
				tint:     cs.Primary,
				onTint:   cs.OnPrimary,
			},
		}

		rightCol := []suggestionItem{
			{
				key:      "timetable",
				title:    s.T("desktop.ai.sug.today.t"),
				subtitle: s.T("desktop.ai.sug.today.s"),
				prompt:   s.T("desktop.ai.sug.today.p"),
				icon:     symbols.CalendarToday.Draw,
				tint:     cs.Tertiary,
				onTint:   cs.OnTertiary,
			},
			{
				key:         "add-course",
				title:       s.T("desktop.ai.sug.add.t"),
				subtitle:    s.T("desktop.ai.sug.add.s"),
				prompt:      s.T("desktop.ai.sug.add.p"),
				icon:        symbols.Add.Draw,
				tint:        cs.Tertiary,
				onTint:      cs.OnTertiary,
				highlighted: true,
			},
			{
				key:      "voice",
				title:    s.T("desktop.ai.sug.voice.t"),
				subtitle: s.T("desktop.ai.sug.voice.s"),
				icon:     aiMicSymbol.Draw,
				tint:     cs.Secondary,
				onTint:   cs.OnSecondary,
				customClick: func() {
					if !s.CanUseAI() {
						s.OpenAIPanel(true)
						return
					}
					if s.CanUseVoiceInput() {
						s.ToggleAIVoice()
					} else {
						s.Toast(s.T("desktop.ai.voiceUnsupported"))
					}
				},
			},
		}

		renderCard := func(item suggestionItem) {
			baseBg := cs.SurfaceContainer
			cardBg := baseBg
			if item.highlighted {
				cardBg = theme.LerpColor(baseBg, item.tint, 0.11)
			}
			theme.TonalSurfaceCard(c.Key("ai-sug-"+item.key), func() {
				ui.Column(c).FillWidth().Children(func() {
					if item.highlighted {
						theme.OrganicIconBadge(c, item.icon, theme.OrganicIconBadgeOptions{
							Shape:          theme.OrganicCookie9Sided,
							Size:           46,
							ContainerColor: item.tint,
							IconColor:      item.onTint,
						})
						ui.Box(c).Height(22)
					} else {
						ui.Box(c).
							Size(38, 38).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Background(item.tint.Alpha(0.14)).
							Justify(ui.Center).
							AlignItems(ui.Center).
							Children(func() {
								ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
									item.icon(p, r, item.tint)
								})
							})
						ui.Box(c).Height(14)
					}
					md3e.TextWith(c, item.title, md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					ui.Box(c).Height(4)
					md3e.TextWith(c, item.subtitle, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
			}, theme.TonalSurfaceCardOptions{
				ContainerColor: cardBg,
				Padding:        15,
				Radius:         theme.RadiusBentoCard,
				Label:          item.title,
				OnClick: func() {
					if item.customClick != nil {
						item.customClick()
					} else {
						triggerPrompt(item.prompt)
					}
				},
			})
		}

		// 交错双列瀑布流（左高右矮、右高左矮，自然错落对齐 Android LazyVerticalStaggeredGrid）
		ui.Row(c.Key("ai-suggestions-masonry")).FillWidth().Gap(10).AlignItems(ui.Start).Children(func() {
			ui.Column(c.Key("ai-sug-col-left")).Grow(1).Basis(0).MinWidth(0).Gap(10).Children(func() {
				for _, it := range leftCol {
					renderCard(it)
				}
			})
			ui.Column(c.Key("ai-sug-col-right")).Grow(1).Basis(0).MinWidth(0).Gap(10).Children(func() {
				for _, it := range rightCol {
					renderCard(it)
				}
			})
		})
	})
}

// buildAIChatPanelOverlay 1:1 复刻 Android GlesCompose ChatPanelOverlay（历史记录 + 设置 + 头像/名称自定义）。
func buildAIChatPanelOverlay(c *ui.Context, s *app.State, th *md3e.Theme, amount float32) {
	if amount <= 0.005 {
		return
	}
	cs := th.Colors
	canvas := cs.SurfaceContainerLow
	collapse := clampF32(s.AI.PanelScroll.Y/aiPanelHeaderRange, 0, 1)
	pinned := collapse >= 0.98
	expanded := 1 - collapse
	headerH := 56 + aiPanelHeaderRange*expanded

	overlay := ui.Box(c.Key("ai-panel-overlay")).
		Absolute().
		Top(0).
		Left(0).
		Right(0).
		Bottom(0).
		ZIndex(25)

	overlay.Children(func() {
		// 1. 下半部分内容卡（随 amount 从底部滑入淡入，顶部渐变柔和过渡到展开头像区）
		bodyWrap := ui.Column(c.Key("ai-panel-body-wrap")).
			Fill().
			Opacity(amount).
			Translate(0, 120*(1-amount)).
			Draw(func(p *ui.Painter, r ui.Rect) {
				fadeTop := headerH - 48*expanded
				if fadeTop < 0 {
					fadeTop = 0
				}
				p.FillGradient(ui.Rect{X: r.X, Y: r.Y + fadeTop, W: r.W, H: r.H - fadeTop}, ui.LinearGradient{
					Angle: 180,
					Stops: []ui.GradientStop{
						{At: 0.0, Color: canvas.Alpha(0)},
						{At: 0.06, Color: canvas.Alpha(0.75)},
						{At: 0.14, Color: canvas},
						{At: 1.0, Color: canvas},
					},
				}, 0)
			})
		bodyWrap.Children(func() {
			ui.Box(c).Height(headerH)
			// 液态玻璃分段控件：历史记录 | 设置
			ui.Box(c).FillWidth().Padding(4, 16, 8, 16).Children(func() {
				theme.GlassSegmentedTabs(c.Key("ai-panel-tabs"), []md3e.TabItem{
					{Key: "history", Label: s.T("desktop.ai.tabHistory")},
					{Key: "settings", Label: s.T("desktop.ai.tabSettings")},
				}, md3e.PillTabsOptions{
					Selected: &s.AI.PanelTab,
					Label:    s.T("desktop.ai.panelTabs"),
					Changed: func(i int) {
						s.AI.PanelTab = i
						s.AI.PanelScroll.Y = 0
					},
				})
			})
			ui.Box(c).Grow(1).MinHeight(0).FillWidth().Children(func() {
				ui.Scroll(c.Key("ai-panel-scroll")).
					Fill().
					TrackScroll(&s.AI.PanelScroll).
					Children(func() {
						ui.Column(c).FillWidth().MinWidth(0).Padding(8, 16, 24, 16).Gap(10).Children(func() {
							if s.AI.PanelTab == 0 {
								buildAIPanelHistory(c, s, th)
							} else {
								buildAIPanelSettings(c, s, th)
							}
						})
					})
			})
		})

		// 2. 顶部可折叠头像 + 名称胶囊头部（1:1 ChatPanelHeader）
		headerBox := ui.Box(c.Key("ai-panel-header")).
			Absolute().
			Top(0).
			Left(0).
			Right(0).
			Height(headerH).
			ZIndex(5)
		if collapse > 0.35 {
			bgAlpha := clampF32((collapse-0.35)/0.65, 0, 1) * amount
			headerBox.Draw(func(p *ui.Painter, r ui.Rect) {
				p.FillGradient(r, ui.LinearGradient{
					Angle: 180,
					Stops: []ui.GradientStop{
						{At: 0.0, Color: canvas.Alpha(bgAlpha)},
						{At: 0.78, Color: canvas.Alpha(bgAlpha)},
						{At: 1.0, Color: canvas.Alpha(0)},
					},
				}, 0)
			})
		}
		headerBox.Children(func() {
			// 点击头部空白区域关闭面板
			if !pinned {
				dismissHit := ui.ButtonBase(c.Key("ai-panel-header-dismiss")).
					Fill().
					FocusRing(false).
					Background(ui.RGBA(0, 0, 0, 0)).
					Label(s.T("desktop.ai.collapsePanel"))
				if dismissHit.Clicked() {
					s.AI.PanelOpen = false
				}
			}

			// 返回按钮（始终可点返回对话，贴顶时完全显形，展开时轻柔显示）
			backAlpha := clampF32(0.88+0.12*collapse, 0, 1) * amount
			ui.Box(c).Absolute().Top(8).Left(14).Opacity(backAlpha).ZIndex(6).Children(func() {
				buildGlassTopIconButton(c, th, "ai-panel-back-btn", s.T("desktop.ai.backToChat"), 40, symbols.ArrowBack.Draw, func() {
					s.AI.PanelOpen = false
				})
			})

			// 头像与名称：展开态居中纵排（可点头像更换、可点名称改名）；上滑贴顶后收拢到返回键右侧同行
			if collapse < 0.65 {
				fade := clampF32(1-collapse/0.65, 0, 1) * amount
				avatarSz := lerp32(aiHeaderAvatarSize, aiPanelAvatarLarge, amount)
				ui.Column(c.Key("ai-panel-header-expanded")).
					Absolute().
					Top(14).
					Left(60).
					Right(60).
					AlignItems(ui.Center).
					Gap(8).
					Opacity(fade).
					ZIndex(4).
					Children(func() {
						buildAIAvatarImage(c, s, th, "ai-panel-avatar", avatarSz, amount > 0.85, func() {
							s.OpenExistingAvatarForEdit()
							s.AI.AvatarEditorOpen = true
						})
						buildChatNicknamePill(c, th, "ai-panel-name", s.AssistantName(), 20, 16, 5, func() {
							name := s.AssistantName()
							if name == app.DefaultAssistantName {
								s.AI.NameDraft = ""
							} else {
								s.AI.NameDraft = name
							}
							s.AI.NameEditorOpen = true
						})
					})
			} else {
				fade := clampF32((collapse-0.65)/0.35, 0, 1) * amount
				ui.Row(c.Key("ai-panel-header-pinned")).
					Absolute().
					Top(10).
					Left(64).
					Right(16).
					Height(36).
					AlignItems(ui.Center).
					Gap(10).
					Opacity(fade).
					ZIndex(4).
					Children(func() {
						buildAIAvatarImage(c, s, th, "ai-panel-avatar-sm", aiPanelAvatarSmall, false, func() {
							s.OpenExistingAvatarForEdit()
							s.AI.AvatarEditorOpen = true
						})
						buildChatNicknamePill(c, th, "ai-panel-name-sm", s.AssistantName(), 16, 10, 3, func() {
							name := s.AssistantName()
							if name == app.DefaultAssistantName {
								s.AI.NameDraft = ""
							} else {
								s.AI.NameDraft = name
							}
							s.AI.NameEditorOpen = true
						})
					})
			}
		})
	})

	// 头像编辑与名称编辑弹窗
	buildAIAvatarEditorDialog(c, s, th)
	buildAINameEditorDialog(c, s)
	buildAIDeleteSessionDialog(c, s)
}

func buildAIPanelHistory(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	md3e.TextWith(c, s.T("desktop.ai.historyHint"), md3e.TextOptions{
		Role:  tokens.BodySmall,
		Color: cs.OnSurfaceVariant,
	})
	if len(s.AI.Sessions) == 0 {
		theme.TonalSurfaceCard(c.Key("ai-history-empty"), func() {
			md3e.TextWith(c, s.T("desktop.ai.noHistory"), md3e.TextOptions{
				Role:  tokens.BodyMedium,
				Color: cs.OnSurfaceVariant,
			})
		}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusBentoCard})
		return
	}
	for _, rec := range s.AI.Sessions {
		rec := rec
		active := rec.ID == s.AI.ActiveSessionID
		bg := cs.SurfaceContainer
		if active {
			bg = cs.PrimaryContainer.Alpha(0.65)
		}
		preview := ""
		turns := 0
		for _, m := range rec.Messages {
			if m.Role == "user" {
				turns++
			}
			if preview == "" && strings.TrimSpace(m.Content) != "" {
				preview = strings.ReplaceAll(strings.TrimSpace(m.Content), "\n", " ")
			}
		}
		timeLabel := ""
		if rec.UpdatedAt > 0 {
			timeLabel = time.UnixMilli(rec.UpdatedAt).Format("1/2 15:04")
		}
		meta := s.T("desktop.ai.turnsFmt", "n", fmt.Sprintf("%d", turns))
		if timeLabel != "" {
			meta += " · " + timeLabel
		}

		theme.TonalSurfaceCard(c.Key("ai-hist-"+rec.ID), func() {
			ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
				ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
					md3e.TextWith(c, nonEmptyText(rec.Title, s.T("desktop.ai.newChatTitle")), md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
						MaxLines:   1,
					})
					if preview != "" {
						md3e.TextWith(c, preview, md3e.TextOptions{
							Role:     tokens.BodySmall,
							Color:    cs.OnSurfaceVariant,
							MaxLines: 1,
						})
					}
					md3e.TextWith(c, meta, md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant.Alpha(0.8),
					})
				})
				if md3e.IconButton(c.Key("ai-hist-del-"+rec.ID), s.T("desktop.ai.deleteChat"), symbols.Delete.Draw, md3e.IconButtonOptions{
					Variant: md3e.IconButtonStandard,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.AI.PendingDeleteSessionID = rec.ID
				}
			})
		}, theme.TonalSurfaceCardOptions{
			ContainerColor: bg,
			Padding:        14,
			Radius:         theme.RadiusCard,
			Label:          nonEmptyText(rec.Title, s.T("desktop.ai.newChatTitle")),
			OnClick:        func() { s.SelectAISession(rec.ID) },
		})
	}
}

func buildAIPanelSettings(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	configured := strings.TrimSpace(s.Config.LLM.APIKey) != "" || strings.TrimSpace(s.Settings.AIAPIKey) != ""

	// 顶部语义头卡
	theme.TonalSurfaceCard(c.Key("ai-panel-settings-head"), func() {
		ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Box(c).Size(38, 38).Radius(12).Background(cs.Surface).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
				if bmp := assets.AICopilotBitmap(); bmp != nil {
					md3e.Image(c, bmp, md3e.ImageOptions{Width: 26, Height: 26, Fit: ui.Contain, Label: "AI"})
				} else {
					ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.AutoAwesome.Draw(p, r, cs.Primary)
					})
				}
			})
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TextWith(c, s.T("desktop.ai.modelSettings"), md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnPrimaryContainer,
				})
				sub := s.T("desktop.ai.keyHintEmpty")
				if configured {
					sub = s.T("desktop.ai.keyHintSaved")
				}
				md3e.TextWith(c, sub, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnPrimaryContainer.Alpha(0.82),
				})
			})
		})
	}, theme.TonalSurfaceCardOptions{
		ContainerColor: cs.PrimaryContainer.Alpha(0.55),
		Padding:        14,
		Radius:         theme.RadiusBentoCard,
	})

	// API Key 输入
	keyIcon := symbols.Visibility.Draw
	keyLabel := s.T("desktop.ai.showKey")
	if s.Settings.ShowAPIKey {
		keyIcon = symbols.VisibilityOff.Draw
		keyLabel = s.T("desktop.ai.hideKey")
	}
	theme.TextInput(c, "ai-panel-api-key", &s.Settings.AIAPIKey, theme.TextInputOptions{
		Label:         "DeepSeek API Key",
		Placeholder:   "sk-...",
		LeadingIcon:   symbols.VpnKey.Draw,
		TrailingIcon:  keyIcon,
		TrailingLabel: keyLabel,
		Password:      !s.Settings.ShowAPIKey,
		OnTrailing:    func() { s.Settings.ShowAPIKey = !s.Settings.ShowAPIKey },
		OnChanged: func(string) {
			s.Settings.AIEnabled = true
			_ = s.SaveSettingsQuiet()
		},
	})

	// 隐私与功能开关
	theme.TonalSurfaceCard(c.Key("ai-panel-switches"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			switchRow := func(key, title, desc string, val *bool, onChange func(bool)) {
				ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TextWith(c, title, md3e.TextOptions{Role: tokens.BodyMedium, Emphasized: true})
						if desc != "" {
							md3e.TextWith(c, desc, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						}
					})
					prev := *val
					el := theme.LiquidGlassSwitch(c.Key(key), val).Label(title)
					if prev != *val || el.Changed() {
						onChange(*val)
					}
				})
			}

			consent := s.Config.LLM.Consent
			switchRow("ai-panel-consent", s.T("desktop.ai.consentTitle"), s.T("desktop.ai.consentDesc", "host", s.Config.ProviderHost()), &consent, func(v bool) {
				s.ToggleAIConsent(v)
			})
			switchRow("ai-panel-profile", s.T("desktop.ai.profileTitle"), s.T("desktop.ai.profileDesc"), &s.Settings.AISendProfile, func(bool) {
				_ = s.SaveSettingsQuiet()
			})
			switchRow("ai-panel-captcha", s.T("desktop.ai.captchaTitle"), s.T("desktop.ai.captchaDesc"), &s.Settings.AutoFillCaptcha, func(bool) {
				_ = s.SaveSettingsQuiet()
			})
			switchRow("ai-panel-silent", s.T("desktop.ai.silentTitle"), s.T("desktop.ai.silentDesc"), &s.Settings.AISilentLogin, func(bool) {
				_ = s.SaveSettingsQuiet()
			})
		})
	}, theme.TonalSurfaceCardOptions{
		ContainerColor: cs.SurfaceContainerHigh,
		Padding:        14,
		Radius:         theme.RadiusLarge,
	})

	// 可折叠兼容接口与模型配置
	advLabel := s.T("desktop.ai.advOpen")
	if s.AI.ShowAdvancedSettings {
		advLabel = s.T("desktop.ai.advClose")
	}
	if md3e.Button(c.Key("ai-panel-adv-toggle"), advLabel, md3e.ButtonOptions{
		Variant: md3e.ButtonText,
		Size:    tokens.SizeXS,
	}).Clicked() {
		s.AI.ShowAdvancedSettings = !s.AI.ShowAdvancedSettings
	}
	if s.AI.ShowAdvancedSettings {
		theme.TextInput(c, "ai-panel-base-url", &s.Settings.AIBaseURL, theme.TextInputOptions{
			Label:       s.T("desktop.ai.baseURLLabel"),
			Placeholder: "https://api.deepseek.com/v1",
			OnChanged:   func(string) { _ = s.SaveSettingsQuiet() },
		})
		theme.TextInput(c, "ai-panel-model", &s.Settings.AIModel, theme.TextInputOptions{
			Label:       s.T("desktop.ai.modelLabel"),
			Placeholder: "deepseek-chat",
			OnChanged:   func(string) { _ = s.SaveSettingsQuiet() },
		})
	}

	// 测试连接 + 底部操作栏
	ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
		testLabel := s.T("desktop.ai.testConn")
		if s.Settings.TestingAI {
			testLabel = s.T("desktop.ai.testingConn")
		}
		if md3e.Button(c.Key("ai-panel-test-btn"), testLabel, md3e.ButtonOptions{
			Variant:  md3e.ButtonOutlined,
			Size:     tokens.SizeXS,
			Disabled: s.Settings.TestingAI || !configured,
		}).Clicked() {
			s.TestAIConnection()
		}
		if configured {
			if md3e.Button(c.Key("ai-panel-clear-key"), s.T("desktop.ai.clearKey"), md3e.ButtonOptions{
				Variant: md3e.ButtonText,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.ClearAIKey()
			}
		}
		ui.Box(c).Grow(1)
		if md3e.Button(c.Key("ai-panel-save-btn"), s.T("desktop.ai.saveSettings"), md3e.ButtonOptions{
			Variant: md3e.ButtonFilled,
			Size:    tokens.SizeXS,
		}).Clicked() {
			s.Settings.AIEnabled = true
			_ = s.SaveSettingsQuiet()
			s.AI.PanelOpen = false
		}
	})

	if s.Settings.AITestMessage != "" {
		col := cs.Error
		if s.Settings.AITestOK {
			col = theme.SuccessColorsFor(th).Accent
		}
		md3e.TextWith(c, s.Settings.AITestMessage, md3e.TextOptions{Role: tokens.BodySmall, Color: col})
	}
}

func buildAIAvatarEditorDialog(c *ui.Context, s *app.State, th *md3e.Theme) {
	if !s.AI.AvatarEditorOpen {
		return
	}
	cs := th.Colors
	draft := s.AvatarDraft
	theme.AlertDialog(c.Key("ai-avatar-editor"), &s.AI.AvatarEditorOpen, md3e.AlertDialogOptions{
		Headline:       s.T("desktop.ai.avatarTitle"),
		SupportingText: s.T("desktop.ai.avatarSubtitle"),
		Width:          440,
		DismissOnScrim: !s.AI.AvatarMattingBusy,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				// 预览区（棋盘底 + 圆形边框实时预览）
				hasEditable := draft != nil
				showBorder := false
				hasTransparent := true
				if draft != nil {
					hasTransparent = draft.EffectiveTransparent()
					showBorder = draft.EffectiveBorder()
				} else if s.HasCustomAvatar() {
					hasTransparent = s.Dashboard.Layout.Appearance.AvatarTransparent
					showBorder = s.AssistantShowBorder()
				}

				previewRadius := float32(20)
				if showBorder {
					previewRadius = 86
				}
				ui.Row(c).FillWidth().Justify(ui.Center).Children(func() {
					box := ui.Box(c.Key("ai-avatar-preview-box")).
						Size(172, 172).
						Radius(previewRadius).
						Clip().
						Justify(ui.Center).
						AlignItems(ui.Center).
						Draw(func(p *ui.Painter, r ui.Rect) {
							// 透明棋盘格底
							p.Fill(r, cs.SurfaceContainerLowest, 0)
							const cell float32 = 12
							for y := r.Y; y < r.Y+r.H; y += cell {
								row := int((y - r.Y) / cell)
								for x := r.X; x < r.X+r.W; x += cell {
									col := int((x - r.X) / cell)
									if (row+col)%2 == 1 {
										p.Fill(ui.Rect{X: x, Y: y, W: min(cell, r.X+r.W-x), H: min(cell, r.Y+r.H-y)}, cs.SurfaceContainerHigh, 0)
									}
								}
							}
						})
					if showBorder {
						box.Border(2, cs.OutlineVariant)
					} else {
						box.Border(1, cs.OutlineVariant.Alpha(0.35))
					}
					box.Children(func() {
						if draft != nil {
							md3e.Image(c.Key("ai-avatar-draft-img"), draft.Preview(), md3e.ImageOptions{
								Width: 172, Height: 172, Fit: ui.Cover, Label: s.T("desktop.ai.avatarPreview"),
							})
						} else if bmp := s.AssistantImage(); bmp != nil {
							md3e.Image(c.Key("ai-avatar-cur-img"), bmp, md3e.ImageOptions{
								Width: 120, Height: 120, Fit: ui.Contain, Label: s.T("desktop.ai.avatarCurrent"),
							})
						}
						if s.AI.AvatarMattingBusy {
							ui.Box(c).Fill().Background(ui.RGBA(0, 0, 0, 120)).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
								md3e.TextWith(c, s.T("desktop.ai.mattingBusy"), md3e.TextOptions{Role: tokens.LabelLarge, Color: ui.Hex("#ffffff")})
							})
						}
					})
				})

				// 缩放与位置滑块
				if draft != nil {
					for _, sl := range []struct {
						key, name string
						val       *float64
						lo, hi    float64
					}{
						{"zoom", s.T("desktop.ai.zoom"), &draft.Zoom, 1, 4},
						{"x", s.T("desktop.ai.posX"), &draft.X, 0, 1},
						{"y", s.T("desktop.ai.posY"), &draft.Y, 0, 1},
					} {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
							ui.Box(c).Width(60).Children(func() {
								md3e.TextWith(c, sl.name, md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
							})
							md3e.Slider(c.Key("ai-crop-"+sl.key), sl.val, sl.lo, sl.hi, md3e.SliderOptions{Label: sl.name}).Grow(1)
						})
					}
				}

				// 选择图片 + 抠图/原图（统一高度单行）
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
					pickLabel := s.T("desktop.ai.pickImage")
					if hasEditable || s.HasCustomAvatar() {
						pickLabel = s.T("desktop.ai.changeImage")
					}
					pickBtn := md3e.Button(c.Key("ai-avatar-pick"), pickLabel, md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: aiImageSymbol.Draw,
						Disabled:    s.AI.AvatarMattingBusy,
					}).Grow(1).Basis(0)
					if pickBtn.Clicked() {
						s.PickAvatar()
					}
					if draft != nil && !draft.Animated {
						if draft.Matted == nil {
							matBtn := md3e.Button(c.Key("ai-avatar-matte"), s.T("desktop.ai.matte"), md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeS,
								LeadingIcon: aiWandSymbol.Draw,
								Disabled:    s.AI.AvatarMattingBusy,
							}).Grow(1).Basis(0)
							if matBtn.Clicked() {
								s.RunAvatarMatting(draft.Strength)
							}
						} else {
							undoBtn := md3e.Button(c.Key("ai-avatar-undo-matte"), s.T("desktop.ai.undoMatte"), md3e.ButtonOptions{
								Variant:  md3e.ButtonOutlined,
								Size:     tokens.SizeS,
								Disabled: s.AI.AvatarMattingBusy,
							}).Grow(1).Basis(0)
							if undoBtn.Clicked() {
								draft.Matted = nil
								draft.InvalidatePreview()
							}
						}
					}
				})

				// 抠图强度（三等分等高胶囊）
				if draft != nil && draft.Matted != nil && !draft.Animated {
					ui.Column(c).FillWidth().Gap(6).Padding(10, 12, 10, 12).Background(cs.SurfaceContainerHigh).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Children(func() {
						md3e.TextWith(c, s.T("desktop.ai.strength"), md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
						ui.Row(c).FillWidth().Gap(8).Children(func() {
							for _, lvl := range []app.MattingStrength{app.MattingSoft, app.MattingBalanced, app.MattingStrong} {
								selected := draft.Strength == lvl
								variant := md3e.ButtonOutlined
								if selected {
									variant = md3e.ButtonTonal
								}
								btn := md3e.Button(c.Key("ai-matte-lvl-"+lvl.Label()), lvl.Label(), md3e.ButtonOptions{
									Variant:  variant,
									Size:     tokens.SizeXS,
									Disabled: s.AI.AvatarMattingBusy,
								}).Grow(1).Basis(0)
								if btn.Clicked() && !selected {
									s.RunAvatarMatting(lvl)
								}
							}
						})
					})
				}

				// 圆形边框开关
				if hasEditable {
					ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(12).Padding(10, 14, 10, 14).Background(cs.SurfaceContainerHigh).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Children(func() {
						ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
							md3e.TextWith(c, s.T("desktop.ai.circleBorder"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
							desc := s.T("desktop.ai.borderOpaque")
							if hasTransparent {
								desc = s.T("desktop.ai.borderAlpha")
							}
							md3e.TextWith(c, desc, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						})
						borderVal := showBorder
						theme.LiquidGlassSwitch(c.Key("ai-avatar-border-switch"), &borderVal, md3e.SwitchOptions{
							Label:    s.T("desktop.ai.circleBorder"),
							Disabled: !hasTransparent || s.AI.AvatarMattingBusy,
						})
						if hasTransparent && borderVal != draft.Border {
							draft.Border = borderVal
						}
					})
				}

				// 底部按钮行
				ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(8).Children(func() {
					if s.HasCustomAvatar() {
						if md3e.Button(c.Key("ai-avatar-reset"), s.T("desktop.common.reset"), md3e.ButtonOptions{
							Variant:  md3e.ButtonText,
							Size:     tokens.SizeS,
							Disabled: s.AI.AvatarMattingBusy,
						}).Clicked() {
							s.SaveAvatar(nil)
							s.AI.AvatarEditorOpen = false
						}
					}
					ui.Box(c).Grow(1)
					if md3e.Button(c.Key("ai-avatar-cancel"), s.T("desktop.common.cancel"), md3e.ButtonOptions{
						Variant:  md3e.ButtonText,
						Size:     tokens.SizeS,
						Disabled: s.AI.AvatarMattingBusy,
					}).Clicked() {
						s.AvatarDraft = nil
						s.AI.AvatarEditorOpen = false
					}
					if md3e.Button(c.Key("ai-avatar-save"), s.T("desktop.common.save"), md3e.ButtonOptions{
						Variant:  md3e.ButtonFilled,
						Size:     tokens.SizeS,
						Disabled: draft == nil || s.AI.AvatarMattingBusy,
					}).Clicked() {
						s.SaveAvatarDraft(draft)
						s.AI.AvatarEditorOpen = false
					}
				})
			})
		},
	})
}

func buildAINameEditorDialog(c *ui.Context, s *app.State) {
	if !s.AI.NameEditorOpen {
		return
	}
	theme.AlertDialog(c.Key("ai-name-editor"), &s.AI.NameEditorOpen, md3e.AlertDialogOptions{
		Headline:       s.T("desktop.ai.nameTitle"),
		SupportingText: s.T("desktop.ai.nameSubtitle"),
		Width:          380,
		DismissOnScrim: true,
		Content: func() ui.Element {
			return theme.TextInput(c, "ai-name-input", &s.AI.NameDraft, theme.TextInputOptions{
				Placeholder: app.DefaultAssistantName,
				OnSubmitted: func(v string) {
					s.SetAssistantName(v)
					s.AI.NameEditorOpen = false
				},
			})
		},
		Dismiss: &md3e.DialogAction{Label: s.T("desktop.common.cancel")},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.save"),
			OnClick: func() {
				s.SetAssistantName(s.AI.NameDraft)
			},
		},
	})
}

func buildAIDeleteSessionDialog(c *ui.Context, s *app.State) {
	if s.AI.PendingDeleteSessionID == "" {
		return
	}
	open := true
	targetID := s.AI.PendingDeleteSessionID
	title := s.T("desktop.ai.thisChat")
	for _, rec := range s.AI.Sessions {
		if rec.ID == targetID && strings.TrimSpace(rec.Title) != "" {
			title = "「" + rec.Title + "」"
			break
		}
	}
	theme.AlertDialog(c.Key("ai-delete-session-confirm"), &open, md3e.AlertDialogOptions{
		Headline:       s.T("desktop.ai.deleteTitle"),
		SupportingText: s.T("desktop.ai.deleteBody", "title", title),
		DismissOnScrim: true,
		Dismiss:        &md3e.DialogAction{Label: s.T("desktop.common.cancel"), OnClick: func() { s.AI.PendingDeleteSessionID = "" }},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.delete"),
			OnClick: func() {
				s.DeleteAISession(targetID)
				s.AI.PendingDeleteSessionID = ""
			},
		},
	})
	if !open {
		s.AI.PendingDeleteSessionID = ""
	}
}
