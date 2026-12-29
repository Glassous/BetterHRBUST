package ui

import (
	"fmt"
	"math"
	"math/rand/v2"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

var (
	scenicWhite = ui.Hex("#FFFFFF")
	scenicMist  = ui.Hex("#FFFFFF").Alpha(0.86)
	scenicFaint = ui.Hex("#FFFFFF").Alpha(0.68)
)

type scenicSpeck struct {
	x, y, a, b float32
}

type scenicParticle struct {
	x, y, radius, speed, phase float32
}

type scenicOrb struct {
	x, y, radius, opacity, glow float32
	color                       ui.Color
}

func (o scenicOrb) illumination(u, v float32) float32 {
	dx := (o.x - u) / 0.31
	dy := (o.y - v) / 0.45
	d := 1 - dx*dx - dy*dy
	if d < 0 {
		return 0
	}
	return o.glow * d
}

type scenicSkyLayout struct {
	sun  scenicOrb
	moon scenicOrb
}

func (l scenicSkyLayout) dominant() scenicOrb {
	if l.sun.glow >= l.moon.glow {
		return l.sun
	}
	return l.moon
}

// buildDashboardScenicIsland 渲染桌面端概览页顶部的独立圆角风景岛：
// 保持外层 pageContainer 现有内间距不贴边，上部为哈尔滨天文昼夜动态风景画与问候/同步栏，
// 下部无缝衔接深色底「今日/明日课程焦点」（取代原独立 Hero 卡）。
func buildDashboardScenicIsland(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) ui.Element {
	s.EnsureDashboardCoverLoaded()
	d := &s.Dashboard
	hasCover := dashboardHasCover(s)
	transparentCover := hasCover && d.CoverTransparent
	heroInk := resolveScenicHeroInk(th, s, transparentCover)
	coverBmp := d.CoverBitmap
	editorOpen := d.CoverEditorOpen
	spec := s.DashboardSceneSpec()
	festivalMeta, hasFestival := query.FestivalThemeByID(spec.FestivalID)
	if !hasFestival {
		adv := s.ScheduleAdvance()
		rawTable := s.Snapshot.Timetable(false)
		hasTableData := len(rawTable.Cells) > 0 || len(rawTable.Unarranged) > 0 || len(s.Snapshot.CustomCourses()) > 0
		if (summary.Semester.Holiday || (hasTableData && adv.SemesterCoursesFinished)) && !adv.HasUpcomingExams {
			if adv.HolidaySeason == "winter" {
				spec = spec.WithVacation("winter")
			} else {
				spec = spec.WithVacation("summer")
			}
		}
	}
	ink := theme.ComputeSceneColors(spec)

	customizing := s.Dashboard.Customizing && !s.Dashboard.CoverEditorOpen
	extraHeight := s.EffectiveDashboardHeaderExtra()
	topMinH := float32(320) + extraHeight
	topBottomPad := float32(148)
	if hasFestival || spec.VacationTheme != "" {
		topMinH = 348 + extraHeight
		topBottomPad = 168
	}

	island := ui.Column(c.Key("dash-scenic-island")).
		FillWidth().
		MinWidth(0).
		Radius(theme.ScaledRadius(c, theme.RadiusHero)).
		Clip()
	if !hasCover {
		island = island.Background(ink.Base)
	}
	isDynamicPlayer := hasCover && app.DashboardCoverIsDynamic(d.Layout.CoverKind) && d.CoverPlayer != nil
	if editorOpen {
		var islandRef ui.Handle
		island = island.Bind(&islandRef)
		island.HandleInput(func(ev ui.InputEvent) bool {
			fw, fh := d.HeaderWidth, d.HeaderHeight
			if fw <= 0 || fh <= 0 {
				if b := islandRef.Bounds(c); b.W > 0 && b.H > 0 {
					fw, fh = b.W, b.H
				}
			}
			switch ev.Kind {
			case ui.InputPointerDown:
				if ev.Button != 0 {
					return false
				}
				d.CoverDragActive = true
				d.CoverLastX = ev.X
				d.CoverLastY = ev.Y
				return true
			case ui.InputPointerMove:
				if !d.CoverDragActive {
					return false
				}
				dx := ev.X - d.CoverLastX
				dy := ev.Y - d.CoverLastY
				d.CoverLastX = ev.X
				d.CoverLastY = ev.Y
				if fw > 0 && fh > 0 {
					s.PanDashboardCover(dx, dy, fw, fh)
				}
				return true
			case ui.InputPointerUp:
				if !d.CoverDragActive {
					return false
				}
				d.CoverDragActive = false
				return true
			case ui.InputScroll:
				if fw <= 0 || fh <= 0 {
					return true
				}
				factor := clampF32(1-ev.DY*0.002, 0.35, 2.8)
				s.ZoomDashboardCover(ev.X, ev.Y, fw, fh, factor)
				return true
			case ui.InputZoom:
				if fw <= 0 || fh <= 0 {
					return true
				}
				s.ZoomDashboardCover(ev.X, ev.Y, fw, fh, ev.Scale)
				return true
			}
			return false
		})
	}
	island.Children(func() {
		// 封面背景层放在圆角裁剪容器内部（ZIndex=0），确保自定义封面保持圆角；动态封面仅由 Video 层渲染，避免透明帧叠加静态首帧重影。
		if isDynamicPlayer {
			buildDashboardCoverVideoLayer(c, s, th, ink)
		} else if hasCover {
			ui.Box(c.Key("dash-cover-static-layer")).
				Absolute().Left(0).Right(0).Top(0).Bottom(0).
				ZIndex(0).IgnoreInput(true).
				Draw(func(p *ui.Painter, r ui.Rect) {
					drawDashboardCoverHero(p, r, coverBmp, s, ink)
				})
		}
		// 上半部分：动态风景画背景（在容器 Draw 中先于子层绘制）+ 问候/标题/日期/同步状态前景
		geometry := localScenicGeometry(island)
		ui.Box(c.Key("dash-scenic-hero")).
			ZIndex(1).
			FillWidth().
			MinHeight(topMinH).
			Draw(func(p *ui.Painter, r ui.Rect) {
				if r.W <= 0 || r.H <= 0 || hasCover {
					return
				}
				t := float32(0)
				preset := d.Layout.Appearance.Seed() != "" && !hasFestival && spec.VacationTheme == ""
				animate := !preset && spec.MotionEnabled && !p.Preferences().ReduceMotion && p.Visible().H > 0
				if animate {
					p.AnimationFrame()
					t = float32(math.Mod(float64(p.Now().UnixNano())/1e9, 3600.0))
				}
				if a := d.Layout.Appearance; preset {
					drawLandscape(p, r, a.Landscape, spec.Sky.Darkness(), spec.Sky.Day())
				} else {
					geometry.draw(p, r, spec, ink, hasFestival, t)
				}
			}).
			Children(func() {
				// 顶部前景信息层
				ui.Row(c).
					FillWidth().
					Justify(ui.SpaceBetween).
					AlignItems(ui.Start).
					Wrap().
					Gap(14).
					Padding(22, 24, topBottomPad, 24).
					Children(func() {
						// 左侧：问候/副标题、主标题、日期与学期周次胶囊（自定义态可移除）
						if s.IsDashboardItemHidden(app.DashboardHeaderGreeting) {
							ui.Box(c).Grow(1)
						} else {
							greeting := ui.Column(c.Key("dash-greeting-area")).Grow(1).MinWidth(220).Gap(4)
							if customizing {
								greeting = greeting.DrawOver(func(p *ui.Painter, r ui.Rect) {
									if r.W <= 0 || r.H <= 0 {
										return
									}
									p.Fill(ui.Rect{X: r.X - 8, Y: r.Y - 6, W: r.W + 16, H: r.H + 12}, ui.Hex("#000000").Alpha(0.12), 24)
									p.Stroke(ui.Rect{X: r.X - 8, Y: r.Y - 6, W: r.W + 16, H: r.H + 12}, ui.Hex("#FFFFFF").Alpha(0.55), 24, 1.4)
								})
							}
							greeting.Children(func() {
								if hasFestival {
									md3e.BodyText(c, festivalMeta.Subtitle, md3e.TextOptions{
										Role:       tokens.BodyMedium,
										Emphasized: true,
										Color:      heroInk.Sub,
									})
									md3e.HeadlineText(c, festivalMeta.Title, md3e.TextOptions{
										Role:       tokens.HeadlineLarge,
										Emphasized: true,
										Color:      heroInk.Title,
									})
								} else {
									name := strings.TrimSpace(summary.Profile.RealName)
									greet := app.GreetingText(s.Clock.MinuteOfDay)
									if name != "" {
										greet += "，" + name
									}
									md3e.BodyText(c, greet, md3e.TextOptions{
										Role:       tokens.BodyMedium,
										Emphasized: true,
										Color:      heroInk.Sub,
									})
									md3e.HeadlineText(c, "概览", md3e.TextOptions{
										Role:       tokens.HeadlineLarge,
										Emphasized: true,
										Color:      heroInk.Title,
									})
								}

								dateText := fmt.Sprintf("%d月%d日  %s", s.Clock.Today.Month, s.Clock.Today.Day, query.WeekdayNames[s.Clock.Today.Weekday()])
								ui.Row(c).Gap(10).AlignItems(ui.Center).Wrap().Padding(2, 0, 0, 0).Children(func() {
									md3e.LabelText(c, dateText, md3e.TextOptions{
										Role:        tokens.LabelLarge,
										Emphasized:  true,
										Color:       heroInk.Sub,
										TabularNums: true,
									})
									if summary.Semester.Label != nil {
										weekText := *summary.Semester.Label
										if summary.Semester.TeachingWeek != nil {
											weekText = fmt.Sprintf("%s · 第 %d 周", *summary.Semester.Label, *summary.Semester.TeachingWeek)
										} else if summary.Semester.Holiday {
											weekText = *summary.Semester.Label + " · 假期"
										}
										theme.MetricPill(c, weekText, theme.MetricPillOptions{
											ContainerColor: heroInk.PillBg,
											ContentColor:   heroInk.Title,
											Icon:           symbols.CalendarToday.Draw,
											TabularNums:    true,
										})
									}
								})
								if customizing {
									remove := md3e.IconButton(c.Key("dash-remove-greeting"), "移除顶部概览文字", symbols.Close.Draw, md3e.IconButtonOptions{
										Variant: md3e.IconButtonFilled,
										Size:    tokens.SizeXS,
									}).Absolute().Top(0).Right(0).ZIndex(30)
									if remove.Clicked() {
										s.RemoveDashboardItem(app.DashboardHeaderGreeting)
									}
								}
							})
						}

						// 右侧为正常态三点菜单按钮预留 48dp 锚点空间；自定义态额外避让右上角操作列。
						spacerW := float32(48)
						if customizing {
							spacerW = 200
						}
						ui.Box(c).Size(spacerW, 48).Shrink(0)
					})
			})

		// 底部无缝融合的「今日/明日课程焦点」（无分割线，直接承接风景画底部 ink.Base）
		buildScenicCourseFooter(c, s, th, summary)
	})
	if b := island.LayoutBounds(); b.W > 0 || b.H > 0 {
		d.HeaderWidth, d.HeaderHeight = b.W, b.H
	}
	return island
}

func dashboardHasCover(s *app.State) bool {
	d := &s.Dashboard
	if !s.UsingCover() || strings.TrimSpace(d.Layout.CoverFile) == "" {
		return false
	}
	if app.NormalizeDashboardCoverKind(d.Layout.CoverKind) == app.DashboardCoverKindStatic {
		return d.CoverBitmap != nil
	}
	return true
}

// buildScenicCourseFooter 在风景岛底部深色区域渲染今日/明日课程焦点或假期空态；
// 有封面时叠加与 Android CourseGlass 对齐的液态玻璃（顶部 56dp 羽化），自定义态可移除并带外扩编辑框。
func buildScenicCourseFooter(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) {
	if s.IsDashboardItemHidden(app.DashboardHeaderCourses) {
		return
	}
	cover := dashboardHasCover(s)
	customizing := s.Dashboard.Customizing && !s.Dashboard.CoverEditorOpen
	editor := s.Dashboard.CoverEditorOpen
	if !cover && !customizing && !editor {
		buildScenicCourseFooterContent(c, s, th, summary)
		return
	}
	box := ui.Box(c.Key("dash-courses-area")).FillWidth().MinWidth(0).ZIndex(1)
	if cover {
		box.Children(func() {
			buildScenicCourseGlass(c, s, th)
		})
	}
	if customizing {
		box.DrawOver(func(p *ui.Painter, r ui.Rect) {
			if r.W <= 0 || r.H <= 0 {
				return
			}
			p.Fill(ui.Rect{X: r.X + 10, Y: r.Y + 2, W: r.W - 20, H: r.H - 4}, ui.Hex("#000000").Alpha(0.12), 24)
			p.Stroke(ui.Rect{X: r.X + 10, Y: r.Y + 2, W: r.W - 20, H: r.H - 4}, ui.Hex("#FFFFFF").Alpha(0.55), 24, 1.4)
		})
	}
	box.Children(func() {
		content := ui.Box(c.Key("dash-courses-content")).FillWidth().ZIndex(1)
		if customizing || editor {
			content.IgnoreInput(true)
		}
		content.Children(func() {
			buildScenicCourseFooterContent(c, s, th, summary)
		})
		if customizing {
			remove := md3e.IconButton(c.Key("dash-remove-courses"), "移除课程表预告", symbols.Close.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonFilled,
				Size:    tokens.SizeXS,
			}).Absolute().Top(8).Right(24).ZIndex(30)
			if remove.Clicked() {
				s.RemoveDashboardItem(app.DashboardHeaderCourses)
			}
		}
	})
}

