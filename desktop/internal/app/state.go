package app

import (
	"context"
	"errors"
	"fmt"
	"image"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/core/update"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/browser"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/version"
)

// ResolveVersion 解析当前原生桌面端版本号：
// 优先采用链接期注入的 version.Version；若仍为 "dev" 且 mygo.App.Version()
// 非空非 "dev"，则平滑衔接返回 mygo 打包元信息中的版本号。
func ResolveVersion() string {
	v := strings.TrimSpace(version.String())
	if v != "" && v != "dev" {
		return v
	}
	if mv := strings.TrimSpace(mygo.App.Version()); mv != "" && mv != "dev" {
		return mv
	}
	return "dev"
}

// AppVersion 为当前运行实例的桌面端版本号（供窗口、设置页与更新检测共用）。
var AppVersion = ResolveVersion()

// 路由路径常量。
const (
	RouteDashboard   = "/dashboard"
	RouteTimetable   = "/timetable"
	RouteAcademic    = "/academic"
	RouteExams       = "/exams"
	RoutePlan        = "/plan"
	RouteCourses     = "/courses"
	RoutePortal      = "/portal"
	RouteNotices     = "/notices"
	RouteProfile     = "/profile"
	RouteSettings    = "/settings"
	RouteAppearance  = "/settings/appearance"
	RouteLogin       = "/login"
	RouteClassrooms  = "/classrooms"
	RouteEvaluation  = "/evaluation"
	RouteElective    = "/elective"
	RouteProcess     = "/process"
	RouteResources   = "/resources"
	RouteCampusSites = "/campus-sites"
	RouteNekoHub     = "/nekohub"
)

// ThemeMode 表示外观主题模式。
type ThemeMode int

const (
	ThemeModeAuto ThemeMode = iota
	ThemeModeLight
	ThemeModeDark
)

// Options 配置 State 构造（测试时可注入临时目录、模拟快照与固定时钟）。
type Options struct {
	DataDir      string
	ConfigPath   string
	Snapshot     *model.Snapshot
	Clock        *query.Clock
	SystemDark   bool
	ReduceMotion bool
	DisableIO    bool
	RunAsync     func(func())
}

// LoginFormState 持有登录页的表单与异步状态。
type LoginFormState struct {
	Username       string
	Password       string
	ShowPassword   bool
	Captcha        string
	Remember       bool
	CustomBaseURL  string
	ShowAdvanced   bool
	CaptchaBytes   []byte
	CaptchaBitmap  *ui.Bitmap
	CaptchaLoading bool
	CaptchaError   string
	SolvingCaptcha bool
	Submitting     bool
	SyncingAfter   bool
	Error          string
	StatusText     string
}

// TimetableUIState 持有课程表页面的筛选与视图状态。
type TimetableUIState struct {
	Week                  int
	WeekInitialized       bool
	WeekAutoAdvanced      bool
	DayAutoAdvanced       bool
	ShowSemesterTimetable bool
	BaseMode              bool // false=大节(6), true=小节(12)
	ActiveOnly            bool // 仅看本周
	HideEmptyWeekend      bool // 智能隐藏无课周末（默认开启）
	AgendaMode            bool // false=周网格, true=当日日程
	SelectedDay           int  // 1..7（当日日程模式）
	WeekPopoverOpen       bool
	DetailOpen            bool
	SelectedCell          *model.TimetableCell
	DetailActiveWeek      bool
}

// AcademicUIState 持有学业中心（成绩单 & 等级考试）的筛选状态。
type AcademicUIState struct {
	SubTab         int // 0=成绩单, 1=等级考试
	ScoreQuery     string
	ScoreSemester  string // ""=全部学期；其它为 "学年 学期"
	PropertyFilter int    // 0=全部, 1=必修, 2=限选, 3=任选, 4=其它
	PassFilter     int    // 0=全部, 1=仅及格, 2=未通过
	MergedScores   bool
	ExamsAll       bool
	ExamStatus     int // 0=全部, 1=待考试, 2=已结束
	ExamQuery      string
}

// PlanCoursesUIState 持有培养方案与我的课程搜索状态。
type PlanCoursesUIState struct {
	PlanQuery      string
	CourseQuery    string
	CourseFilter   int // 0=全部已修/在修, 1=本学期在修, 2=必修课, 3=选修课
	ExpandedGroups map[string]bool
}

// PortalUIState 持有教务门户与公告校历页面状态。
type PortalUIState struct {
	Section   int
	Keyword   string
	Search    LoadState[[]campus.PortalArticleItem]
	ColumnIdx int
	Page      int
	Loading   bool
	Error     string
	Articles  []campus.PortalArticleItem
	LoadedKey string
	// Stale 表示列表来自离线缓存；DetailStale 表示详情弹窗来自离线缓存。
	Stale          bool
	DetailStale    bool
	DetailOpen     bool
	DetailLoading  bool
	DetailError    string
	ActiveArticle  *campus.PortalArticleDetail
	ActiveURL      string
	NoticesSubTab  int // 0=教学公告, 1=校历
	NoticeWeek     int // 0=全部
	NoticeQuery    string
	NoticeOpen     bool
	SelectedNotice *model.Notice
	// 按教学周现拉公告的状态（周次 1..N）。
	NoticeWeekBusy  bool
	NoticeWeekError string
	// 资料下载聚合栏目（portal columnId=344）。
	Downloads LoadState[[]campus.PortalDownloadGroup]
	// 门户图文与校历图片缓存。
	ArticleImages   map[string]*ui.Bitmap
	ImageLoading    map[string]bool
	ImageErrors     map[string]string
	CalendarDetail  *campus.PortalArticleDetail
	CalendarLoading bool
	CalendarError   string
}

// SettingsDraft 持有设置页可编辑表单草稿。
type SettingsDraft struct {
	AcademicBaseURL string
	ShowCustomBase  bool
	AIEnabled       bool
	AIConsent       bool
	AIBaseURL       string
	AIModel         string
	AIAPIKey        string
	AIAPIKeyEnv     string
	ShowAPIKey      bool
	AITemperature   float64
	AIMaxToolRounds int
	AITimeoutSecond int
	AISendProfile   bool
	AutoFillCaptcha bool
	AISilentLogin   bool
	TestingAI       bool
	AITestMessage   string
	AITestOK        bool
	SaveMessage     string
	MonetDialogOpen bool
	AIDialogOpen    bool
	CLIDialogOpen   bool
	AboutDialogOpen bool
	AboutTab        int
	AboutScroll     ui.ScrollState
}