// buildScenicCourseFooterContent 在风景岛底部区域渲染今日/明日课程焦点或假期空态。
func buildScenicCourseFooterContent(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) {
	heroInk := resolveScenicHeroInk(th, s, dashboardHasCover(s) && s.Dashboard.CoverTransparent)
	displayCourses := summary.TodayCourses
	isTomorrowMode := false
	var adv query.ScheduleAdvanceStatus
	if len(displayCourses) == 0 {
		adv = s.ScheduleAdvance()
		if !summary.Semester.Holiday && !adv.SemesterCoursesFinished && adv.HasNextDayWeek && len(adv.NextDayCourses) > 0 {
			displayCourses = adv.NextDayCourses
			isTomorrowMode = true
		}
	}

	if len(displayCourses) == 0 {
		rawTable := s.Snapshot.Timetable(false)
		hasTableData := len(rawTable.Cells) > 0 || len(rawTable.Unarranged) > 0 || len(s.Snapshot.CustomCourses()) > 0
		isHolidayEgg := hasTableData && (summary.Semester.Holiday || adv.SemesterCoursesFinished) && !adv.HasUpcomingExams

		ui.Row(c.Key("dash-today-hero")).
			FillWidth().
			Padding(6, 24, 24, 24).
			Justify(ui.SpaceBetween).
			AlignItems(ui.Center).
			Wrap().
			Gap(16).
			Children(func() {
				ui.Row(c).Grow(1).MinWidth(240).Gap(14).AlignItems(ui.Center).Children(func() {
					theme.OrganicIconBadge(c, symbols.CalendarToday.Draw, theme.OrganicIconBadgeOptions{
						Shape:          theme.OrganicClover4Leaf,
						Size:           44,
						ContainerColor: heroInk.PillBgSoft,
						IconColor:      heroInk.Title,
					})
					ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
							title := "今日课程已全部结束"
							if isHolidayEgg || summary.Semester.Holiday || adv.SemesterCoursesFinished {
								title = "假期快乐"
							}
							md3e.TitleText(c, title, md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      heroInk.Title,
							})
							if !isHolidayEgg {
								theme.MetricPill(c, "今日课程焦点", theme.MetricPillOptions{
									ContainerColor: heroInk.PillBgSoft,
									ContentColor:   heroInk.Sub,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})
						sub := "放松一下，或提前浏览本周课表与空教室自习"
						if isHolidayEgg {
							if adv.HolidaySeason == "winter" {
								sub = "去享受寒假吧"
							} else {
								sub = "去享受暑假吧"
							}
						} else if summary.Semester.Holiday {
							sub = "当前不在教学周内，可前往课表或成绩页核对下学期安排"
						} else if adv.SemesterCoursesFinished {
							sub = "本学期课程已全部结束，祝你假期快乐！"
						}
						md3e.BodyText(c, sub, md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: heroInk.Sub,
						})
					})
				})

				ui.Row(c).Gap(8).AlignItems(ui.Center).Shrink(0).Children(func() {
					if scenicActionPill(c, "dash-empty-classroom", "自习教室", symbols.Explore.Draw, false, heroInk) {
						s.Navigate("classrooms")
					}
					if scenicActionPill(c, "dash-empty-timetable", "完整课表", symbols.CalendarToday.Draw, true, heroInk) {
						s.Navigate("timetable")
					}
				})
			})
		return
	}

	first := displayCourses[0]
	ckey := academic.CourseKeyOfCell(first)
	// 非透明封面统一落在深色风景/玻璃底上，透明封面跟随页面明暗主题色板。
	cc := s.Palette.CardColors(ckey, heroInk.CourseDark, false)
	slotText := academic.CombineSlotTime(first.SectionIndex)
	if first.CustomTime != "" {
		slotText = first.CustomTime
	}
	if slotText == "" {
		slotText = first.SectionLabel
	}

	courseBtn := ui.ButtonBase(c.Key("dash-today-hero")).
		FillWidth().
		Padding(8, 24, 24, 24).
		FocusRing(false).
		Label("今日课程焦点，点击进入课程表")
	if courseBtn.Hovered() {
		courseBtn.Background(heroInk.HoverBg)
	}
	courseBtn.Children(func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			// 顶栏：状态点 + 下一节/明日第一节 + 时间段胶囊 + 类型标签 | 右侧焦点提示与节数
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
					ui.Box(c).Size(8, 8).Radius(4).Background(cc.Accent).Shrink(0)
					leadLabel := "下一节"
					if isTomorrowMode {
						leadLabel = "明日第一节"
					}
					md3e.LabelText(c, leadLabel, md3e.TextOptions{
						Role:       tokens.LabelLarge,
						Emphasized: true,
						Color:      heroInk.Title,
					})
					if slotText != "" {
						theme.MetricPill(c, slotText, theme.MetricPillOptions{
							ContainerColor: heroInk.PillBgSoft,
							ContentColor:   heroInk.Title,
							Icon:           symbols.Schedule.Draw,
							TabularNums:    true,
						})
					}
					if first.Category == "lab" {
						theme.MetricPill(c, "实验", theme.MetricPillOptions{
							ContainerColor: heroInk.PillBgStrong,
							ContentColor:   heroInk.Title,
						})
					} else if first.IsCustom {
						theme.MetricPill(c, "自定", theme.MetricPillOptions{
							ContainerColor: heroInk.PillBgStrong,
							ContentColor:   heroInk.Title,
						})
					}
					if first.IsRescheduled {
						theme.MetricPill(c, "调课", theme.MetricPillOptions{
							ContainerColor: heroInk.ReschedBg,
							ContentColor:   heroInk.ReschedFg,
						})
					}
				})

				ui.Row(c).Gap(8).AlignItems(ui.Center).Shrink(0).Children(func() {
					focusLabel := "今日课程焦点"
					countText := fmt.Sprintf("%d 节待上", len(displayCourses))
					if isTomorrowMode {
						focusLabel = "明日课程预告"
						countText = fmt.Sprintf("明日 %d 节", len(displayCourses))
					}
					md3e.LabelText(c, focusLabel, md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: heroInk.Faint,
					})
					theme.MetricPill(c, countText, theme.MetricPillOptions{
						ContainerColor: heroInk.PillBgSoft,
						ContentColor:   heroInk.Title,
						TabularNums:    true,
					})
				})
			})

			// 主体：高亮竖条 + 大号课程名 + 地点/教师/周次 + 跳转箭头
			ui.Column(c).FillWidth().Gap(6).Children(func() {
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
					ui.Box(c).Size(3.5, 22).Radius(2).Background(cc.Accent).Shrink(0)
					ui.Box(c).Grow(1).MinWidth(0).Children(func() {
						md3e.HeadlineText(c, first.CourseName, md3e.TextOptions{
							Role:       tokens.HeadlineSmall,
							Emphasized: true,
							Color:      heroInk.Title,
							MaxLines:   2,
						})
					})
					ui.Box(c).Size(18, 18).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.ChevronRight.Draw(p, r, heroInk.Sub)
					})
				})

				ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Wrap().Children(func() {
					if first.Location != "" {
						ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
							ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.NearMe.Draw(p, r, heroInk.Sub)
							})
							md3e.BodyText(c, first.Location, md3e.TextOptions{
								Role:       tokens.BodyMedium,
								Emphasized: true,
								Color:      heroInk.Sub,
							})
						})
					}
					if first.Teacher != "" {
						ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
							ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Person.Draw(p, r, heroInk.Sub)
							})
							md3e.BodyText(c, first.Teacher, md3e.TextOptions{
								Role:  tokens.BodyMedium,
								Color: heroInk.Sub,
							})
						})
					}
					if first.Weeks != "" {
						md3e.LabelText(c, first.Weeks, md3e.TextOptions{
							Role:        tokens.LabelMedium,
							Color:       heroInk.Faint,
							TabularNums: true,
						})
					}
				})
			})

			// 后续最多 2 节紧凑预告
			if len(displayCourses) > 1 {
				ui.Box(c).FillWidth().Height(1).Background(heroInk.Divider)
				ui.Column(c).FillWidth().Gap(6).Children(func() {
					limit := min(len(displayCourses), 3)
					for i := 1; i < limit; i++ {
						later := displayCourses[i]
						laterSlot := academic.CombineSlotTime(later.SectionIndex)
						if later.CustomTime != "" {
							laterSlot = later.CustomTime
						}
						if laterSlot == "" {
							laterSlot = later.SectionLabel
						}
						ui.Row(c.Key(fmt.Sprintf("dash-course-%d", i))).
							FillWidth().
							Justify(ui.SpaceBetween).
							AlignItems(ui.Center).
							Gap(10).
							Children(func() {
								ui.Row(c).Grow(1).MinWidth(0).Gap(10).AlignItems(ui.Center).Children(func() {
									md3e.LabelText(c, laterSlot, md3e.TextOptions{
										Role:        tokens.LabelMedium,
										Emphasized:  true,
										Color:       heroInk.Sub,
										TabularNums: true,
									})
									md3e.BodyText(c, later.CourseName, md3e.TextOptions{
										Role:       tokens.BodyMedium,
										Emphasized: true,
										Color:      heroInk.Title,
										MaxLines:   1,
									})
								})
								if later.Location != "" {
									md3e.LabelText(c, later.Location, md3e.TextOptions{
										Role:     tokens.LabelSmall,
										Color:    heroInk.Sub,
										MaxLines: 1,
									})
								}
							})
					}
					if len(displayCourses) > 3 {
						md3e.LabelText(c, fmt.Sprintf("还有 %d 节课程 · 点击查看完整课表", len(displayCourses)-3), md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: heroInk.Faint,
						})
					}
				})
			}
		})
	})
	if courseBtn.Clicked() {
		s.Navigate("timetable")
	}
}