// State 是桌面端根状态模型（不持有任何 ui.Element 或 *ui.Context）。
type State struct {
	Guide GuideState
	mu    sync.Mutex

	Win               *mygo.Window
	SaveFile          func(mygo.SaveDialogOptions) (string, error)
	OpenFile          func(mygo.OpenDialogOptions) ([]string, error)
	ExportingCalendar bool
	Services          ui.Services

	DataDir    string
	DirSource  store.DirSource
	ConfigPath string
	DisableIO  bool

	Config   config.Config
	Snapshot *model.Snapshot
	Clock    query.Clock
	Query    *query.Service
	views    viewCache
	Campus   *campus.Service
	Writer   *store.Writer
	Palette  *theme.CoursePalette

	// 主题状态
	ThemeMode             ThemeMode
	SystemDark            bool
	SystemAccent          ui.Color
	ColorSource           theme.ColorSource
	SeedColor             ui.Color
	ColorVariant          tokens.Variant
	ExtractedPalette      []ui.Color
	ThemePopoverOpen      bool
	ReduceMotion          bool
	cachedTheme           *md3e.Theme
	themeDark             bool
	themeReduce           bool
	themeSource           theme.ColorSource
	themeSeed             ui.Color
	themeVariant          tokens.Variant
	themeInterfacePalette bool
	hasSyncedWin          bool
	syncedSource          mygo.ThemeSource
	syncedBg              ui.Color

	// 外壳导航与抽屉
	Router           *ui.Router
	NavID            string
	NavRevealPending bool
	SidebarExpanded  bool
	AISheetOpen      bool
	AISheetWidth     float32
	Pinned           bool
	PendingToasts    []md3e.SnackbarOptions
	OpenExternalFn   func(url string) error
	OpenInAppFn      func(url, title string) error
	Browser          *browser.Service

	// 同步状态
	Syncing               bool
	SyncError             string
	LastSyncNote          string
	DashboardGpaHelpOpen  bool
	Dashboard             DashboardState
	ClearCacheConfirmOpen bool
	QuickLoginOpen        bool
	QuickLoginPrompted    bool
	silentLoginRunning    atomic.Bool

	// 各页面状态
	Login                LoginFormState
	Timetable            TimetableUIState
	TimetableEdit        TimetableEditState
	Overrides            TimetableOverridesState
	NoticeImport         NoticeState
	Academic             AcademicUIState
	PlanCourses          PlanCoursesUIState
	Portal               PortalUIState
	Settings             SettingsDraft
	AI                   AIState
	Classroom            ClassroomState
	Evaluation           EvaluationState
	Elective             ElectiveUIState
	Process              ProcessState
	Resources            ResourceState
	CourseSearch         CatalogSearchState
	SkillTests           LoadState[campus.SkillTestScores]
	Feedback             FeedbackState
	Update               LoadState[update.CheckResult]
	UpdateCheckedAt      int64
	UpdateDialogOpen     bool
	IgnoredUpdateVersion string
	CLI                  CLIInfo
	OAuth                OAuthState
	NekoHub              NekoHubState
	ATrust               ATrustState
	// 许可声明弹窗贡献者区块状态与可注入测试钩子。
	Contributors          ContributorsState
	ContributorsAPIURL    string
	ContributorsCacheFile string
	ContributorsTTL       time.Duration
	ContributorsHTTP      *http.Client
	// 学籍档案隐私开关与照片异步加载。
	ProfileReveal   bool
	ProfilePhoto    LoadState[[]byte]
	ProfileBitmap   *ui.Bitmap
	ProfilePhotoURL string
	FeedbackClient  *feedback.Client
	UpdateClient    *update.Client
	runAsync        func(func())
	portalCache     *portalCache

	// 页面级滚动状态（跨帧稳定保留）
	ClassroomScroll  ui.ScrollState
	EvaluationScroll ui.ScrollState
	ElectiveScroll   ui.ScrollState
	ProcessScroll    ui.ScrollState
	ResourcesScroll  ui.ScrollState
	DashboardScroll  ui.ScrollState
	TimetableScroll  ui.ScrollState
	// TimetableGridScroll 保留周网格在窄窗口下的横向滚动位置。
	TimetableGridScroll                 ui.ScrollState
	AcademicScroll                      ui.ScrollState
	ExamsScroll                         ui.ScrollState
	PlanScroll                          ui.ScrollState
	CoursesScroll                       ui.ScrollState
	PortalScroll                        ui.ScrollState
	NoticesScroll                       ui.ScrollState
	ProfileScroll                       ui.ScrollState
	SettingsScroll                      ui.ScrollState
	AppearanceScroll                    ui.ScrollState
	AvatarDraft                         *AvatarCrop
	avatar                              *ui.Bitmap
	avatarRaw                           image.Image
	avatarFrames                        []*ui.Bitmap
	avatarDelays                        []time.Duration
	avatarPlayStart                     time.Time
	avatarPlayDone                      bool
	ConfirmAppearanceReset              bool
	AppearanceDirty, AppearanceDragging bool
	forceReduceMotion                   bool
	themeFont, themeRadius              float64
	LoginScroll                         ui.ScrollState
}

// New 初始化桌面端应用状态并加载共享数据目录缓存。
func New(opts Options) *State {
	env := store.SystemEnv()
	dataDir := opts.DataDir
	dirSource := store.SourceFlag
	if dataDir == "" {
		dataDir, dirSource = store.ResolveDataDir("", env)
	}
	configPath := opts.ConfigPath
	if configPath == "" {
		configPath, _ = store.ResolveConfigPath(env)
	}

	var cfg config.Config
	if opts.DisableIO {
		cfg = config.Default()
		cfg.Path = configPath
	} else {
		cfg = config.Load(configPath)
		if _, err := os.Stat(filepath.Join(dataDir, "ai-config.json")); err == nil {
			if shared, err := config.ReadDesktopAI(dataDir); err == nil {
				cfg.LLM = llmFromDesktop(shared, cfg.LLM.APIKeyEnv)
			}
		}
		if base, err := config.ReadDesktopAcademicBase(dataDir); err == nil && base.IsCustom {
			cfg.Academic.BaseURL = base.Custom
		}
		if theme, err := config.ReadDesktopTheme(dataDir); err == nil && theme != "system" {
			cfg.UI.Theme = theme
		}
	}

	var snap *model.Snapshot
	if opts.Snapshot != nil {
		snap = opts.Snapshot
	} else if opts.DisableIO {
		snap = model.NewFromPairs(dataDir, map[string]string{})
	} else {
		snap = store.ReadSnapshot(dataDir)
	}

	clk := query.SystemClock()
	if opts.Clock != nil {
		clk = *opts.Clock
	}

	campusSvc := campus.NewService(dataDir, nil)
	writer := store.NewWriter(dataDir)
	if !opts.DisableIO {
		campusSvc.SetWriter(func(patch campus.Patch) (campus.WriteReport, error) {
			rep, err := writer.Apply(store.Patch{Set: patch.Set, Delete: patch.Delete})
			return campus.WriteReport{
				Written:     rep.Written,
				StoragePath: rep.Path,
				BridgePort:  rep.BridgePort,
				BridgeError: rep.BridgeError,
			}, err
		})
	}
	_ = campusSvc.SetBaseURL(cfg.EffectiveAcademicBase())

	qSvc := query.New(snap, clk, AppVersion)
	pal := theme.NewCoursePalette()

	initialRoute := RouteDashboard
	initialNav := "dashboard"
	if !snap.LoggedIn() && !snap.HasData() {
		initialRoute = RouteLogin
		initialNav = "login"
	}

	curWeek, hasWeek := academic.TeachingWeekOn(clk.Today)
	if !hasWeek || curWeek <= 0 {
		curWeek = 1
	}

	runAsync := opts.RunAsync
	if runAsync == nil {
		runAsync = func(work func()) { go work() }
	}
	seedColor := theme.BrandSeedColor
	if parsed, ok := theme.ParseHexColor(cfg.UI.SeedColor); ok {
		seedColor = parsed
	}
	adv := qSvc.ScheduleAdvance(clk.Today, clk.MinuteOfDay)
	initialWeek := curWeek
	weekAutoAdvanced := false
	if adv.WeekFinished && adv.HasNextWeek {
		initialWeek = adv.NextWeek
		weekAutoAdvanced = true
	}
	initialDay := clk.Today.Weekday()
	dayAutoAdvanced := false
	if adv.TodayFinished && adv.HasNextDayWeek {
		initialDay = adv.NextDay.Weekday()
		dayAutoAdvanced = true
	}
	s := &State{
		runAsync:        runAsync,
		Classroom:       ClassroomState{MinSpan: academic.ClassroomMinFreeSpan},
		Feedback:        FeedbackState{Draft: feedback.Payload{Anonymous: true}},
		FeedbackClient:  feedback.NewClient(""),
		UpdateClient:    update.NewClient(""),
		DataDir:         dataDir,
		DirSource:       dirSource,
		ConfigPath:      configPath,
		DisableIO:       opts.DisableIO,
		Config:          cfg,
		Snapshot:        snap,
		Clock:           clk,
		Query:           qSvc,
		Campus:          campusSvc,
		Writer:          writer,
		Palette:         pal,
		ThemeMode:       themeModeFromConfig(cfg.UI.Theme),
		SystemDark:      opts.SystemDark,
		ColorSource:     theme.NormalizeColorSource(cfg.UI.ColorSource),
		SeedColor:       seedColor,
		ColorVariant:    theme.VariantFromKey(cfg.UI.ColorVariant),
		ReduceMotion:    opts.ReduceMotion,
		Router:          ui.NewRouter(initialRoute),
		NavID:           initialNav,
		SidebarExpanded: cfg.UI.Sidebar,
		AISheetWidth:    400,
		OpenExternalFn:  mygo.Shell.OpenExternal,
		SaveFile:        mygo.Dialog.Save,
		OpenFile:        mygo.Dialog.Open,
		Timetable: TimetableUIState{
			Week:             initialWeek,
			WeekInitialized:  true,
			WeekAutoAdvanced: weekAutoAdvanced,
			DayAutoAdvanced:  dayAutoAdvanced,
			HideEmptyWeekend: readHideEmptyWeekend(snap, writer, opts.DisableIO),
			SelectedDay:      initialDay,
		},
		Portal: PortalUIState{
			Page: 1,
		},
	}

	// 预填记住的账号/密码与当前教务地址
	if u, p, ok := campusSvc.SavedCredential(snap); ok {
		s.Login.Username = u
		s.Login.Password = p
		s.Login.Remember = true
	} else if u := campusSvc.SavedNumber(snap); u != "" {
		s.Login.Username = u
	}
	s.Login.CustomBaseURL = cfg.EffectiveAcademicBase()

	s.syncSettingsDraftFromConfig()
	s.registerPaletteFromSnapshot()
	if !opts.DisableIO {
		s.Classroom.Preferred, _, _ = s.Writer.ReadKey(model.KeyClassroomDefaultBuilding)
	}
	s.initOfflinePages()
	s.restoreCachedLoads()
	if raw, ok := snap.Get(model.KeyUpdateCheckedAt); ok {
		s.UpdateCheckedAt, _ = strconv.ParseInt(strings.TrimSpace(raw), 10, 64)
	}
	if raw, ok := snap.Get("desktop.ignored_update_version"); ok {
		s.IgnoredUpdateVersion = strings.TrimSpace(raw)
	}
	s.initAI()
	s.initBrowser()
	s.initATrust()
	s.loadDashboardLayout()
	s.forceReduceMotion = opts.ReduceMotion
	a := s.Dashboard.Layout.Appearance
	s.ReduceMotion = opts.ReduceMotion || a.PowerSaving || a.ReduceMotion
	s.loadAvatar()
	s.RestoreGuide(false)
	return s
}