type scenicHeroInk struct {
	Title        ui.Color
	Sub          ui.Color
	Faint        ui.Color
	PillBg       ui.Color
	PillBgSoft   ui.Color
	PillBgStrong ui.Color
	Divider      ui.Color
	HoverBg      ui.Color
	Border       ui.Color
	ActionBg     ui.Color
	ActionPrimBg ui.Color
	ActionPrimFg ui.Color
	ReschedBg    ui.Color
	ReschedFg    ui.Color
	CourseDark   bool
}

func resolveScenicHeroInk(th *md3e.Theme, s *app.State, transparentCover bool) scenicHeroInk {
	if !transparentCover {
		return scenicHeroInk{
			Title:        scenicWhite,
			Sub:          scenicMist,
			Faint:        scenicFaint,
			PillBg:       scenicWhite.Alpha(0.16),
			PillBgSoft:   scenicWhite.Alpha(0.14),
			PillBgStrong: scenicWhite.Alpha(0.18),
			Divider:      scenicWhite.Alpha(0.14),
			HoverBg:      scenicWhite.Alpha(0.05),
			Border:       scenicWhite.Alpha(0.28),
			ActionBg:     scenicWhite.Alpha(0.12),
			ActionPrimBg: scenicWhite.Alpha(0.22),
			ActionPrimFg: scenicWhite,
			ReschedBg:    ui.Hex("#FCD34D").Alpha(0.24),
			ReschedFg:    ui.Hex("#FEF08A"),
			CourseDark:   true,
		}
	}
	cs := th.Colors
	warnPal, _ := theme.HarmonizedWarningColors(s.SeedColor, th.Dark)
	return scenicHeroInk{
		Title:        cs.OnSurface,
		Sub:          cs.OnSurfaceVariant,
		Faint:        cs.OnSurfaceVariant.Alpha(0.78),
		PillBg:       cs.SurfaceContainerHigh.Alpha(0.78),
		PillBgSoft:   cs.SurfaceContainerHigh.Alpha(0.72),
		PillBgStrong: cs.SecondaryContainer.Alpha(0.82),
		Divider:      cs.OutlineVariant.Alpha(0.55),
		HoverBg:      cs.OnSurface.Alpha(0.05),
		Border:       cs.OutlineVariant.Alpha(0.55),
		ActionBg:     cs.SurfaceContainerHigh.Alpha(0.72),
		ActionPrimBg: cs.PrimaryContainer.Alpha(0.88),
		ActionPrimFg: cs.OnPrimaryContainer,
		ReschedBg:    warnPal.Container,
		ReschedFg:    warnPal.Content,
		CourseDark:   th.Dark,
	}
}

func scenicActionPill(c *ui.Context, key, label string, icon md3e.IconDraw, primary bool, heroInk scenicHeroInk) bool {
	bg := heroInk.ActionBg
	border := heroInk.Border
	fg := heroInk.Title
	if primary {
		bg = heroInk.ActionPrimBg
		border = heroInk.Border
		fg = heroInk.ActionPrimFg
	}
	btn := ui.ButtonBase(c.Key(key)).
		Radius(theme.RadiusPill).
		Padding(7, 14, 7, 12).
		Background(bg).
		Border(1, border).
		Label(label)
	if btn.Hovered() {
		btn.Background(heroInk.PillBgStrong)
	}
	btn.Children(func() {
		ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
			if icon != nil {
				ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					icon(p, r, fg)
				})
			}
			md3e.LabelText(c, label, md3e.TextOptions{
				Role:       tokens.LabelLarge,
				Emphasized: true,
				Color:      fg,
			})
		})
	})
	return btn.Clicked()
}

// =============================================================================
// 风景画几何缓存与渲染器（对齐 Android ScenicLandscape / CelestialRenderer / SeasonalParticles）
// =============================================================================

type scenicCacheKey struct {
	seed   int64
	season theme.Season
	snow   bool
	width  int
	height int
}

type scenicRidgeLayer struct {
	ridge ui.Path
	crest ui.Path
	ice   ui.Path
	trees ui.Path
}

// 每个场景只保留一组纹理。树冠的摆动在纹理外做平移，避免反复细分大量圆弧。
type scenicLight struct {
	colors theme.SceneColors
	color  ui.Color
	glow   float32
}

type scenicLayer[K comparable] struct {
	box    ui.Rect
	key    K
	canvas *ui.Canvas
}

func (l *scenicLayer[K]) paint(p *ui.Painter, box ui.Rect, key K, draw func(*ui.Painter)) {
	if !p.Accelerated() || box.W <= 0 || box.H <= 0 {
		draw(p)
		return
	}
	scale := min(p.Scale(), 4096/box.W, 2048/box.H)
	w, h := max(1, int(box.W*scale+0.5)), max(1, int(box.H*scale+0.5))
	var cw, ch int
	if l.canvas != nil {
		cw, ch = l.canvas.Size()
	}
	resize := cw != w || ch != h
	if resize {
		l.canvas = ui.NewCanvas(w, h)
	}
	if resize || l.key != key {
		l.key = key
		l.canvas.Draw(p, func(cp *ui.Painter) {
			transform := ui.Translation(-box.X, -box.Y).Then(ui.Scaling(float32(w)/box.W, float32(h)/box.H))
			cp.Transform(transform, 0, 0, func() { draw(cp) })
		})
	}
	p.Image(l.canvas.Bitmap(), box, ui.FillBox)
}

type scenicGeomCache struct {
	key       scenicCacheKey
	dots      []scenicSpeck
	particles []scenicParticle
	layers    [4]scenicRidgeLayer
	mountains scenicLayer[scenicLight]
	foliage   [3]scenicLayer[ui.Color]
	shore     ui.Path
	pine      ui.Path
	frost     ui.Path
	crowns    [3]ui.Path
	campus    ui.Path
	windows   [3]ui.Path
	towerX    float32
	floorY    float32
	unit      float32
}

// 概览和主题缩略图各自保留路径，避免同时显示时互相挤掉缓存。
type scenicGeometry struct {
	current   *scenicGeomCache
	lastWidth int
	settleAt  time.Time
}

func localScenicGeometry(e ui.Element) *scenicGeometry {
	return ui.Local(e, "scenic-geometry", func() scenicGeometry { return scenicGeometry{} })
}

func (cache *scenicGeometry) get(spec theme.DashboardSceneSpec, w, h float32, now time.Time) *scenicGeomCache {
	key := scenicCacheKey{
		seed:   spec.DailySeed,
		season: spec.Season,
		snow:   spec.SnowEnabled,
		width:  max(1, int(math.Round(float64(w)))),
		height: int(math.Round(float64(h))),
	}
	// 侧栏推挤时沿用同一组山林路径，宽度稳定后再按最终尺寸生成。
	// 同一帧可能多次调用 Draw，不能用连续两次宽度相同来判断动画结束。
	if cache.lastWidth != key.width {
		cache.lastWidth = key.width
		cache.settleAt = now.Add(80 * time.Millisecond)
	}
	if g := cache.current; g != nil {
		previous := g.key
		if now.Before(cache.settleAt) {
			previous.width = key.width
		}
		if previous == key {
			return g
		}
	}
	cache.current = buildScenicGeom(key, float32(key.width), h)
	return cache.current
}

func (g *scenicGeomCache) placement(r ui.Rect) ui.Transform {
	pos := ui.Translation(r.X, r.Y)
	if int(math.Round(float64(r.W))) == g.key.width {
		return pos
	}
	return ui.Scaling(r.W/float32(g.key.width), 1).Then(pos)
}

func newSeededRand(seed int64) *rand.Rand {
	u := uint64(seed)
	return rand.New(rand.NewPCG(u^0x9E3779B97F4A7C15, (u<<13)^0xBF58476D1CE4E5B9))
}

func buildScenicGeom(key scenicCacheKey, w, h float32) *scenicGeomCache {
	g := &scenicGeomCache{key: key}

	// 180 个确定性星点/云朵/波纹种子
	dotRng := newSeededRand(key.seed)
	g.dots = make([]scenicSpeck, 180)
	for i := range g.dots {
		g.dots[i] = scenicSpeck{
			x: dotRng.Float32(),
			y: dotRng.Float32(),
			a: dotRng.Float32(),
			b: dotRng.Float32(),
		}
	}

	// 季节粒子种子
	pRng := newSeededRand(key.seed + 31)
	pCount := 13 + pRng.IntN(9)
	if key.snow {
		pCount = 81
	}
	g.particles = make([]scenicParticle, pCount)
	for i := range g.particles {
		rv := pRng.Float32()
		vv := pRng.Float32()
		var radius, speed float32
		switch {
		case !key.snow:
			radius, speed = 2+rv*2, 9+vv*12
		case i < 45:
			radius, speed = 0.5+rv*0.5, 6+vv*8
		case i < 71:
			radius, speed = 1+rv, 15+vv*13
		default:
			radius, speed = 2+rv*1.5, 28+vv*18
		}
		g.particles[i] = scenicParticle{
			x:      pRng.Float32(),
			y:      pRng.Float32(),
			radius: radius,
			speed:  speed,
			phase:  pRng.Float32() * 6.283185,
		}
	}

	// 4 层远山山脊、松林与冬季积雪
	for layer := 0; layer < 4; layer++ {
		rng := newSeededRand(key.seed + int64(71*layer))
		l := &g.layers[layer]
		phase := rng.Float32() * 6
		count := max(int(w/3), 64)
		var jitter, lastY float32
		l.ridge.MoveTo(0, h)
		for i := 0; i <= count; i++ {
			u := float32(i) / float32(count)
			jitter = jitter*0.82 + (rng.Float32()-0.5)*0.021
			edge := float32(math.Abs(float64(u-0.57))) * 1.8
			y := h * (0.676 + 0.046*float32(layer) - edge*0.153 +
				0.031*float32(math.Sin(float64(u*16+phase))) +
				0.014*float32(math.Sin(float64(u*50+phase))) + jitter)
			x := w * u
			l.ridge.LineTo(x, y)
			if i == 0 {
				l.crest.MoveTo(x, y)
			} else {
				l.crest.LineTo(x, y)
			}
			if layer < 2 && key.snow && i > 0 {
				spread := 1.4 + 1.2*float32(math.Sin(float64(44*u+phase))) + rng.Float32()*2
				prevX := x - w/float32(count)
				l.ice.MoveTo(prevX, lastY)
				l.ice.LineTo(x, y)
				l.ice.LineTo(x, y+spread)
				l.ice.LineTo(prevX, lastY+spread*0.7)
				l.ice.Close()
			}
			lastY = y
			if layer >= 2 && i%2 == 0 {
				tall := (0.012 + rng.Float32()*0.066) * h * (0.33 + edge)
				addPinePath(&l.trees, x, y+2, tall, tall*0.38)
			}
		}
		l.ridge.LineTo(w, h)
		l.ridge.LineTo(0, h)
		l.ridge.Close()
	}

	// 前景双侧树岸与校园教学楼/钟楼剪影
	shoreRng := newSeededRand(key.seed)
	winter := key.season == theme.SeasonWinter
	for side := 0; side <= 1; side++ {
		start := float32(0)
		sign := float32(1)
		span := w * 0.44
		if side == 1 {
			start = w
			sign = -1
			span = w * 0.22
		}
		g.shore.MoveTo(start, h*0.69)
		g.shore.CubeTo(
			start+sign*span*0.24, h*0.71,
			start+sign*span*0.36, h*0.84,
			start+sign*span, h*0.86,
		)
		g.shore.LineTo(start, h*0.99)
		g.shore.Close()

		for i := 0; i <= 30; i++ {
			u := shoreRng.Float32() * 0.88
			x := start + sign*u*span
			y := h * (0.744 + u*0.135)
			tall := h * (0.08 + shoreRng.Float32()*0.20) * (1 - u)
			if winter || i%3 == 0 {
				addPinePath(&g.pine, x, y, tall, tall*0.42)
				if key.snow {
					for j := 0; j <= 3; j++ {
						py := y - tall*(0.66-0.14*float32(j))
						rad := tall * (0.05 + float32(j)*0.028)
						g.frost.MoveTo(x-rad, py)
						g.frost.LineTo(x, py-tall*0.21)
						g.frost.LineTo(x+rad, py)
						g.frost.LineTo(x, py-tall*0.09)
						g.frost.Close()
					}
				}
			} else {
				crown := &g.crowns[i%3]
				for range 6 {
					cx := x + (shoreRng.Float32()-0.5)*tall*0.42
					cy := y - shoreRng.Float32()*tall*0.7
					crown.Circle(cx, cy, tall*0.21)
				}
			}
		}
	}

	// 校园教学楼群与钟楼
	g.floorY = h * 0.781
	g.unit = min(w/100, h/56)
	campusStartX := w * 0.34
	for i := 0; i <= 8; i++ {
		x := campusStartX + float32(i)*3.6*g.unit
		tall := 2 + shoreRng.IntN(4)
		if i == 4 {
			tall = 9
		}
		addRectPath(&g.campus, x, g.floorY-float32(tall)*g.unit, 3.7*g.unit, float32(tall)*g.unit)
		for j := 1; j < tall; j++ {
			for k := 0; k <= 2; k++ {
				lx := x + (0.4+float32(k))*g.unit
				top := g.floorY - float32(j)*g.unit
				addRectPath(&g.windows[shoreRng.IntN(3)], lx, top, g.unit*0.42, g.unit*0.53)
			}
		}
	}
	g.towerX = campusStartX + 16.2*g.unit
	g.campus.MoveTo(g.towerX-2.4*g.unit, g.floorY-9*g.unit)
	g.campus.LineTo(g.towerX, g.floorY-12*g.unit)
	g.campus.LineTo(g.towerX+2.4*g.unit, g.floorY-9*g.unit)
	g.campus.Close()

	return g
}

func addPinePath(p *ui.Path, x, y, height, width float32) {
	for i := 0; i <= 4; i++ {
		half := width * (0.19 + float32(i)*0.078)
		bottom := y - height*(0.57-0.14*float32(i))
		p.MoveTo(x, bottom-height*0.43)
		p.LineTo(x-half, bottom)
		p.LineTo(x, bottom-height*0.04)
		p.LineTo(x+half, bottom)
		p.Close()
	}
}

func addRectPath(p *ui.Path, x, y, w, h float32) {
	p.MoveTo(x, y)
	p.LineTo(x+w, y)
	p.LineTo(x+w, y+h)
	p.LineTo(x, y+h)
	p.Close()
}

func computeCelestialLayout(spec theme.DashboardSceneSpec, safeTop, aspect float32) scenicSkyLayout {
	sky := spec.Sky
	project := func(body theme.SkyPosition, lunar bool) scenicOrb {
		high := clampF32(body.Altitude/70.0, 0, 1)
		x := sky.SolarX
		if lunar {
			x = clampF32(0.69+(body.Azimuth-180)*0.00185, 0.48, 0.86)
		}
		var radius float32
		switch {
		case lunar && spec.FestivalID == "mid_autumn":
			radius = 0.146
		case lunar:
			radius = 0.062 + 0.05*sky.Darkness()
		default:
			radius = 0.112
		}
		maxRad := 0.127 * aspect
		if maxRad > 0 && radius > maxRad {
			radius = maxRad
		}
		// 宽屏桌面端限制天体相对高度的最大半径，避免太阳/月亮过大
		if radius > 0.16 {
			radius = 0.16
		}
		horizon := 0.727 - float32(math.Abs(float64(x-0.57)))*0.24
		zenith := min(float32(0.44), max(float32(0.20), safeTop+radius*0.6))
		y := horizon - (horizon-zenith)*float32(math.Pow(float64(high), 0.62))
		warm := theme.Fade(body.Altitude, 0, 18)
		var visibility float32
		if lunar {
			visibility = 1 - theme.Fade(body.Altitude, 0, 1.5)
		} else {
			visibility = 1 - theme.Fade(body.Altitude, -0.833, 0.8)
		}
		var col ui.Color
		if lunar {
			col = theme.LerpColor(ui.Hex("#BED5FF"), ui.Hex("#FFDBAA"), warm)
		} else {
			col = theme.LerpColor(ui.Hex("#FFF0BC"), ui.Hex("#FF9458"), warm)
		}
		opacity := visibility
		if lunar {
			opacity = visibility * (0.35 + 0.65*sky.Darkness()) * (1 - theme.Fade(sky.Fraction, 0.005, 0.065))
		}
		glow := 1 - theme.Fade(body.Altitude, -6, 0)
		if lunar {
			glow = sky.Moonlight()
		}
		return scenicOrb{x: x, y: y, radius: radius, opacity: opacity, glow: glow, color: col}
	}

	sun := project(sky.Sun, false)
	moon := project(sky.Moon, true)
	if sun.opacity <= 0 || moon.opacity <= 0 || aspect <= 0 {
		return scenicSkyLayout{sun: sun, moon: moon}
	}

	// 日月同时可见时在水平方向错开，防止桌面压缩投影产生假食
	gap := sun.radius + moon.radius + 0.018
	dy := moon.y - sun.y
	dx := float32(math.Sqrt(max(0, float64(gap*gap-dy*dy)))) / aspect
	side := sky.Moon.Azimuth - sky.Sun.Azimuth
	separated := max(moon.x, sun.x+dx)
	if side < 0 {
		separated = min(moon.x, sun.x-dx)
	}
	x := clampF32(moon.x+(separated-moon.x)*sun.opacity, 0.46, 0.88)
	dist := float32(math.Hypot(float64((x-sun.x)*aspect), float64(dy)))
	vis := 1 - sun.opacity*theme.Fade(dist, sun.radius, gap)
	moon.x = x
	moon.opacity *= vis
	moon.glow *= vis
	return scenicSkyLayout{sun: sun, moon: moon}
}

func (cache *scenicGeometry) draw(p *ui.Painter, r ui.Rect, spec theme.DashboardSceneSpec, c theme.SceneColors, hasFestival bool, t float32) {
	w, h := r.W, r.H
	g := cache.get(spec, w, h, p.Now())
	if g.key.width != cache.lastWidth {
		p.After(cache.settleAt.Sub(p.Now()))
	}
	aspect := w / max(h, 1)
	layout := computeCelestialLayout(spec, 0.22, aspect)
	source := layout.dominant()

	p.Clip(r, 0, func() {
		// 1. 天空四段渐变
		p.FillGradient(r, ui.LinearGradient{
			Angle: 180,
			Stops: []ui.GradientStop{
				{Color: c.Sky, At: 0},
				{Color: c.Middle, At: 0.42},
				{Color: c.Horizon, At: 0.80},
				{Color: c.Base, At: 1.0},
			},
		}, 0)

		// 2. 星空、银河、云层、流星/飞鸟
		drawSkyAtmosphere(p, r, g, spec, c, layout, source, t)

		// 3. 天体（月亮与太阳，含真实月相裁切与径向光晕）
		drawCelestialBodies(p, r, spec, layout, t)

		// 4. 四层远山、松林、冬季山脊积雪与轮廓高光
		mountainRect := ui.Rect{W: float32(g.key.width), H: float32(g.key.height)}
		p.Transform(g.placement(r), 0, 0, func() {
			g.mountains.paint(p, mountainRect, scenicLight{c, source.color, source.glow}, func(p *ui.Painter) {
				for layer := 0; layer < 4; layer++ {
					l := &g.layers[layer]
					target := c.Middle
					if layer >= 2 {
						target = c.Leaves
					}
					shade := theme.LerpColor(c.Horizon, target, 0.39+float32(layer)*0.16)
					grad := ui.LinearGradient{
						Angle: 180,
						Stops: []ui.GradientStop{
							{Color: theme.LerpColor(shade, c.Base, 0.17*float32(layer)), At: 0.52},
							{Color: c.Horizon, At: min(1.0, 1.08-0.05*float32(layer))},
						},
					}
					p.FillPathGradient(&l.ridge, grad)
					if layer >= 2 {
						p.FillPathGradient(&l.trees, grad)
					}
					if layer < 2 && spec.SnowEnabled {
						p.FillPath(&l.ice, scenicWhite.Alpha(0.12+0.18*source.glow))
					}
					if layer < 2 && source.glow > 0.02 {
						p.StrokePath(&l.crest, 0.9, source.color.Alpha(0.55*source.glow))
					}
				}
			})
		})

		// 5. 湖面反光与动态波纹
		waterY := r.Y + h*0.781
		waterH := h - h*0.781
		waterRect := ui.Rect{X: r.X, Y: waterY, W: w, H: waterH}
		p.FillGradient(waterRect, ui.LinearGradient{
			Angle: 180,
			Stops: []ui.GradientStop{
				{Color: theme.LerpColor(c.Horizon, scenicWhite, 0.42), At: 0},
				{Color: c.Middle, At: 0.55},
				{Color: c.Base, At: 1},
			},
		}, 0)
		for i, d := range g.dots {
			orb := layout.moon
			if i%2 == 0 {
				orb = layout.sun
			}
			u := d.x
			if i < 90 {
				u = orb.x + (d.x-0.5)*(0.06+0.29*d.y)
			}
			px := r.X + u*w + float32(math.Sin(float64(t+d.a*13)))*4
			py := waterY + d.y*waterH
			shimmer := 0.5 + 0.5*float32(math.Sin(float64(d.b*31+t*(1+d.a))))
			var col ui.Color
			if i < 90 {
				col = orb.color.Alpha(0.93 * orb.glow * orb.opacity * shimmer)
			} else {
				col = scenicWhite.Alpha((0.26 - 0.16*c.Stars) * shimmer)
			}
			if col.A > 0 {
				lw := 2 + 14*d.a*shimmer
				p.Line(px, py, px+lw, py, 0.35+d.b, col)
			}
			if spec.SnowEnabled && i%18 == 0 {
				p.StrokePolyline([][2]float32{{px, py}, {px + 14, py + 3}}, 0.5, scenicWhite.Alpha(0.23))
			}
		}

		// 6. 前景树岸、校园主楼钟楼剪影与冬季雪屋（寒暑假专属场景下由滑雪/冲浪前景接管）
		if spec.VacationTheme == "" {
			drawScenicShore(p, r, g, spec, c, source, t)
		}

		// 7. 节日全景氛围特效与右侧节日插画，或寒暑假专属滑雪/冲浪场景
		if hasFestival {
			drawFestivalPanoramaDesktop(p, r, spec, t)
		} else if spec.VacationTheme == "winter" {
			drawWinterSkiSceneDesktop(p, r, spec, c, t)
		} else if spec.VacationTheme == "summer" {
			drawSummerSurfSceneDesktop(p, r, spec, c, t)
		}

		// 8. 季节飘落粒子（雪花/樱花/枫叶/绿叶/夏夜萤火虫）
		drawSeasonalParticles(p, r, g, spec, layout, t)

		// 9. 左侧可读性暗角遮罩 + 底部柔和渐隐至 ink.Base，与下方课程区完全融合
		p.FillGradient(r, ui.LinearGradient{
			Angle: 90,
			Stops: []ui.GradientStop{
				{Color: c.Base.Alpha(0.72), At: 0},
				{Color: c.Base.Alpha(0.46), At: 0.34},
				{Color: c.Base.Alpha(0), At: 0.62},
			},
		}, 0)
		p.FillGradient(r, ui.LinearGradient{
			Angle: 180,
			Stops: []ui.GradientStop{
				{Color: c.Base.Alpha(0), At: 0.74},
				{Color: c.Base.Alpha(0.62), At: 0.90},
				{Color: c.Base, At: 1.0},
			},
		}, 0)
	})
}