func themeModeFromConfig(raw string) ThemeMode {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case config.ThemeLight:
		return ThemeModeLight
	case config.ThemeDark:
		return ThemeModeDark
	default:
		return ThemeModeAuto
	}
}

func (m ThemeMode) configValue() string {
	switch m {
	case ThemeModeLight:
		return config.ThemeLight
	case ThemeModeDark:
		return config.ThemeDark
	default:
		return config.ThemeAuto
	}
}

// IsDark 返回当前实际生效的深浅模式。
func (s *State) IsDark() bool {
	switch s.ThemeMode {
	case ThemeModeLight:
		return false
	case ThemeModeDark:
		return true
	default:
		return s.SystemDark
	}
}

// EffectiveSeedColor 返回当前实际生效的莫奈种子色。
func (s *State) EffectiveSeedColor() ui.Color {
	switch s.ColorSource {
	case theme.ColorSourceSystem:
		if s.SystemAccent.A > 0 {
			return s.SystemAccent
		}
		if s.SeedColor.A > 0 {
			return s.SeedColor
		}
		return theme.BrandSeedColor
	case theme.ColorSourceMonet:
		if s.SeedColor.A > 0 {
			return s.SeedColor
		}
		return theme.BrandSeedColor
	default:
		return theme.BrandSeedColor
	}
}

// HarbinNow 返回与 s.Clock 对齐的哈尔滨本地时刻（Asia/Shanghai）。
func (s *State) HarbinNow() time.Time {
	loc := theme.HarbinLocation()
	d := s.Clock.Today
	if d.Year == 0 {
		return time.Now().In(loc)
	}
	mins := s.Clock.MinuteOfDay
	if mins < 0 {
		mins = 0
	}
	if mins >= 24*60 {
		mins = 24*60 - 1
	}
	return time.Date(d.Year, time.Month(d.Month), d.Day, mins/60, mins%60, 0, 0, loc)
}

// DashboardSceneSpec 返回当前哈尔滨天文昼夜、季节与节日对应的概览风景规格。
func (s *State) DashboardSceneSpec() theme.DashboardSceneSpec {
	now := s.HarbinNow()
	sky := theme.HarbinCelestialAt(now)
	date := s.Clock.Today
	if date.Year == 0 {
		date = academic.Date{Year: now.Year(), Month: int(now.Month()), Day: now.Day()}
	}
	festivalID := query.ActiveFestivalOn(date)
	return theme.BuildDashboardSceneSpec(date, sky, festivalID, s.IsDark(), !s.ReduceMotion)
}

// CurrentTheme 返回缓存的 BetterHRBUST MD3E 主题（支持品牌色与莫奈动态取色，不叠加全局昼夜着色）。
func (s *State) CurrentTheme() *md3e.Theme {
	dark := s.IsDark()
	source := theme.NormalizeColorSource(string(s.ColorSource))
	seed := s.EffectiveSeedColor()
	variant := s.ColorVariant
	a := s.Dashboard.Layout.Appearance
	if !s.UsingCover() {
		if s.Dashboard.Layout.CoverMonet && source == theme.ColorSourceMonet {
			source = theme.ColorSourceBrand
		}
		if a.LandscapeMonet && a.Seed() != "" {
			source = theme.ColorSourceMonet
			seed = ui.Hex(a.Seed())
		}
	}
	// A manually chosen interface palette overrides (but never overwrites) the
	// saved Monet/system/landscape source. Clearing it restores that exact source.
	p, interfacePalette := theme.InterfacePaletteByID(a.InterfacePalette)
	if interfacePalette {
		source, seed, variant = theme.ColorSourceMonet, p.Seed, p.Variant
	}
	if s.cachedTheme != nil &&
		s.themeDark == dark && s.themeFont == a.Font && s.themeRadius == a.Radius &&
		s.themeReduce == s.ReduceMotion &&
		s.themeSource == source &&
		s.themeSeed == seed &&
		s.themeVariant == variant && s.themeInterfacePalette == interfacePalette {
		return s.cachedTheme
	}
	s.cachedTheme = theme.BuildThemeWithConfig(theme.ThemeConfig{
		Dark:             dark,
		ReduceMotion:     s.ReduceMotion,
		Source:           source,
		Seed:             seed,
		Variant:          variant,
		InterfacePalette: interfacePalette,
	})
	s.themeFont, s.themeRadius = a.Font, a.Radius
	s.cachedTheme.TextScale = float32(a.Font)
	s.cachedTheme.Shapes = theme.ScaledShapes(float32(a.Radius))
	s.themeDark = dark
	s.themeReduce = s.ReduceMotion
	s.themeSource = source
	s.themeSeed = seed
	s.themeVariant = variant
	s.themeInterfacePalette = interfacePalette
	return s.cachedTheme
}

func (s *State) syncThemeAndInvalidate() {
	s.cachedTheme = nil
	s.SyncWindowTheme(s.CurrentTheme())
	if s.Services != (ui.Services{}) {
		s.Services.Invalidate()
	}
}