func drawSkyAtmosphere(p *ui.Painter, r ui.Rect, g *scenicGeomCache, spec theme.DashboardSceneSpec, c theme.SceneColors, layout scenicSkyLayout, source scenicOrb, t float32) {
	w, h := r.W, r.H
	// 闪烁星点与四角星芒
	if c.Stars > 0.01 {
		for i := 0; i < 84; i++ {
			d := g.dots[i]
			px := r.X + d.x*w
			py := r.Y + d.y*h*0.68
			suppression := layout.moon.illumination(d.x, d.y*0.68)
			a := (1 - 0.94*suppression) * c.Stars * (0.58 + 0.34*float32(math.Sin(float64(t*(1+d.b)+32*d.a))))
			if a <= 0.01 {
				continue
			}
			if i%12 == 0 {
				drawFourPointSparkle(p, px, py, 2+d.a*2, scenicWhite.Alpha(a))
			} else {
				rad := 0.35 + d.a*0.65
				p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, scenicWhite.Alpha(a), rad)
			}
		}
		// 银河微尘
		moonFactor := 1 - spec.Sky.Moonlight()
		if moonFactor > 0.02 {
			for _, d := range g.dots {
				px := r.X + w*d.x
				py := r.Y + (0.62-0.48*d.x+0.14*d.y)*h
				a := c.Stars * (0.15 + 0.30*d.a) * moonFactor
				rad := 0.30 + 0.42*d.b
				p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, scenicWhite.Alpha(a), rad)
			}
		}
	}

	// 受光飘云
	for i := 0; i <= 6; i++ {
		d := g.dots[90+i]
		u := float32(math.Mod(float64(d.x+t*(0.004+d.a*0.005)), 1.4)) - 0.2
		cx := r.X + u*w
		cy := r.Y + h*(0.24+d.y*0.36)
		light := source.illumination(u, 0.24+d.y*0.36)
		col := theme.LerpColor(scenicWhite, source.color, light).Alpha(0.025 + (1-c.Stars)*0.04 + light*0.055)
		for k := 0; k <= 5; k++ {
			rd := g.dots[100+k+i]
			ox := cx + (rd.x-0.5)*w*0.14
			oy := cy - rd.y*8
			ow := w * (0.06 + rd.b*0.16)
			oh := 2.5 + rd.a*9
			p.Fill(ui.Rect{X: ox, Y: oy, W: ow, H: oh}, col, oh*0.5)
		}
	}

	// 夜间偶发流星 / 白昼远方飞鸟
	pass := float32(math.Mod(float64(t+g.dots[0].a*10), 16.0))
	if c.Stars > 0.5 && pass < 1.2 {
		sx := r.X + w*(0.95-pass*0.38)
		sy := r.Y + h*(0.13+pass*0.32)
		ex := sx + 0.12*w
		ey := sy - 0.11*h
		alpha := float32(math.Sin(float64(pass/1.2) * math.Pi))
		if alpha > 0 {
			p.StrokePolyline([][2]float32{{sx, sy}, {ex, ey}}, 1.1, scenicWhite.Alpha(alpha*0.85))
		}
	} else if c.Stars < 0.5 && pass < 11 {
		for i := 0; i <= 2; i++ {
			bx := r.X + w*(pass/9-0.12+float32(i)*0.045)
			by := r.Y + h*(0.30+float32(i)*0.035)
			wingY := -2 + float32(math.Sin(float64(4*t+float32(i))))
			col := c.Base.Alpha(0.55)
			p.StrokePolyline([][2]float32{{bx - 4, by + wingY}, {bx, by}, {bx + 4, by + wingY}}, 1.0, col)
		}
	}
}

func drawCelestialBodies(p *ui.Painter, r ui.Rect, spec theme.DashboardSceneSpec, layout scenicSkyLayout, t float32) {
	pulse := 0.975 + 0.025*float32(math.Sin(float64(t*0.49)))
	for _, lunar := range []bool{true, false} {
		orb := layout.sun
		if lunar {
			orb = layout.moon
		}
		if orb.radius <= 0 || (orb.glow <= 0 && orb.opacity <= 0) {
			continue
		}
		cx := r.X + orb.x*r.W
		cy := r.Y + orb.y*r.H
		radius := orb.radius * r.H
		if radius <= 0.5 {
			continue
		}

		phase := spec.Sky.Fraction
		angle := spec.Sky.LimbAngle
		rad := float64(angle) * math.Pi / 180.0
		gx, gy := cx, cy
		if lunar {
			gx += float32(math.Cos(rad)) * radius * 0.68 * (1 - phase)
			gy += float32(math.Sin(rad)) * radius * 0.68 * (1 - phase)
		}

		var glowRange float32
		if lunar {
			glowRange = 4.5 * (0.55 + phase*0.45)
		} else {
			glowRange = 5.5 + theme.Fade(spec.Sky.Sun.Altitude, 0, 12)
		}
		extent := radius * glowRange
		power := float32(1)
		alpha := orb.opacity
		if spec.IsDark {
			power = 0.68
			alpha *= 0.84
		}

		glowAlpha := clampF32(orb.glow*pulse*power, 0, 1)
		if glowAlpha > 0.005 {
			glowBox := ui.Rect{X: gx - extent, Y: gy - extent, W: extent * 2, H: extent * 2}
			var stops []ui.GradientStop
			if lunar {
				stops = []ui.GradientStop{
					{Color: orb.color.Alpha(glowAlpha), At: 0},
					{Color: ui.Hex("#E0ECFF").Alpha(0.67 * glowAlpha), At: 1.08 / 4.5},
					{Color: ui.Hex("#C1D8FF").Alpha(0.38 * glowAlpha), At: 1.6 / 4.5},
					{Color: ui.Hex("#91B1ED").Alpha(0.15 * glowAlpha), At: 2.8 / 4.5},
					{Color: ui.Hex("#788BD2").Alpha(0), At: 1},
				}
			} else {
				stops = []ui.GradientStop{
					{Color: scenicWhite.Alpha(glowAlpha), At: 0},
					{Color: orb.color.Alpha(0.86 * glowAlpha), At: min(0.95, 1.15/glowRange)},
					{Color: orb.color.Alpha(0.46 * glowAlpha), At: min(0.97, 1.8/glowRange)},
					{Color: orb.color.Alpha(0.18 * glowAlpha), At: min(0.99, 3.2/glowRange)},
					{Color: orb.color.Alpha(0), At: 1},
				}
			}
			p.FillRadialGradient(glowBox, ui.RadialGradient{
				Center: ui.Point{X: 0.5, Y: 0.5},
				Radius: extent,
				Stops:  stops,
			}, extent)
		}

		if alpha > 0.01 {
			core := ui.Hex("#FFFEF1")
			if lunar {
				core = ui.Hex("#F3F7FF")
			}
			discRect := ui.Rect{X: cx - radius, Y: cy - radius, W: radius * 2, H: radius * 2}
			discGrad := ui.LinearGradient{
				Angle: 180,
				Stops: []ui.GradientStop{
					{Color: core.Alpha(alpha), At: 0},
					{Color: orb.color.Alpha(alpha), At: 1},
				},
			}
			if !lunar {
				p.FillGradient(discRect, discGrad, radius)
			} else {
				mask := buildMoonPhasePath(cx, cy, radius, phase)
				p.Transform(ui.Rotation(angle), cx, cy, func() {
					p.ClipPath(mask, func() {
						p.FillGradient(discRect, discGrad, radius)
						// 月海环形山暗斑
						for i := 1; i <= 14; i++ {
							fi := float32(i)
							sx := cx + float32(math.Sin(float64(fi*3.4)))*radius*0.62
							sy := cy + float32(math.Cos(float64(fi*5.4)))*radius*0.62
							sr := radius * (0.055 + 0.038*float32(i%5))
							p.Fill(ui.Rect{X: sx - sr, Y: sy - sr, W: sr * 2, H: sr * 2}, ui.Hex("#6078A2").Alpha(0.073*alpha), sr)
						}
					})
				})
			}

			// 掠过天体的轻薄云丝
			for i := 0; i <= 2; i++ {
				u := float32(math.Mod(float64(t*0.015+float32(i)*0.37), 1.0))
				op := float32(math.Sin(float64(u)*math.Pi)) * 0.15 * alpha
				if op > 0.005 {
					ox := cx + (u*6-4.5)*radius
					oy := cy + float32(i-1)*radius*0.42
					ow := radius * 3
					oh := max(1.0, radius*0.12)
					p.Fill(ui.Rect{X: ox, Y: oy, W: ow, H: oh}, orb.color.Alpha(op), oh*0.5)
				}
			}
		}
	}
}

func buildMoonPhasePath(cx, cy, radius, fraction float32) *ui.Path {
	var path ui.Path
	for step := 0; step <= 48; step++ {
		theta := math.Pi * (float64(step)/48.0 - 0.5)
		x := cx + radius*float32(math.Cos(theta))
		y := cy + radius*float32(math.Sin(theta))
		if step == 0 {
			path.MoveTo(x, y)
		} else {
			path.LineTo(x, y)
		}
	}
	scale := 1 - 2*fraction
	for step := 48; step >= 0; step-- {
		theta := math.Pi * (float64(step)/48.0 - 0.5)
		x := cx + radius*float32(math.Cos(theta))*scale
		y := cy + radius*float32(math.Sin(theta))
		path.LineTo(x, y)
	}
	path.Close()
	return &path
}