func (s *State) persistColorPreferences() {
	s.syncThemeAndInvalidate()
	src := theme.NormalizeColorSource(string(s.ColorSource))
	if src == theme.ColorSourceBrand {
		s.Config.UI.ColorSource = ""
	} else {
		s.Config.UI.ColorSource = string(src)
	}
	if s.SeedColor.A > 0 && s.SeedColor != theme.BrandSeedColor {
		s.Config.UI.SeedColor = theme.FormatHexColor(s.SeedColor)
	} else if src == theme.ColorSourceBrand {
		s.Config.UI.SeedColor = ""
	} else if s.SeedColor.A > 0 {
		s.Config.UI.SeedColor = theme.FormatHexColor(s.SeedColor)
	}
	if key := theme.KeyForVariant(s.ColorVariant); key == config.ColorVariantTonalSpot {
		s.Config.UI.ColorVariant = ""
	} else {
		s.Config.UI.ColorVariant = key
	}
	if s.DisableIO || s.Config.Path == "" {
		return
	}
	if err := s.Config.Save(); err != nil {
		s.Toast("保存配色偏好失败：" + err.Error())
	}
}

// SetColorSource 切换配色来源（品牌靛蓝 / 莫奈取色 / 跟随系统强调色）并立即持久化。
func (s *State) SetColorSource(src theme.ColorSource) {
	s.ColorSource = theme.NormalizeColorSource(string(src))
	s.persistColorPreferences()
}

// SetSeedColor 应用指定莫奈种子色并自动切换为莫奈取色模式。
func (s *State) SetSeedColor(c ui.Color) {
	if c.A == 0 {
		return
	}
	s.SeedColor = ui.RGBA(c.R, c.G, c.B, 1)
	s.ColorSource = theme.ColorSourceMonet
	s.persistColorPreferences()
}

// SetColorVariant 切换莫奈色彩风格（标准/表现力/鲜活/还原/克制）。
// 若当前仍处于默认品牌靛蓝，自动切入莫奈动态模式使风格切换立即可见。
func (s *State) SetColorVariant(v tokens.Variant) {
	s.ColorVariant = v
	if s.ColorSource == theme.ColorSourceBrand {
		s.ColorSource = theme.ColorSourceMonet
		if s.SeedColor.A == 0 {
			s.SeedColor = theme.BrandSeedColor
		}
	}
	s.persistColorPreferences()
}

// ResetBrandTheme 一键恢复 BetterHRBUST 默认品牌靛蓝配色与标准风格。
func (s *State) ResetBrandTheme() {
	s.ColorSource = theme.ColorSourceBrand
	s.SeedColor = theme.BrandSeedColor
	s.ColorVariant = tokens.TonalSpot
	s.persistColorPreferences()
}

// PickMonetImage 打开系统文件选择器读取图片并提取莫奈色板。
func (s *State) PickMonetImage() {
	if s.OpenFile == nil {
		s.Toast("当前环境不支持打开图片选择器")
		return
	}
	s.runAsync(func() {
		paths, err := s.OpenFile(mygo.OpenDialogOptions{
			Title: "选择壁纸或图片提取莫奈配色",
			Filters: []mygo.FileFilter{
				{Name: "图片文件", Extensions: []string{"png", "jpg", "jpeg", "webp", "gif"}},
			},
		})
		if err != nil {
			s.Dispatch(func() {
				s.Toast("选择图片失败：" + err.Error())
			})
			return
		}
		if len(paths) == 0 || strings.TrimSpace(paths[0]) == "" {
			return
		}
		pal, err := theme.ExtractMonetPaletteFromFile(paths[0])
		if err != nil {
			s.Dispatch(func() {
				s.Toast("图片取色失败：" + err.Error())
			})
			return
		}
		s.Dispatch(func() {
			s.ExtractedPalette = pal
			if len(pal) > 0 {
				s.SetSeedColor(pal[0])
				s.Toast(fmt.Sprintf("已从图片提取 %d 个莫奈候选色并应用 %s", len(pal), theme.FormatHexColor(pal[0])))
			}
		})
	})
}

// SetThemeMode 切换主题模式并按需落盘。
func (s *State) SetThemeMode(mode ThemeMode) {
	s.ThemeMode = mode
	s.Config.UI.Theme = mode.configValue()
	s.cachedTheme = nil
	if mygo.App.IsReady() {
		source := s.desiredThemeSource()
		mygo.Theme.SetSource(source)
		s.syncedSource = source
		if mode == ThemeModeAuto {
			s.SystemDark = mygo.Theme.IsDark()
			prefs := mygo.Theme.Preferences()
			if prefs.Accent.A > 0 {
				s.SystemAccent = ui.RGB(prefs.Accent.R, prefs.Accent.G, prefs.Accent.B)
			}
		}
	}
	if s.DisableIO {
		return
	}
	if _, _, err := config.WriteDesktopTheme(s.DataDir, s.Config.UI.Theme); err != nil {
		s.Toast("保存主题失败：" + err.Error())
		return
	}
	if s.Config.Path != "" {
		if err := s.Config.Save(); err != nil {
			s.Toast("保存本地配置失败：" + err.Error())
		}
	}
}

func readHideEmptyWeekend(snap *model.Snapshot, writer *store.Writer, disableIO bool) bool {
	if snap != nil {
		if raw, ok := snap.Get(model.KeyTimetableHideEmptyWeekend); ok {
			return !strings.EqualFold(strings.TrimSpace(raw), "false")
		}
	}
	if !disableIO && writer != nil {
		if raw, ok, err := writer.ReadKey(model.KeyTimetableHideEmptyWeekend); err == nil && ok {
			return !strings.EqualFold(strings.TrimSpace(raw), "false")
		}
	}
	return true
}

// SetHideEmptyWeekend 切换「智能隐藏无课周末」开关并持久化到共享 storage.json。
func (s *State) SetHideEmptyWeekend(enabled bool) {
	s.Timetable.HideEmptyWeekend = enabled
	if s.DisableIO || s.Writer == nil {
		return
	}
	val := "true"
	if !enabled {
		val = "false"
	}
	if _, err := s.Writer.Apply(store.Patch{
		Set: map[string]string{model.KeyTimetableHideEmptyWeekend: val},
	}); err != nil {
		s.Toast("保存课表设置失败：" + err.Error())
	}
}

// SetSidebarExpanded 切换侧栏折叠态并立即持久化到本地配置。
func (s *State) SetSidebarExpanded(v bool) {
	if s.SidebarExpanded == v {
		return
	}
	s.SidebarExpanded = v
	s.Config.UI.Sidebar = v
	if s.DisableIO || s.Config.Path == "" {
		return
	}
	if err := s.Config.Save(); err != nil {
		s.Toast("保存侧栏状态失败：" + err.Error())
	}
}

// desiredThemeSource 返回当前外观模式对应的 mygo 主题源。
// 只有显式浅色/深色才锁定主题；跟随系统时必须交还给 ThemeSystem，
// 否则系统切换深浅色会被一次 SetSource 永久覆盖。
func (s *State) desiredThemeSource() mygo.ThemeSource {
	switch s.ThemeMode {
	case ThemeModeLight:
		return mygo.ThemeLight
	case ThemeModeDark:
		return mygo.ThemeDark
	default:
		return mygo.ThemeSystem
	}
}

// SyncWindowTheme 把主题色同步到原生窗口背景与系统标题栏主题源。
func (s *State) SyncWindowTheme(th *md3e.Theme) {
	if s.Win == nil || s.Win.IsDestroyed() || th == nil {
		return
	}
	bg := th.Colors.Surface
	if !s.hasSyncedWin || s.syncedBg != bg {
		s.Win.SetBackgroundColor(fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B))
		s.syncedBg = bg
	}
	source := s.desiredThemeSource()
	if !s.hasSyncedWin || s.syncedSource != source {
		mygo.Theme.SetSource(source)
		s.syncedSource = source
	}
	s.hasSyncedWin = true
}

// Dispatch 在主线程安全执行 UI 状态变更并触发重绘。
func (s *State) Dispatch(fn func()) {
	if fn == nil {
		return
	}
	if s.Win != nil && !s.Win.IsDestroyed() {
		s.Win.Update(fn)
		return
	}
	fn()
	if s.Services != (ui.Services{}) {
		s.Services.Invalidate()
	}
}

// Toast 入队一条底部提示消息。
func (s *State) Toast(msg string) {
	if strings.TrimSpace(msg) == "" {
		return
	}
	s.PendingToasts = append(s.PendingToasts, md3e.SnackbarOptions{
		Message:   msg,
		ShowClose: true,
		Duration:  3500 * time.Millisecond,
	})
}

// Navigate 切换主内容区路由并同步侧栏激活项。
func (s *State) Navigate(navID string) {
	if navID == "source_site" {
		s.OpenAcademicSourceSite()
		return
	}
	if navID == "course-lib" {
		navID = "courses"
		s.CourseSearch.Mode = 1
	}
	route := RouteForNav(navID)
	if s.Guide.Active && s.NavID != navID {
		s.Guide.Reveal = true
		s.Guide.Started = time.Time{}
		if navID == "login" {
			s.Guide = GuideState{}
		}
	}
	if s.NavID != navID {
		s.NavRevealPending = true
		s.QuickLoginPrompted = false
	}
	s.NavID = navID
	if navID == "dashboard" {
		if s.Dashboard.CoverPlayer != nil && !s.Dashboard.CoverPlayer.Playing() && !(s.Dashboard.CoverPlayer.Ended() && s.coverPlaybackEffective() == DashboardCoverPlaybackOnce) {
			func() {
				defer func() { _ = recover() }()
				s.Dashboard.CoverPlayer.Play()
			}()
		}
	} else {
		s.PauseDashboardCoverPlayer()
	}
	if s.Router.Path() != route {
		s.Router.Push(route)
	}
	if navID == "portal" {
		if !s.Portal.Loading && len(s.Portal.Articles) == 0 && s.Portal.Error == "" && !s.DisableIO {
			s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page)
		}
		if !s.Portal.Downloads.Ready && !s.Portal.Downloads.Busy && !s.DisableIO {
			s.FetchPortalDownloads()
		}
	}
	if navID == "profile" && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() {
		s.FetchProfilePhoto()
	}
	if navID == "academic" && s.Academic.SubTab == 1 && (!s.SkillTests.Ready || s.SkillTests.Stale) && !s.SkillTests.Busy && s.SkillTests.Error == "" && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && !s.DisableIO {
		s.FetchSkillTests()
	}
	if navID == "classrooms" && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && !s.DisableIO {
		if (!s.Classroom.Options.Ready || s.Classroom.Options.Stale) && !s.Classroom.Options.Busy && s.Classroom.Options.Error == "" {
			s.FetchClassroomOptions()
		}
	}
	if navID == "evaluation" && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && !s.DisableIO {
		if (!s.Evaluation.Tasks.Ready || s.Evaluation.Tasks.Stale) && !s.Evaluation.Tasks.Busy && s.Evaluation.Tasks.Error == "" {
			s.FetchEvaluations()
		}
	}
	if navID == "elective" && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && !s.DisableIO {
		if s.Elective.Overview == nil && !s.Elective.Loading {
			s.FetchElectiveAll()
		}
	}
	if navID == "nekohub" {
		s.EnsureNekoHubWebView()
		s.injectNekoHubBridge()
	}
	if navID == "login" && len(s.Login.CaptchaBytes) == 0 && !s.Login.CaptchaLoading && !s.DisableIO {
		s.RefreshCaptcha()
	}
}

// RouteForNav 将侧栏 ID 映射到 Router 路径。
func RouteForNav(navID string) string {
	switch navID {
	case "classrooms":
		return RouteClassrooms
	case "evaluation":
		return RouteEvaluation
	case "elective":
		return RouteElective
	case "process":
		return RouteProcess
	case "resources":
		return RouteResources
	case "campus_sites":
		return RouteCampusSites
	case "nekohub":
		return RouteNekoHub
	case "timetable":
		return RouteTimetable
	case "academic":
		return RouteAcademic
	case "exams":
		return RouteExams
	case "plan":
		return RoutePlan
	case "courses":
		return RouteCourses
	case "portal":
		return RoutePortal
	case "notices":
		return RouteNotices
	case "profile":
		return RouteProfile
	case "appearance":
		return RouteAppearance
	case "settings":
		return RouteSettings
	case "login":
		return RouteLogin
	default:
		return RouteDashboard
	}
}

// NavTitle 返回页面中文标题。
func NavTitle(navID string) string {
	switch navID {
	case "classrooms":
		return "空教室查询"
	case "evaluation":
		return "教学评教"
	case "elective":
		return "选课中心"
	case "process":
		return "本科教学进程"
	case "resources":
		return "资料查找"
	case "campus_sites":
		return "校园服务"
	case "nekohub":
		return "NekoHub"
	case "timetable":
		return "课程表"
	case "academic":
		return "学业中心"
	case "exams":
		return "考试日程"
	case "plan":
		return "培养方案"
	case "courses":
		return "我的课程"
	case "portal":
		return "教务门户"
	case "notices":
		return "教学公告与校历"
	case "profile":
		return "学籍档案"
	case "settings":
		return "设置"
	case "login":
		return "登录教务系统"
	default:
		return "概览"
	}
}

// OpenExternal 优先在应用内置 WebView 窗口打开外部链接；
// 平台不支持或创建失败时回退系统默认浏览器。
func (s *State) OpenExternal(rawURL string) {
	target, err := normalizeExternalURL(rawURL)
	if err != nil {
		if strings.TrimSpace(rawURL) != "" {
			s.Toast(err.Error())
		}
		return
	}
	if s.OpenInAppFn != nil {
		if err := s.OpenInAppFn(target, ""); err == nil {
			return
		}
	}
	s.OpenInSystemBrowser(target)
}

// ReloadSnapshot 重新从磁盘加载共享 storage.json 并刷新查询服务与课程色板。
func (s *State) ReloadSnapshot() {
	if s.DisableIO {
		return
	}
	previousAccount := s.Snapshot.Account()
	snap := store.ReadSnapshot(s.DataDir)
	if snap == nil || snap.LoadError != "" {
		if snap != nil && snap.LoadError != "" {
			s.Toast(snap.LoadError)
		}
		return
	}
	s.Snapshot = snap
	s.views = viewCache{}
	if snap.Account() != previousAccount {
		s.MatchProcessClass()
		s.ProfileBitmap = nil
		s.ProfilePhoto = LoadState[[]byte]{}
		s.ProfilePhotoURL = ""
		s.CLI.Loaded = false
	}
	s.Query = query.New(snap, s.Clock, AppVersion)
	s.registerPaletteFromSnapshot()
}

func (s *State) registerPaletteFromSnapshot() {
	if s.Snapshot == nil || s.Palette == nil {
		return
	}
	keys := make([]string, 0, 32)
	for _, base := range []bool{false, true} {
		tb := academic.NormalizeTimetable(s.Snapshot.Timetable(base))
		for _, cell := range tb.Cells {
			if k := academic.CourseKeyOfCell(cell); k != "" {
				keys = append(keys, k)
			}
		}
	}
	for _, custom := range s.Snapshot.CustomCourses() {
		keys = append(keys, academic.CourseKeyOfCustom(custom))
	}
	for _, c := range s.Snapshot.CurrentCourses() {
		if k := academic.CourseKeyOf(c.CourseName, c.CourseSeq, c.CourseID, ""); k != "" {
			keys = append(keys, k)
		}
	}
	s.Palette.Register(keys)
}