func drawScenicShore(p *ui.Painter, r ui.Rect, g *scenicGeomCache, spec theme.DashboardSceneSpec, c theme.SceneColors, source scenicOrb, t float32) {
	dark := theme.LerpColor(c.Base, c.Leaves, 0.26)
	var crownCols [3]ui.Color
	switch spec.Season {
	case theme.SeasonSpring:
		crownCols = [3]ui.Color{ui.Hex("#FFB4C9"), ui.Hex("#E791AF"), c.Leaves}
	case theme.SeasonAutumn:
		crownCols = [3]ui.Color{ui.Hex("#FFB84E"), ui.Hex("#C34E33"), c.Leaves}
	default:
		crownCols = [3]ui.Color{c.Leaves, dark, theme.LerpColor(c.Leaves, c.Horizon, 0.24)}
	}

	p.Transform(g.placement(r), 0, 0, func() {
		// 非节日时绘制校园教学楼群与钟楼
		if spec.FestivalID == "" {
			p.FillPath(&g.campus, theme.LerpColor(c.Middle, c.Base, 0.44))
			for i := 0; i < 3; i++ {
				wa := 0.25 + 0.42*c.Stars + 0.14*float32(math.Sin(float64(t*0.45+float32(i*3))))
				p.FillPath(&g.windows[i], ui.Hex("#FFD598").Alpha(clampF32(wa, 0.1, 0.95)))
			}
			clockR := g.unit
			p.Fill(ui.Rect{
				X: g.towerX - clockR,
				Y: g.floorY - 7.5*g.unit - clockR,
				W: clockR * 2,
				H: clockR * 2,
			}, ui.Hex("#FFE3B2"), clockR)
		}

		// 左右前景树岸与随风轻摆的树冠
		p.FillPath(&g.shore, dark)
		for i := 0; i < 3; i++ {
			sway := float32(math.Sin(float64(t+float32(i)))) * 0.8
			col := theme.LerpColor(crownCols[i], c.Base, 0.18+0.44*c.Stars)
			p.Transform(ui.Translation(sway, 0), 0, 0, func() {
				layer := &g.foliage[i]
				if layer.box.W == 0 {
					box := g.crowns[i].Bounds()
					if box.W <= 0 || box.H <= 0 {
						return
					}
					layer.box = ui.Rect{X: box.X - 1, Y: box.Y - 1, W: box.W + 2, H: box.H + 2}
				}
				layer.paint(p, layer.box, col, func(cp *ui.Painter) { cp.FillPath(&g.crowns[i], col) })
			})
		}
		p.FillPath(&g.pine, dark)
		if spec.SnowEnabled {
			p.FillPath(&g.frost, ui.Hex("#D8E8FF").Alpha(0.37+source.glow*0.22))
		}

		// 冬季降雪非节日时右下角绘制温馨雪屋与袅袅炊烟
		if spec.Season == theme.SeasonWinter && spec.FestivalID == "" && spec.SnowEnabled {
			cx := float32(g.key.width) * 0.89
			cy := r.H * 0.844
			cw := min(float32(48), float32(g.key.width)*0.12)
			p.Fill(ui.Rect{X: cx - cw*0.72, Y: cy - 2, W: cw * 1.9, H: 10}, dark, 5)
			p.Fill(ui.Rect{X: cx - cw*0.63, Y: cy - 2, W: cw * 1.35, H: 4}, ui.Hex("#C9D9F1"), 2)
			drawCozySnowyCabinDesktop(p, cx, cy, cw, cw*0.73, t)
			for i := 0; i <= 8; i++ {
				u := float32(math.Mod(float64(t*0.21+float32(i)/9.0), 1.0))
				pr := cw * (0.05 + 0.10*u)
				px := cx + cw*(0.24+0.10*float32(math.Sin(float64(t+u*4))))
				py := cy - cw*(0.58+u*0.80)
				p.Fill(ui.Rect{X: px - pr, Y: py - pr, W: pr * 2, H: pr * 2}, scenicWhite.Alpha(0.24*(1-u)), pr)
			}
		}
	})
}

func drawCozySnowyCabinDesktop(p *ui.Painter, cx, baseY, w, h, t float32) {
	bodyW := w * 0.82
	wallH := h * 0.50
	leftX := cx - bodyW*0.5
	wallTopY := baseY - wallH
	peakY := baseY - h

	// 烟囱
	chimW := max(float32(5), w*0.14)
	chimX := cx + bodyW*0.16
	p.Fill(ui.Rect{X: chimX, Y: peakY - 4, W: chimW, H: wallTopY - peakY + 4}, ui.Hex("#8E352B"), 1)
	p.Fill(ui.Rect{X: chimX - 0.6, Y: peakY - 5.5, W: chimW + 1.2, H: 2.2}, scenicWhite.Alpha(0.94), 1)

	// 木屋主体
	var body ui.Path
	body.MoveTo(leftX, baseY)
	body.LineTo(leftX, wallTopY)
	body.LineTo(cx, peakY+2)
	body.LineTo(leftX+bodyW, wallTopY)
	body.LineTo(leftX+bodyW, baseY)
	body.Close()
	p.FillPath(&body, ui.Hex("#8B5230"))

	// 暖光窗格
	winSize := max(float32(7), bodyW*0.26)
	winX := cx + bodyW*0.08
	winY := wallTopY + wallH*0.24
	pulse := 0.85 + 0.15*(float32(math.Sin(float64(t*1.4)))*0.5+0.5)
	glowR := winSize * 0.9
	p.Fill(ui.Rect{
		X: winX + winSize*0.5 - glowR,
		Y: winY + winSize*0.5 - glowR,
		W: glowR * 2,
		H: glowR * 2,
	}, ui.Hex("#FBBF24").Alpha(0.26*pulse), glowR)
	p.Fill(ui.Rect{X: winX, Y: winY, W: winSize, H: winSize}, ui.Hex("#FDE68A"), 1.5)
	p.Line(winX+winSize*0.5, winY, winX+winSize*0.5, winY+winSize, 0.9, ui.Hex("#4A2814"))
	p.Line(winX, winY+winSize*0.5, winX+winSize, winY+winSize*0.5, 0.9, ui.Hex("#4A2814"))

	// 屋门
	doorW := max(float32(6), bodyW*0.24)
	doorH := wallH * 0.66
	p.Fill(ui.Rect{X: leftX + bodyW*0.14, Y: baseY - doorH, W: doorW, H: doorH}, ui.Hex("#4A2511"), 2)

	// 厚雪人字屋顶
	overhang := (w - bodyW) * 0.65
	var roof ui.Path
	roof.MoveTo(leftX-overhang, wallTopY+2)
	roof.LineTo(cx, peakY-2)
	roof.LineTo(leftX+bodyW+overhang, wallTopY+2)
	roof.LineTo(leftX+bodyW+overhang*0.6, wallTopY+5)
	roof.LineTo(cx, peakY+3)
	roof.LineTo(leftX-overhang*0.6, wallTopY+5)
	roof.Close()
	p.FillPath(&roof, ui.Hex("#E8F1FF"))
}

func drawFestivalPanoramaDesktop(p *ui.Painter, r ui.Rect, spec theme.DashboardSceneSpec, t float32) {
	w, h := r.W, r.H
	ground := r.Y + h - 18
	darkness := spec.Sky.Darkness()
	glow := (0.34 + 0.66*darkness)
	if spec.IsDark {
		glow *= 0.78
	}
	phase := t * 1.5
	gold := ui.Hex("#FFD588").Alpha(glow)

	// 地面承托雪坡/暗坡
	floorCol := ui.Hex("#243449")
	if spec.SnowEnabled {
		floorCol = ui.Hex("#DBEBFF")
	}
	p.Fill(ui.Rect{X: r.X + w*0.56, Y: ground - 3, W: w * 0.46, H: 15}, floorCol.Alpha(0.62), 7.5)

	// 节日专属动态氛围特效（覆盖全部 13 个节日）
	switch spec.FestivalID {
	case "new_year", "chuxi", "spring_festival":
		// 上升金色火花
		if spec.FestivalID != "chuxi" {
			for i := 0; i < 20; i++ {
				u := float32(math.Mod(float64(t*0.09+float32(i)*0.187), 1.0))
				px := r.X + float32(math.Mod(float64(i)*0.278, 1.0))*w + 8*float32(math.Sin(float64(float32(i)+t)))
				py := r.Y + (h-18)*u
				rad := 1.2 + 0.5*float32(math.Sin(float64(phase+float32(i))))
				p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, gold.Alpha(0.70*u), rad)
			}
		}
		// 周期绽放的礼花烟火
		for i := 0; i <= 2; i++ {
			f := float32(math.Mod(float64(t+float32(i)*0.57), 11.0))
			if f < 1.85 {
				fx := r.X + w*(0.52+float32(i)*0.16)
				fy := r.Y + h*(0.36+0.08*float32(math.Sin(float64(i*4))))
				drawFireworkBurstDesktop(p, fx, fy, 8+f*15, gold, ui.Hex("#FF9987"), (1-f/1.85)*glow)
			}
		}
		// 摇曳红灯笼
		if spec.FestivalID != "new_year" {
			lx := r.X + 0.90*w + float32(math.Sin(float64(t)))*3
			ly := r.Y + h*0.56
			p.Line(lx, ly-18, lx, ly-9, 1, gold)
			p.Fill(ui.Rect{X: lx - 8, Y: ly - 9, W: 16, H: 20}, ui.Hex("#DC2626").Alpha(0.92), 8)
			p.Fill(ui.Rect{X: lx - 4, Y: ly - 5, W: 8, H: 12}, ui.Hex("#FDE68A").Alpha(0.45*glow), 4)
			p.Fill(ui.Rect{X: lx - 5, Y: ly - 10, W: 10, H: 2.5}, gold, 1)
			p.Fill(ui.Rect{X: lx - 5, Y: ly + 10, W: 10, H: 2.5}, gold, 1)
			p.Line(lx, ly+12, lx, ly+19, 1.2, gold)
		}

	case "yi_peng", "lantern_festival":
		for i := 0; i < 6; i++ {
			u := float32(math.Mod(float64(t*0.05+float32(i)/6.0), 1.0))
			rad := 5 + 3*float32(math.Sin(float64(u)*math.Pi))
			if spec.FestivalID == "yi_peng" {
				lx := r.X + (0.48+float32(i)*0.085)*w
				ly := ground - u*(h*0.95)
				p.Fill(ui.Rect{X: lx - rad*1.2, Y: ly - rad*1.2, W: rad * 2.4, H: rad * 2.4}, ui.Hex("#FBBF24").Alpha(0.24*glow), rad*1.2)
				p.Fill(ui.Rect{X: lx - rad*0.6, Y: ly - rad*0.8, W: rad * 1.2, H: rad * 1.5}, ui.Hex("#FDE68A").Alpha(0.88), rad*0.4)
			} else {
				lx := r.X + (0.45+u*0.52)*w
				ly := ground - 2 + float32(math.Sin(float64(phase+float32(i))))*2.5
				p.Fill(ui.Rect{X: lx, Y: ly, W: rad * 1.5, H: rad * 0.55}, gold.Alpha(0.78), rad*0.28)
			}
		}

	case "christmas", "christmas_eve":
		for i := 0; i < 9; i++ {
			sx := r.X + w*(0.46+float32(i)*0.055)
			sy := r.Y + h*(0.52+0.09*float32(math.Sin(float64(i*5))))
			sr := 2.4 + 1.5*float32(math.Sin(float64(phase+float32(i))))
			drawFourPointSparkle(p, sx, sy, sr, gold)
		}
		if spec.FestivalID == "christmas" {
			// 右侧摇曳金铃
			px := r.X + w*0.91
			py := r.Y + h*0.50
			p.Transform(ui.Rotation(10*float32(math.Sin(float64(phase)))), px, py, func() {
				p.Line(px, py, px, py+7, 0.9, gold)
				p.Fill(ui.Rect{X: px - 6, Y: py + 6, W: 12, H: 10}, gold, 6)
				p.Fill(ui.Rect{X: px - 1.8, Y: py + 15, W: 3.6, H: 3.6}, gold, 1.8)
			})
		}

	case "mid_autumn":
		for i := 0; i < 14; i++ {
			px := r.X + w*(0.54+0.03*float32(i)) + float32(math.Sin(float64(t+float32(i))))*8
			py := r.Y + float32(math.Mod(float64(float32(i)*0.24+t*0.08), 1.0))*(h-18)
			p.Fill(ui.Rect{X: px - 1.5, Y: py - 1.5, W: 3, H: 3}, gold.Alpha(0.84), 1.5)
		}

	case "setsubun":
		for i := 0; i < 7; i++ {
			px := r.X + w*(0.44+float32(i)*0.035)
			py := ground - float32(math.Abs(math.Sin(float64(phase*1.7+float32(i)))))*float32(7+i)
			p.Fill(ui.Rect{X: px - 1.8, Y: py - 1.8, W: 3.6, H: 3.6}, gold, 1.8)
		}

	case "thanksgiving":
		for i := 0; i < 6; i++ {
			bx := r.X + w*(0.84+float32(i)*0.025)
			sway := float32(math.Sin(float64(t*1.4+float32(i)*0.4))) * 3
			sh := float32(18 + i*2)
			p.StrokePolyline([][2]float32{{bx, ground}, {bx + sway, ground - sh}}, 1.4, ui.Hex("#F59E0B").Alpha(0.85))
			p.Fill(ui.Rect{X: bx + sway - 2.5, Y: ground - sh - 4, W: 5, H: 7}, ui.Hex("#FDE68A").Alpha(0.9), 2.5)
		}

	case "easter":
		for i := 0; i < 2; i++ {
			bx := r.X + w*(0.82+float32(i)*0.06) + float32(math.Sin(float64(t+float32(i))))*10
			by := r.Y + h*0.62 + float32(math.Sin(float64(phase+float32(i))))*8
			wing := 4 + 3*float32(math.Sin(float64(t*4+float32(i))))
			p.Fill(ui.Rect{X: bx - wing, Y: by - 3, W: wing, H: 6}, gold, 3)
			p.Fill(ui.Rect{X: bx, Y: by - 3, W: wing, H: 6}, gold, 3)
		}

	case "halloween":
		for i := 0; i < 3; i++ {
			u := float32(math.Mod(float64(t*0.078+float32(i)*0.18), 1.0))
			bx := r.X + w*(1.05-u*0.75)
			by := r.Y + h*(0.46+0.09*float32(math.Sin(float64(t+float32(i)))))
			span := 7 + 2*float32(math.Sin(float64(phase*3+float32(i))))
			col := ui.Hex("#20162E")
			p.StrokePolyline([][2]float32{{bx - span, by - 2}, {bx - span*0.4, by + 1.5}, {bx, by - 1}, {bx + span*0.4, by + 1.5}, {bx + span, by - 2}}, 1.8, col)
		}

	case "dragon_boat":
		for i := 0; i < 8; i++ {
			u := float32(math.Mod(float64(t*0.32+float32(i)*0.125), 1.0))
			px := r.X + w*(0.66-0.24*u)
			py := ground - 3
			op := 0.45 * float32(math.Sin(float64(u)*math.Pi))
			p.Fill(ui.Rect{X: px, Y: py, W: 12 * u, H: 1.4}, scenicWhite.Alpha(op), 0.7)
		}
	}

	// 右下节日专属高清 WebP 彩蛋插画
	if bmp := assets.FestivalBitmap(spec.FestivalID); bmp != nil {
		imgH := min(float32(76), h*0.36)
		imgW := imgH * 1.15
		imgX := r.X + w*0.76 - imgW*0.5
		imgY := ground - imgH + 4
		p.Image(bmp, ui.Rect{X: imgX, Y: imgY, W: imgW, H: imgH}, ui.Contain)
	}
}

// drawWinterSkiSceneDesktop 渲染寒假专属滑雪雪道背景与动态滑雪吉祥物。
func drawWinterSkiSceneDesktop(p *ui.Painter, r ui.Rect, spec theme.DashboardSceneSpec, c theme.SceneColors, t float32) {
	w, h := r.W, r.H
	darkness := spec.Sky.Darkness()
	snowLight := theme.LerpColor(ui.Hex("#F3F8FF"), ui.Hex("#9EB9DC"), darkness*0.58)
	snowMid := theme.LerpColor(ui.Hex("#D5E6FA"), ui.Hex("#537099"), darkness*0.62)
	snowShadow := theme.LerpColor(ui.Hex("#8FB0D9"), c.Base, 0.48+darkness*0.25)

	// 1. 远景缓坡与主滑雪雪道（自右上向左下俯冲）
	var backSlope ui.Path
	backSlope.MoveTo(r.X+w*0.18, r.Y+h)
	backSlope.QuadTo(r.X+w*0.58, r.Y+h*0.72, r.X+w, r.Y+h*0.58)
	backSlope.LineTo(r.X+w, r.Y+h)
	backSlope.Close()
	p.FillPathGradient(&backSlope, ui.LinearGradient{
		Angle: 180,
		Stops: []ui.GradientStop{
			{Color: snowMid.Alpha(0.92), At: 0.58},
			{Color: snowShadow, At: 1.0},
		},
	})

	var mainSlope ui.Path
	mainSlope.MoveTo(r.X, r.Y+h*0.92)
	mainSlope.QuadTo(r.X+w*0.46, r.Y+h*0.84, r.X+w, r.Y+h*0.63)
	mainSlope.LineTo(r.X+w, r.Y+h)
	mainSlope.LineTo(r.X, r.Y+h)
	mainSlope.Close()
	p.FillPathGradient(&mainSlope, ui.LinearGradient{
		Angle: 180,
		Stops: []ui.GradientStop{
			{Color: snowLight, At: 0.62},
			{Color: snowMid, At: 0.82},
			{Color: snowShadow, At: 1.0},
		},
	})

	// 2. 雪道边缘覆雪松树
	pineDark := theme.LerpColor(ui.Hex("#284366"), c.Base, 0.35+darkness*0.35)
	var trees, frost ui.Path
	treeSpecs := [][3]float32{
		{0.93, 0.67, 0.14},
		{0.88, 0.70, 0.10},
		{0.46, 0.83, 0.09},
		{0.39, 0.86, 0.07},
		{0.12, 0.90, 0.11},
	}
	for _, ts := range treeSpecs {
		tx := r.X + w*ts[0]
		ty := r.Y + h*ts[1]
		tall := h * ts[2]
		addPinePath(&trees, tx, ty, tall, tall*0.44)
		for j := 0; j <= 2; j++ {
			py := ty - tall*(0.62-0.16*float32(j))
			rad := tall * (0.06 + float32(j)*0.03)
			frost.MoveTo(tx-rad, py)
			frost.LineTo(tx, py-tall*0.20)
			frost.LineTo(tx+rad, py)
			frost.Close()
		}
	}
	p.FillPath(&trees, pineDark)
	p.FillPath(&frost, scenicWhite.Alpha(0.42-darkness*0.15))

	// 3. 滑雪回转旗门（红/蓝）
	drawGate := func(ux, uy float32, flagCol ui.Color, phaseOff float32) {
		gx := r.X + w*ux
		gy := r.Y + h*uy
		poleH := float32(22)
		flutter := float32(math.Sin(float64(t*3.2+phaseOff))) * 2
		p.Line(gx, gy, gx, gy-poleH, 1.6, ui.Hex("#E2E8F0").Alpha(0.9))
		var flag ui.Path
		flag.MoveTo(gx, gy-poleH)
		flag.LineTo(gx-11, gy-poleH+3+flutter*0.5)
		flag.LineTo(gx, gy-poleH+7.5)
		flag.Close()
		p.FillPath(&flag, flagCol.Alpha(0.88))
	}
	drawGate(0.56, 0.80, ui.Hex("#EF4444"), 0)
	drawGate(0.84, 0.70, ui.Hex("#3B82F6"), 1.6)

	// 4. 顺坡向右上延伸的双道弧形滑雪板刻痕与板底接触阴影
	trackCol := theme.LerpColor(ui.Hex("#6488B8"), c.Base, 0.28).Alpha(0.42)
	var track1, track2 ui.Path
	track1.MoveTo(r.X+w*0.76, r.Y+h-22)
	track1.QuadTo(r.X+w*0.86, r.Y+h-34, r.X+w*0.99, r.Y+h*0.65)
	track2.MoveTo(r.X+w*0.78, r.Y+h-18)
	track2.QuadTo(r.X+w*0.88, r.Y+h-29, r.X+w*1.01, r.Y+h*0.675)
	p.StrokePath(&track1, 2.2, trackCol)
	p.StrokePath(&track2, 1.8, trackCol)

	p.Fill(ui.Rect{X: r.X + w*0.71, Y: r.Y + h - 22, W: w * 0.10, H: 5.5}, ui.Hex("#1D3557").Alpha(0.26), 2.75)

	// 5. 滑雪吉祥物（贴合雪坡微倾滑行）
	if bmp := assets.HolidayWinterBitmap(); bmp != nil {
		imgH := min(float32(84), h*0.38)
		imgW := imgH * 1.05
		bob := float32(math.Sin(float64(t*2.4))) * 2.4
		tilt := -4 + float32(math.Sin(float64(t*1.8)))*1.8
		imgX := r.X + w*0.75 - imgW*0.5
		imgY := r.Y + h - 18 - imgH + bob
		cx, cy := imgX+imgW*0.5, imgY+imgH*0.65
		p.Transform(ui.Rotation(tilt), cx, cy, func() {
			p.Image(bmp, ui.Rect{X: imgX, Y: imgY, W: imgW, H: imgH}, ui.Contain)
		})
	}

	// 6. 板尾向右上扬起的动态雪粉飞溅前景粒子
	baseX := r.X + w*0.78
	baseY := r.Y + h - 23
	for i := 0; i <= 8; i++ {
		u := float32(math.Mod(float64(t*0.85+float32(i)*0.11), 1.0))
		px := baseX + u*36 + float32(math.Sin(float64(i)*2.1))*4
		py := baseY - u*16 - float32(math.Sin(float64(u)*math.Pi))*9 + float32(i%3)*2
		rad := 1.6 + (1-u)*2.6
		p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, scenicWhite.Alpha((1-u)*0.78), rad)
	}
}