func (s *State) syncSettingsDraftFromConfig() {
	s.Settings.AcademicBaseURL = s.Config.EffectiveAcademicBase()
	s.Settings.AIEnabled = s.Config.LLM.Enabled
	s.Settings.AIConsent = s.Config.LLM.Consent
	s.Settings.AIBaseURL = s.Config.LLM.BaseURL
	s.Settings.AIModel = s.Config.LLM.Model
	s.Settings.AIAPIKey = s.Config.LLM.APIKey
	s.Settings.AIAPIKeyEnv = s.Config.LLM.APIKeyEnv
	s.Settings.AITemperature = s.Config.LLM.Temperature
	s.Settings.AIMaxToolRounds = s.Config.LLM.MaxToolRounds
	s.Settings.AITimeoutSecond = s.Config.LLM.TimeoutSecond
	s.Settings.AISendProfile = s.Config.LLM.SendProfile
	s.Settings.AutoFillCaptcha = s.Config.LLM.AutoFillCaptcha
	s.Settings.AISilentLogin = s.Config.LLM.SilentLogin
}

// ApplyAcademicBase 是教务基址的单一事实源：归一化 → 持久化（storage.json + config.json）
// → 切换 HTTP 客户端 → 失效旧基址的现拉数据与验证码 → 同步登录页/设置页草稿。
//
// persist 为真且地址确有变化时才写盘，避免每次刷新验证码都落盘。
// 登录页"应用/恢复官方"与设置页"恢复官方默认"都走这里，切回即生效、重启不复活。
func (s *State) ApplyAcademicBase(raw string, persist bool) error {
	base, err := campus.NormalizeBase(raw)
	if err != nil {
		return err
	}
	changed := s.Campus.BaseURL() != base

	if persist && !s.DisableIO && changed {
		// WriteDesktopAcademicBase 内部对官方/空地址自动删键重置。
		if _, _, err := config.WriteDesktopAcademicBase(s.DataDir, base); err != nil {
			return err
		}
	}

	// 无论是否写盘，都更新内存配置：门户等现拉接口读 EffectiveAcademicBase()。
	if base == campus.OfficialBaseURL {
		s.Config.Academic.BaseURL = ""
	} else {
		s.Config.Academic.BaseURL = base
	}
	if persist && !s.DisableIO && changed && s.Config.Path != "" {
		if err := s.Config.Save(); err != nil {
			return err
		}
	}

	if err := s.Campus.SetBaseURL(base); err != nil {
		return err
	}
	s.Login.CustomBaseURL = base
	if changed {
		s.resetCampusPages()
		s.deleteDesktopCaches()
		s.Portal.LoadedKey = ""
		s.Portal.Articles = nil
		s.Portal.Loading = false
		s.Portal.Stale = false
		s.Portal.DetailStale = false
		resetLoad(&s.Portal.Search)
		s.Portal.ActiveArticle = nil
		s.Portal.DetailOpen = false
		s.Login.CaptchaBytes, s.Login.CaptchaBitmap = nil, nil
		s.Login.Captcha = ""
		s.Login.CaptchaError = ""
		s.Browser.SyncAcademicSession()
	}
	s.syncSettingsDraftFromConfig()
	return nil
}

// RefreshCaptcha 异步从教务系统拉取新验证码图片并解码为位图。
func (s *State) RefreshCaptcha() {
	if s.Login.CaptchaLoading {
		return
	}
	if err := s.ApplyAcademicBase(s.Login.CustomBaseURL, true); err != nil {
		s.Login.CaptchaError = err.Error()
		return
	}
	if s.Config.UsingATrust() && s.Campus.BaseURL() != campus.ATrustBaseURL {
		_ = s.Campus.SetBaseURL(campus.ATrustBaseURL)
	}
	s.Login.CaptchaLoading = true
	s.Login.CaptchaError = ""
	s.Login.Captcha = ""

	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		raw, err := s.Campus.Captcha(ctx)
		var bmp *ui.Bitmap
		var decodeErr error
		if err == nil {
			bmp, decodeErr = ui.DecodeBitmap(raw)
		}
		s.Dispatch(func() {
			s.Login.CaptchaLoading = false
			if err != nil {
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Connected = false
					s.Login.CaptchaError = "校园 VPN（aTrust）未连接或已过期，请先在上方完成 aTrust 认证"
				} else {
					s.Login.CaptchaError = err.Error()
				}
				return
			}
			if decodeErr != nil {
				s.Login.CaptchaError = "验证码图片解码失败：" + decodeErr.Error()
				return
			}
			s.Login.CaptchaBytes = raw
			s.Login.CaptchaBitmap = bmp
			s.Login.CaptchaError = ""
			if s.Config.LLM.AutoFillCaptcha && s.CanUseAI() {
				s.SolveLoginCaptcha()
			}
		})
	}()
}

// SubmitLogin 异步执行教务登录，成功后自动触发全量数据同步。
func (s *State) SubmitLogin() {
	if s.Login.Submitting {
		return
	}
	if err := s.ApplyAcademicBase(s.Login.CustomBaseURL, true); err != nil {
		s.Login.Error = "教务地址无效：" + err.Error()
		return
	}
	req := campus.LoginRequest{
		Username: strings.TrimSpace(s.Login.Username),
		Password: strings.TrimSpace(s.Login.Password),
		Captcha:  strings.TrimSpace(s.Login.Captcha),
		Remember: s.Login.Remember,
	}
	if req.Username == "" || req.Password == "" || req.Captcha == "" {
		s.Login.Error = "请完整填写学号、密码和验证码"
		return
	}

	s.resetCampusPages()
	s.Login.Submitting = true
	s.Login.SyncingAfter = false
	s.Login.Error = ""
	s.Login.StatusText = "正在验证教务登录…"

	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
		defer cancel()
		res, err := s.Campus.Login(ctx, req)
		if err != nil {
			s.Dispatch(func() {
				s.Login.Submitting = false
				s.Login.StatusText = ""
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Connected = false
					s.Login.Error = "校园 VPN（aTrust）未连接或已过期，请先重新连接 aTrust"
					return
				}
				s.Login.Error = err.Error()
				s.RefreshCaptcha()
			})
			return
		}
		s.Dispatch(func() {
			s.Login.SyncingAfter = true
			s.Login.StatusText = "登录成功，正在全量同步课表与成绩…"
			s.ReloadSnapshot()
			if s.NavID == "login" && s.Snapshot.Account() == res.StudentNumber {
				s.prepareGuideAfterVerifiedLogin()
			}
			s.Browser.SyncAcademicSession()
		})
		syncCtx, syncCancel := context.WithTimeout(context.Background(), 90*time.Second)
		defer syncCancel()
		syncRes, syncErr := s.Campus.Sync(syncCtx, campus.SyncOptions{Account: res.StudentNumber})
		s.Dispatch(func() {
			s.Login.Submitting = false
			s.Login.SyncingAfter = false
			s.Login.StatusText = ""
			s.Login.Captcha = ""
			s.ReloadSnapshot()
			if syncErr != nil {
				s.Toast("登录成功，但部分同步失败：" + syncErr.Error())
			} else if len(syncRes.Failures) > 0 {
				s.Toast("同步完成（部分项告警）：" + strings.Join(syncRes.Failures, "；"))
			} else {
				s.Toast("登录并同步完成")
			}
			s.QuickLoginOpen = false
			s.QuickLoginPrompted = false
			s.Classroom.QuickLoginOpen = false
			s.Classroom.QuickLoginPrompted = false
			if s.NavID == "login" {
				s.Navigate("dashboard")
				if syncErr == nil && s.Snapshot.Account() == res.StudentNumber && (len(syncRes.Failures) == 0 || s.Snapshot.HasData()) {
					s.RestoreGuide(true)
				}
			} else {
				s.refreshCurrentPageAfterLogin()
			}
			s.ResumePendingOAuth()
		})
	}()
}