// drawSummerSurfSceneDesktop 渲染暑假专属海浪冲浪背景与动态冲浪吉祥物。
func drawSummerSurfSceneDesktop(p *ui.Painter, r ui.Rect, spec theme.DashboardSceneSpec, c theme.SceneColors, t float32) {
	w, h := r.W, r.H
	darkness := spec.Sky.Darkness()
	oceanDeep := theme.LerpColor(ui.Hex("#0A4D8C"), c.Base, 0.30+darkness*0.45)
	oceanMid := theme.LerpColor(ui.Hex("#1386C8"), ui.Hex("#1E4C78"), darkness*0.58)
	oceanCrest := theme.LerpColor(ui.Hex("#4AD3E8"), ui.Hex("#3E78A8"), darkness*0.55)
	foamCol := theme.LerpColor(ui.Hex("#F0FAFF"), ui.Hex("#BAD9F0"), darkness*0.45)

	// 1. 远景左侧热带小岛与椰树剪影
	islandCol := theme.LerpColor(ui.Hex("#134B5F"), c.Base, 0.42+darkness*0.32)
	var island ui.Path
	island.MoveTo(r.X, r.Y+h*0.79)
	island.QuadTo(r.X+w*0.14, r.Y+h*0.71, r.X+w*0.31, r.Y+h*0.79)
	island.LineTo(r.X, r.Y+h*0.82)
	island.Close()
	p.FillPath(&island, islandCol.Alpha(0.85))

	drawPalm := func(bx, by, trunkH, lean float32) {
		topX, topY := bx+lean, by-trunkH
		var trunk ui.Path
		trunk.MoveTo(bx, by)
		trunk.QuadTo(bx+lean*0.35, by-trunkH*0.55, topX, topY)
		p.StrokePath(&trunk, 2.2, islandCol)
		for _, ang := range []float64{-2.5, -1.7, -0.9, -0.25, 0.35} {
			length := trunkH * 0.48
			tipX := topX + float32(math.Cos(ang))*length
			tipY := topY + float32(math.Sin(ang))*length*0.65 + 3
			var leaf ui.Path
			leaf.MoveTo(topX, topY)
			leaf.QuadTo((topX+tipX)*0.5, topY-4, tipX, tipY)
			p.StrokePath(&leaf, 1.8, islandCol)
		}
	}
	drawPalm(r.X+w*0.11, r.Y+h*0.76, 22, 5)
	drawPalm(r.X+w*0.17, r.Y+h*0.77, 16, -4)

	// 2. 后层起伏海面
	var backWave ui.Path
	backWave.MoveTo(r.X, r.Y+h*0.78)
	for i := 0; i <= 24; i++ {
		u := float32(i) / 24.0
		wy := r.Y + h*0.785 + float32(math.Sin(float64(u*10-t*1.4)))*3.5
		backWave.LineTo(r.X+w*u, wy)
	}
	backWave.LineTo(r.X+w, r.Y+h)
	backWave.LineTo(r.X, r.Y+h)
	backWave.Close()
	p.FillPathGradient(&backWave, ui.LinearGradient{
		Angle: 180,
		Stops: []ui.GradientStop{
			{Color: oceanMid, At: 0.76},
			{Color: oceanDeep, At: 1.0},
		},
	})

	// 3. 右侧卷起的弧形冲浪巨浪壁
	waveSwell := float32(math.Sin(float64(t*2.1))) * 2.5
	var surfWave ui.Path
	surfWave.MoveTo(r.X, r.Y+h*0.91)
	surfWave.QuadTo(r.X+w*0.46, r.Y+h*0.85+waveSwell*0.6, r.X+w*0.74, r.Y+h*0.67+waveSwell)
	surfWave.QuadTo(r.X+w*0.88, r.Y+h*0.585+waveSwell, r.X+w, r.Y+h*0.64)
	surfWave.LineTo(r.X+w, r.Y+h)
	surfWave.LineTo(r.X, r.Y+h)
	surfWave.Close()
	p.FillPathGradient(&surfWave, ui.LinearGradient{
		Angle: 180,
		Stops: []ui.GradientStop{
			{Color: oceanCrest, At: 0.60},
			{Color: oceanMid, At: 0.80},
			{Color: oceanDeep, At: 1.0},
		},
	})

	// 浪壁折射高光与浪尖翻涌白色泡沫
	var waveGlow ui.Path
	waveGlow.MoveTo(r.X+w*0.48, r.Y+h*0.89)
	waveGlow.QuadTo(r.X+w*0.72, r.Y+h*0.76+waveSwell, r.X+w*0.98, r.Y+h*0.69+waveSwell*0.5)
	p.StrokePath(&waveGlow, 3.5, ui.Hex("#9DF2FF").Alpha(0.30-darkness*0.12))

	var crestFoam ui.Path
	crestFoam.MoveTo(r.X+w*0.62, r.Y+h*0.77+waveSwell)
	crestFoam.QuadTo(r.X+w*0.82, r.Y+h*0.59+waveSwell, r.X+w, r.Y+h*0.64)
	p.StrokePath(&crestFoam, 3.2, foamCol.Alpha(0.82))

	for i := 0; i <= 7; i++ {
		u := float32(i) / 7.0
		fx := r.X + w*(0.66+u*0.33)
		fy := r.Y + h*(0.74-float32(math.Sin(float64(u)*math.Pi*0.78))*0.135) + waveSwell + float32(math.Sin(float64(t*3+float32(i))))*1.5
		rad := 2.4 + float32(i%3)*1.3
		p.Fill(ui.Rect{X: fx - rad, Y: fy - rad, W: rad * 2, H: rad * 2}, foamCol.Alpha(0.65), rad)
	}

	// 冲浪板底尾流白痕
	var wake ui.Path
	wake.MoveTo(r.X+w*0.73, r.Y+h-20+waveSwell*0.6)
	wake.QuadTo(r.X+w*0.84, r.Y+h-25+waveSwell*0.4, r.X+w*0.98, r.Y+h-18)
	p.StrokePath(&wake, 3.0, foamCol.Alpha(0.68))

	// 4. 冲浪吉祥物（踩在浪壁斜坡上随浪起伏微倾）
	if bmp := assets.HolidaySummerBitmap(); bmp != nil {
		imgH := min(float32(84), h*0.38)
		imgW := imgH * 1.05
		bob := float32(math.Sin(float64(t*2.1))) * 3.2
		tilt := -3 + float32(math.Cos(float64(t*1.9)))*2.4
		imgX := r.X + w*0.75 - imgW*0.5
		imgY := r.Y + h - 18 - imgH + bob
		cx, cy := imgX+imgW*0.5, imgY+imgH*0.7
		p.Transform(ui.Rotation(tilt), cx, cy, func() {
			p.Image(bmp, ui.Rect{X: imgX, Y: imgY, W: imgW, H: imgH}, ui.Contain)
		})
	}

	// 5. 冲浪板尾飞溅水花与底部前景轻浪白边
	baseX := r.X + w*0.76
	baseY := r.Y + h - 20 + float32(math.Sin(float64(t*2.1)))*2
	for i := 0; i <= 9; i++ {
		u := float32(math.Mod(float64(t*0.92+float32(i)*0.10), 1.0))
		px := baseX + u*36 + float32(math.Sin(float64(i)*1.9))*4
		py := baseY - float32(math.Sin(float64(u)*math.Pi))*13 + u*3
		rad := 1.5 + (1-u)*2.5
		p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, scenicWhite.Alpha((1-u)*0.80), rad)
	}
	for i := 0; i <= 4; i++ {
		u := float32(math.Mod(float64(t*0.25+float32(i)*0.2), 1.0))
		lx := r.X + w*(0.42+u*0.52)
		ly := r.Y + h - float32(10+(i%3)*5)
		p.Fill(ui.Rect{X: lx, Y: ly, W: 18, H: 2}, scenicWhite.Alpha(0.28*float32(math.Sin(float64(u)*math.Pi))), 1)
	}
}

func drawFireworkBurstDesktop(p *ui.Painter, cx, cy, radius float32, primary, accent ui.Color, alpha float32) {
	if alpha <= 0.01 {
		return
	}
	for i := 0; i < 10; i++ {
		ang := float64(i) * (2 * math.Pi / 10.0)
		cosA := float32(math.Cos(ang))
		sinA := float32(math.Sin(ang))
		col := primary
		if i%2 == 1 {
			col = accent
		}
		p.StrokePolyline([][2]float32{
			{cx + cosA*radius*0.25, cy + sinA*radius*0.25},
			{cx + cosA*radius, cy + sinA*radius},
		}, 1.2, col.Alpha(alpha))
		ex, ey := cx+cosA*radius, cy+sinA*radius
		p.Fill(ui.Rect{X: ex - 1.3, Y: ey - 1.3, W: 2.6, H: 2.6}, col.Alpha(alpha), 1.3)
	}
}

func drawSeasonalParticles(p *ui.Painter, r ui.Rect, g *scenicGeomCache, spec theme.DashboardSceneSpec, layout scenicSkyLayout, t float32) {
	if spec.Season == theme.SeasonWinter && !spec.SnowEnabled {
		return
	}
	snow := spec.SnowEnabled
	fireflies := spec.Season == theme.SeasonSummer && spec.Sky.Stars() > 0.6
	wind := float32(math.Sin(float64(spec.DailySeed))) * 7
	dom := layout.dominant()

	for i, pt := range g.particles {
		wave := float32(math.Sin(float64(pt.phase + t*(0.54+pt.x))))
		rx := float32(math.Mod(float64(r.W*pt.x+t*wind+wave*14), float64(r.W)))
		if rx < 0 {
			rx += r.W
		}
		var ry float32
		if fireflies {
			ry = r.H * (0.49 + 0.37*pt.y + 0.06*wave)
		} else {
			ry = float32(math.Mod(float64(r.H*pt.y+pt.speed*t), float64(r.H)))
		}
		px, py := r.X+rx, r.Y+ry

		brightness := float32(1)
		if snow {
			light := dom.illumination(rx/r.W, ry/r.H)
			baseB := float32(0.80)
			if spec.IsDark {
				baseB = 0.59
			}
			brightness = baseB + light*0.34
		}
		a := brightness * (0.44 + 0.35*pt.y) * theme.Fade(ry/r.H, 0.75, 0.96)
		if rx < r.W*0.48 && ry < r.H*0.64 {
			a *= 0.36
		}
		a = clampF32(a, 0, 1)
		if a <= 0.01 {
			continue
		}
		rad := pt.radius

		switch {
		case snow && i >= 76:
			rot := t * 16
			col := scenicWhite.Alpha(a)
			for k := 0; k < 3; k++ {
				ang := float64(rot+float32(k)*60) * math.Pi / 180.0
				dx := float32(math.Cos(ang)) * rad
				dy := float32(math.Sin(ang)) * rad
				p.StrokePolyline([][2]float32{{px - dx, py - dy}, {px + dx, py + dy}}, 0.85, col)
			}
		case snow:
			p.Fill(ui.Rect{X: px - rad, Y: py - rad, W: rad * 2, H: rad * 2}, scenicWhite.Alpha(a), rad)
		case fireflies:
			p.Fill(ui.Rect{X: px - rad*1.6, Y: py - rad*1.6, W: rad * 3.2, H: rad * 3.2}, ui.Hex("#FFED84").Alpha(a*0.28), rad*1.6)
			coreR := rad * 0.45
			p.Fill(ui.Rect{X: px - coreR, Y: py - coreR, W: coreR * 2, H: coreR * 2}, ui.Hex("#FFFFAA").Alpha(a*(0.6+0.4*wave)), coreR)
		default:
			var col ui.Color
			switch spec.Season {
			case theme.SeasonSpring:
				col = ui.Hex("#FFCCDC")
			case theme.SeasonAutumn:
				if i%2 == 0 {
					col = ui.Hex("#FFAB42")
				} else {
					col = ui.Hex("#FF7144")
				}
			default:
				col = ui.Hex("#A8E995")
			}
			rot := t*40 + pt.phase*90
			sx := rad * (0.72 + 0.28*wave)
			p.Transform(ui.Rotation(rot), px, py, func() {
				p.Fill(ui.Rect{X: px - sx, Y: py - rad*0.65, W: sx * 2, H: rad * 1.3}, col.Alpha(a), min(sx, rad*0.65))
			})
		}
	}
}

func drawFourPointSparkle(p *ui.Painter, cx, cy, radius float32, c ui.Color) {
	var path ui.Path
	inner := radius * 0.24
	path.MoveTo(cx, cy-radius)
	path.LineTo(cx+inner, cy-inner)
	path.LineTo(cx+radius, cy)
	path.LineTo(cx+inner, cy+inner)
	path.LineTo(cx, cy+radius)
	path.LineTo(cx-inner, cy+inner)
	path.LineTo(cx-radius, cy)
	path.LineTo(cx-inner, cy-inner)
	path.Close()
	p.FillPath(&path, c)
}

func clampF32(v, lo, hi float32) float32 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}