// TriggerSync 异步执行一次全量同步。
func (s *State) TriggerSync() {
	if s.Syncing {
		return
	}
	s.Syncing = true
	s.SyncError = ""
	account := s.Snapshot.Account()
	if s.Config.UsingATrust() && s.Campus.BaseURL() != campus.ATrustBaseURL {
		_ = s.Campus.SetBaseURL(campus.ATrustBaseURL)
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 90*time.Second)
		defer cancel()
		res, err := s.Campus.Sync(ctx, campus.SyncOptions{Account: account})
		s.Dispatch(func() {
			s.Syncing = false
			s.ReloadSnapshot()
			if err != nil {
				s.SyncError = err.Error()
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Connected = false
					s.ATrust.HasWebProxy = false
					s.Toast("校园 VPN（aTrust）未连接或已过期，请先重新连接 aTrust")
					return
				}
				if res.Expired || errors.Is(err, campus.ErrNoSession) {
					if s.Config.LLM.SilentLogin && s.silentLoginReady() {
						s.Toast("教务会话已过期，正在尝试静默登录…")
						s.TrySilentLogin()
					} else {
						if s.Config.UsingATrust() && s.ATrust.Connected {
							s.Toast("aTrust 已连接，但教务登录已过期，请在弹窗中输入验证码重新登录教务")
						} else {
							s.Toast("教务会话已过期，请在弹窗中重新登录教务")
						}
						s.OpenQuickLogin()
					}
				} else {
					s.Toast("同步失败：" + err.Error())
				}
				return
			}
			if len(res.Failures) > 0 {
				s.LastSyncNote = "同步完成，部分失败：" + strings.Join(res.Failures, "；")
				s.Toast(s.LastSyncNote)
				if s.Snapshot.HasData() {
					s.resumeGuideAfterSuccessfulSync(account)
				}
				return
			}
			s.LastSyncNote = "已更新至最新教务数据"
			s.Toast("教务数据同步成功")
			s.resumeGuideAfterSuccessfulSync(account)
		})
	}()
}

// Logout 结束教务会话（保留本地缓存可供离线浏览）。
func (s *State) Logout() {
	s.resetCampusPages()
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		err := s.Campus.Logout(ctx)
		s.Dispatch(func() {
			s.ReloadSnapshot()
			s.Browser.ClearAcademicSession()
			if err != nil {
				s.Toast("退出登录时出现告警：" + err.Error())
			} else {
				s.Toast("已退出教务登录（本地缓存已保留）")
			}
			s.Navigate("login")
		})
	}()
}

// ClearOfflineCache 清化学业同步缓存与现拉数据缓存（对齐 Android「清理缓存」）：
// 保留登录会话、记住的凭据、课表手动改动（自定义/调课/停课）与全部设置；
// 清理后需重新同步或刷新才能再次看到数据。
func (s *State) ClearOfflineCache() {
	if s.DisableIO {
		return
	}
	keys := []string{
		model.KeyProfile, model.KeyScores, model.KeyScoreYears, model.KeyPlan,
		model.KeyTimetableCombine, model.KeyTimetableBase,
		model.KeyExams, model.KeyNotices, model.KeyNoticeWeeks,
		model.KeyCurrentCourses, model.KeySyncMeta, model.KeyClassroomOptions,
	}
	keys = append(keys, model.DesktopCacheKeys()...)
	if _, err := s.Writer.Apply(store.Patch{Delete: keys}); err != nil {
		s.Toast("清理缓存失败：" + err.Error())
		return
	}
	s.portalCache = nil
	s.resetCampusPages()
	s.Portal.LoadedKey = ""
	s.Portal.Articles = nil
	s.Portal.Loading = false
	s.Portal.Stale = false
	s.Portal.DetailStale = false
	s.Portal.ActiveArticle = nil
	s.Portal.DetailOpen = false
	resetLoad(&s.Portal.Search)
	s.ReloadSnapshot()
	s.Toast("离线缓存已清理（登录状态、课表改动与设置已保留）")
}

// LoadPortalColumn 异步拉取教务处门户栏目文章列表。
func (s *State) LoadPortalColumn(colIdx, page int) {
	if colIdx < 0 || colIdx >= len(campus.PortalColumns) {
		colIdx = 0
	}
	if page < 1 {
		page = 1
	}
	col := campus.PortalColumns[colIdx]
	key := fmt.Sprintf("%s#%d", col.ID, page)
	s.Portal.ColumnIdx = colIdx
	s.Portal.Page = page
	s.Portal.Loading = true
	s.Portal.Error = ""
	s.Portal.LoadedKey = key
	s.Portal.Stale = false
	s.Portal.Articles = nil
	if cached, ok := s.portalColumnCache(key); ok {
		s.Portal.Articles = cached
		s.Portal.Stale = true
	}

	base := s.Config.EffectiveAcademicBase()
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		items, err := campus.FetchPortalColumn(s.Campus.PortalContext(ctx), base, col.ID, page)
		s.Dispatch(func() {
			if s.Portal.LoadedKey != key {
				return
			}
			s.Portal.Loading = false
			if err != nil {
				s.Portal.Error = err.Error()
				return
			}
			s.Portal.Articles = items
			s.Portal.Stale = false
			s.persistPortalColumn(key, items)
		})
	}()
}

// OpenPortalArticle 异步拉取门户文章详情并展示弹窗；命中离线缓存时先展示缓存再后台刷新。
func (s *State) OpenPortalArticle(item campus.PortalArticleItem) {
	s.Portal.DetailOpen = true
	s.Portal.DetailLoading = true
	s.Portal.DetailError = ""
	s.Portal.DetailStale = false
	s.Portal.ActiveArticle = &campus.PortalArticleDetail{
		ID:    item.ID,
		Title: item.Title,
		Meta:  item.Date,
	}
	s.Portal.ActiveURL = item.URL
	if cached, ok := s.portalArticleCache(item.ID); ok && !(len(cached.Images) == 0 && strings.Contains(cached.Content, "[图片")) {
		s.Portal.ActiveArticle = &cached
		s.Portal.DetailStale = true
		for _, img := range cached.Images {
			s.EnsurePortalImage(img)
		}
	}

	base := s.Config.EffectiveAcademicBase()
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		detail, err := campus.FetchPortalArticle(s.Campus.PortalContext(ctx), base, item.ID)
		s.Dispatch(func() {
			if s.Portal.ActiveURL != item.URL {
				return
			}
			s.Portal.DetailLoading = false
			if err != nil {
				s.Portal.DetailError = err.Error()
				return
			}
			s.Portal.ActiveArticle = &detail
			s.Portal.DetailStale = false
			s.persistPortalArticle(item.ID, detail)
			for _, img := range detail.Images {
				s.EnsurePortalImage(img)
			}
		})
	}()
}

// EnsurePortalImage 异步下载并解码门户文章/校历图片，缓存到 Portal.ArticleImages。
func (s *State) EnsurePortalImage(rawURL string) {
	if s.DisableIO || strings.TrimSpace(rawURL) == "" {
		return
	}
	if s.Portal.ArticleImages == nil {
		s.Portal.ArticleImages = make(map[string]*ui.Bitmap)
	}
	if s.Portal.ImageLoading == nil {
		s.Portal.ImageLoading = make(map[string]bool)
	}
	if s.Portal.ImageErrors == nil {
		s.Portal.ImageErrors = make(map[string]string)
	}
	if _, ok := s.Portal.ArticleImages[rawURL]; ok || s.Portal.ImageLoading[rawURL] {
		return
	}
	s.Portal.ImageLoading[rawURL] = true
	delete(s.Portal.ImageErrors, rawURL)

	base := s.Config.EffectiveAcademicBase()
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
		if err != nil {
			s.Dispatch(func() {
				s.Portal.ImageLoading[rawURL] = false
				s.Portal.ImageErrors[rawURL] = err.Error()
			})
			return
		}
		req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
		if base != "" {
			req.Header.Set("Referer", strings.TrimRight(base, "/")+"/")
		}
		client := s.Campus.PortalHTTPClient()
		client.Timeout = 20 * time.Second
		resp, err := client.Do(req)
		if err != nil {
			s.Dispatch(func() {
				s.Portal.ImageLoading[rawURL] = false
				s.Portal.ImageErrors[rawURL] = err.Error()
			})
			return
		}
		defer resp.Body.Close()
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			s.Dispatch(func() {
				s.Portal.ImageLoading[rawURL] = false
				s.Portal.ImageErrors[rawURL] = fmt.Sprintf("HTTP %d", resp.StatusCode)
			})
			return
		}
		data, err := io.ReadAll(io.LimitReader(resp.Body, 16*1024*1024))
		if err != nil {
			s.Dispatch(func() {
				s.Portal.ImageLoading[rawURL] = false
				s.Portal.ImageErrors[rawURL] = err.Error()
			})
			return
		}
		bmp, err := ui.DecodeBitmap(data)
		if err != nil {
			s.Dispatch(func() {
				s.Portal.ImageLoading[rawURL] = false
				s.Portal.ImageErrors[rawURL] = "图片解码失败：" + err.Error()
			})
			return
		}
		s.Dispatch(func() {
			s.Portal.ImageLoading[rawURL] = false
			s.Portal.ArticleImages[rawURL] = bmp
		})
	}()
}

// EnsureCalendarImages 拉取官方校历文章（articleId=416）中的校历图片。
func (s *State) EnsureCalendarImages() {
	if s.DisableIO || s.Portal.CalendarLoading || s.Portal.CalendarDetail != nil {
		return
	}
	if cached, ok := s.portalArticleCache("416"); ok {
		s.Portal.CalendarDetail = &cached
		for _, img := range cached.Images {
			s.EnsurePortalImage(img)
		}
		return
	}
	s.Portal.CalendarLoading = true
	s.Portal.CalendarError = ""
	base := s.Config.EffectiveAcademicBase()
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		detail, err := campus.FetchPortalArticle(s.Campus.PortalContext(ctx), base, "416")
		s.Dispatch(func() {
			s.Portal.CalendarLoading = false
			if err != nil {
				s.Portal.CalendarError = err.Error()
				return
			}
			s.Portal.CalendarDetail = &detail
			s.persistPortalArticle("416", detail)
			for _, img := range detail.Images {
				s.EnsurePortalImage(img)
			}
		})
	}()
}

// SaveSettings persists the shared desktop settings and the local environment-key preference.
// SaveSettings 将当前设置草稿校验、落盘并给出提示。
func (s *State) SaveSettings() error {
	return s.saveSettings(false)
}

// SaveSettingsQuiet 静默保存当前设置草稿并立即生效（用于即时生效控件）。
func (s *State) SaveSettingsQuiet() error {
	return s.saveSettings(true)
}

func (s *State) saveSettings(quiet bool) (err error) {
	defer func() {
		if err != nil && !quiet {
			s.Settings.SaveMessage = "保存设置失败：" + err.Error()
		}
	}()

	base, err := campus.NormalizeBase(s.Settings.AcademicBaseURL)
	if err != nil {
		if quiet {
			// 输入过程中若 URL 暂不合法，仍先保存其余 AI/UI 配置，不中断输入。
			base = s.Config.Academic.BaseURL
			if base == "" {
				base = campus.OfficialBaseURL
			}
			err = nil
		} else {
			return err
		}
	}

	next := s.Config
	next.Academic.BaseURL = base
	if base == campus.OfficialBaseURL {
		next.Academic.BaseURL = ""
	}
	next.LLM.Enabled = s.Settings.AIEnabled
	next.LLM.Consent = s.Settings.AIConsent
	next.LLM.BaseURL = strings.TrimSpace(s.Settings.AIBaseURL)
	next.LLM.Model = strings.TrimSpace(s.Settings.AIModel)
	next.LLM.APIKey = strings.TrimSpace(s.Settings.AIAPIKey)
	next.LLM.APIKeyEnv = strings.TrimSpace(s.Settings.AIAPIKeyEnv)
	next.LLM.Temperature = s.Settings.AITemperature
	next.LLM.MaxToolRounds = s.Settings.AIMaxToolRounds
	next.LLM.TimeoutSecond = s.Settings.AITimeoutSecond
	next.LLM.SendProfile = s.Settings.AISendProfile
	next.LLM.AutoFillCaptcha = s.Settings.AutoFillCaptcha
	next.LLM.SilentLogin = s.Settings.AISilentLogin
	next.UI.Theme = s.ThemeMode.configValue()
	next.UI.Sidebar = s.SidebarExpanded
	if src := theme.NormalizeColorSource(string(s.ColorSource)); src == theme.ColorSourceBrand {
		next.UI.ColorSource = ""
	} else {
		next.UI.ColorSource = string(src)
	}
	if s.SeedColor.A > 0 && (s.ColorSource != theme.ColorSourceBrand || s.SeedColor != theme.BrandSeedColor) {
		next.UI.SeedColor = theme.FormatHexColor(s.SeedColor)
	} else {
		next.UI.SeedColor = ""
	}
	if key := theme.KeyForVariant(s.ColorVariant); key == config.ColorVariantTonalSpot {
		next.UI.ColorVariant = ""
	} else {
		next.UI.ColorVariant = key
	}
	next = next.Normalized()

	if !s.DisableIO {
		if _, _, err = config.WriteDesktopTheme(s.DataDir, next.UI.Theme); err != nil {
			return err
		}
		if next.Path != "" {
			if err := next.Save(); err != nil {
				return err
			}
		}
	}
	s.Config = next
	// 基址的 storage 键、客户端切换、旧缓存失效与草稿同步统一走单一事实源。
	if err := s.ApplyAcademicBase(base, true); err != nil {
		return err
	}

	// AI 共享配置最后保存：即使 ai-config.json 损坏/被占用而失败，
	// 也不阻断已完成的基址重置与主题/配置保存，仅降级为告警。
	var aiErr error
	if !s.DisableIO {
		aiErr = s.saveSharedAI(next.LLM)
	}
	if aiErr != nil {
		msg := "设置已保存（AI 配置保存失败：" + aiErr.Error() + "）"
		s.Settings.SaveMessage = msg
		s.Toast(msg)
		return nil
	}
	if !quiet {
		s.syncSettingsDraftFromConfig()
		s.Settings.SaveMessage = "设置已保存"
		s.Toast("设置已保存")
	} else {
		s.Settings.SaveMessage = ""
	}
	return nil
}

func llmFromDesktop(d config.DesktopAIFile, keyEnv string) config.LLMSettings {
	return config.LLMSettings{
		Enabled: d.Enabled, Consent: d.Consent, BaseURL: d.BaseURL, Model: d.Model,
		APIKey: d.APIKey, APIKeyEnv: keyEnv, Temperature: d.Temperature,
		MaxToolRounds: d.MaxToolRounds, TimeoutSecond: d.TimeoutSeconds,
		SendProfile: d.SendProfile, AutoFillCaptcha: d.AutoFillCaptcha, SilentLogin: d.SilentLogin,
	}
}

func (s *State) saveSharedAI(cfg config.LLMSettings) error {
	clear := cfg.APIKey == ""
	_, err := config.ApplyDesktopAIPatch(s.DataDir, config.DesktopAIPatch{
		Enabled: &cfg.Enabled, Consent: &cfg.Consent, BaseURL: &cfg.BaseURL, Model: &cfg.Model,
		APIKey: &cfg.APIKey, ClearKey: &clear, Temperature: &cfg.Temperature,
		MaxToolRounds: &cfg.MaxToolRounds, TimeoutSeconds: &cfg.TimeoutSecond,
		SendProfile: &cfg.SendProfile, AutoFillCaptcha: &cfg.AutoFillCaptcha, SilentLogin: &cfg.SilentLogin,
	})
	return err
}
