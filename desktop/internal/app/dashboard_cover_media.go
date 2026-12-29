package app

import (
	"bytes"
	"errors"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"os"
	"path/filepath"
	"strings"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	"github.com/egoist/mygo/ui/video"
	"github.com/imicola/mygo-md3e/tokens"
	_ "golang.org/x/image/webp"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

const (
	// 封面媒体类型（与 Android CoverKind 对齐）。
	DashboardCoverKindStatic   = "static"
	DashboardCoverKindAnimated = "animated"
	DashboardCoverKindVideo    = "video"

	// 播放方式（与 Android CoverPlayback 对齐）。
	DashboardCoverPlaybackOnce = "once"
	DashboardCoverPlaybackLoop = "loop"

	DashboardCoverMaxAnimatedBytes = 30 * 1024 * 1024
	DashboardCoverMaxVideoBytes    = 100 * 1024 * 1024
)

// NormalizeDashboardCoverKind 规整封面类型，未知值回退为静态图。
func NormalizeDashboardCoverKind(raw string) string {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case DashboardCoverKindAnimated, "gif", "apng":
		return DashboardCoverKindAnimated
	case DashboardCoverKindVideo:
		return DashboardCoverKindVideo
	default:
		return DashboardCoverKindStatic
	}
}

// NormalizeDashboardCoverPlayback 规整播放方式，默认循环播放。
func NormalizeDashboardCoverPlayback(raw string) string {
	if strings.EqualFold(strings.TrimSpace(raw), DashboardCoverPlaybackOnce) {
		return DashboardCoverPlaybackOnce
	}
	return DashboardCoverPlaybackLoop
}

// DashboardCoverIsDynamic 判断是否为动图或视频封面。
func DashboardCoverIsDynamic(kind string) bool {
	return NormalizeDashboardCoverKind(kind) != DashboardCoverKindStatic
}

// DashboardCoverKindForFile 根据文件扩展名判断封面类型。
func DashboardCoverKindForFile(name string) string {
	switch strings.ToLower(filepath.Ext(strings.TrimSpace(name))) {
	case ".gif", ".apng":
		return DashboardCoverKindAnimated
	case ".mp4", ".m4v", ".mov", ".webm", ".3gp", ".mkv":
		return DashboardCoverKindVideo
	default:
		return DashboardCoverKindStatic
	}
}

// DashboardCoverFileName 返回封面在数据目录中的文件名：静态图沿用原常量，动态媒体保留扩展名。
func DashboardCoverFileName(kind, sourcePath string) string {
	if NormalizeDashboardCoverKind(kind) == DashboardCoverKindStatic {
		return DashboardCoverFile
	}
	ext := strings.ToLower(filepath.Ext(strings.TrimSpace(sourcePath)))
	ext = strings.TrimPrefix(ext, ".")
	if ext == "" || len(ext) > 5 || strings.ContainsAny(ext, "/\\.") {
		if NormalizeDashboardCoverKind(kind) == DashboardCoverKindVideo {
			ext = "mp4"
		} else {
			ext = "gif"
		}
	}
	return "dashboard-cover." + ext
}

// ValidateDashboardCoverFile 校验动态封面文件大小上限。
func ValidateDashboardCoverFile(kind string, size int64) error {
	switch NormalizeDashboardCoverKind(kind) {
	case DashboardCoverKindAnimated:
		if size > DashboardCoverMaxAnimatedBytes {
			return errors.New("动图文件不能超过 30MB")
		}
	case DashboardCoverKindVideo:
		if size > DashboardCoverMaxVideoBytes {
			return errors.New("视频文件不能超过 100MB")
		}
	}
	return nil
}

func decodeCoverBitmap(data []byte) (*ui.Bitmap, error) {
	if bmp, err := ui.DecodeBitmapScaled(data, 1920); err == nil && bmp != nil {
		return bmp, nil
	}
	img, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	return ui.NewBitmap(img), nil
}

// dashboardCoverBackup 记录进入封面编辑前的状态，用于「取消」完整回滚。
type dashboardCoverBackup struct {
	CoverFile         string
	CoverKind         string
	CoverPlayback     string
	CoverZoom         float64
	CoverOffsetX      float64
	CoverOffsetY      float64
	HeaderExtraHeight float32
	CoverMonet        bool
	FileBytes         []byte
	FileName          string
	ColorSource       theme.ColorSource
	SeedColor         ui.Color
	ColorVariant      tokens.Variant
	ExtractedPalette  []ui.Color
}

func (s *State) captureDashboardCoverBackup() {
	d := &s.Dashboard
	if d.CoverBackup != nil {
		return
	}
	b := &dashboardCoverBackup{
		CoverFile:         strings.TrimSpace(d.Layout.CoverFile),
		CoverKind:         NormalizeDashboardCoverKind(d.Layout.CoverKind),
		CoverPlayback:     NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback),
		CoverZoom:         clampFloat64(d.Layout.CoverZoom, 1, 3),
		CoverOffsetX:      clampFloat64(d.Layout.CoverOffsetX, -1, 1),
		CoverOffsetY:      clampFloat64(d.Layout.CoverOffsetY, -1, 1),
		HeaderExtraHeight: DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight),
		CoverMonet:        d.Layout.CoverMonet,
		ColorSource:       s.ColorSource,
		SeedColor:         s.SeedColor,
		ColorVariant:      s.ColorVariant,
		ExtractedPalette:  append([]ui.Color(nil), s.ExtractedPalette...),
	}
	if b.CoverFile != "" {
		if path := s.DashboardCoverPath(); path != "" {
			if data, err := os.ReadFile(path); err == nil {
				b.FileBytes = data
				b.FileName = b.CoverFile
			}
		}
	}
	d.CoverBackup = b
}

func (s *State) clearDashboardCoverBackup() {
	s.Dashboard.CoverBackup = nil
}

func (s *State) closeDashboardCoverPlayer() {
	d := &s.Dashboard
	if d.CoverPlayer != nil {
		func() {
			defer func() { _ = recover() }()
			d.CoverPlayer.Pause()
			d.CoverPlayer.Close()
		}()
	}
	d.CoverPlayer = nil
	d.CoverPlayerKey = ""
}

func (s *State) coverPlaybackEffective() string {
	d := &s.Dashboard
	if d.CoverEditorOpen {
		return NormalizeDashboardCoverPlayback(d.CoverDraftPlayback)
	}
	return NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback)
}

// EnsureDashboardCoverPlayer 创建/更新动图与视频封面的播放器，并按当前播放方式与页面状态同步播放。
func (s *State) EnsureDashboardCoverPlayer() {
	d := &s.Dashboard
	kind := NormalizeDashboardCoverKind(d.Layout.CoverKind)
	if !s.UsingCover() || !DashboardCoverIsDynamic(kind) {
		s.closeDashboardCoverPlayer()
		return
	}
	file := strings.TrimSpace(d.Layout.CoverFile)
	if file == "" {
		s.closeDashboardCoverPlayer()
		return
	}
	path := s.DashboardCoverPath()
	if path == "" {
		s.closeDashboardCoverPlayer()
		return
	}
	if _, err := os.Stat(path); err != nil {
		s.closeDashboardCoverPlayer()
		return
	}
	key := path + "|" + kind
	if d.CoverPlayer == nil || d.CoverPlayerKey != key {
		s.closeDashboardCoverPlayer()
		var player *ui.VideoPlayer
		var err error
		if kind == DashboardCoverKindAnimated {
			data, readErr := os.ReadFile(path)
			if readErr != nil {
				return
			}
			if strings.EqualFold(filepath.Ext(path), ".apng") {
				dec, decErr := ui.NewAPNGDecoder(data)
				if decErr != nil {
					return
				}
				player, err = ui.NewVideoPlayer(dec)
			} else {
				dec, decErr := ui.NewGIFDecoder(data)
				if decErr != nil {
					return
				}
				player, err = ui.NewVideoPlayer(dec)
			}
		} else {
			player, err = video.Open(path)
		}
		if err != nil || player == nil {
			return
		}
		player.SetMuted(true)
		d.CoverPlayer = player
		d.CoverPlayerKey = key
	}
	loop := s.coverPlaybackEffective() != DashboardCoverPlaybackOnce
	if d.CoverPlayer.Loop() != loop {
		wasEnded := d.CoverPlayer.Ended()
		d.CoverPlayer.SetLoop(loop)
		if loop && wasEnded {
			d.CoverPlayer.Seek(0)
			d.CoverPlayer.Play()
		}
	}
	if s.NavID != "" && s.NavID != "dashboard" {
		if d.CoverPlayer.Playing() {
			d.CoverPlayer.Pause()
		}
		return
	}
	if d.CoverPlayer.Ended() && !loop {
		return
	}
	if !d.CoverPlayer.Playing() {
		d.CoverPlayer.Play()
	}
}

// PauseDashboardCoverPlayer 在离开概览页等场景暂停动态封面播放。
func (s *State) PauseDashboardCoverPlayer() {
	if s.Dashboard.CoverPlayer != nil {
		func() {
			defer func() { _ = recover() }()
			if s.Dashboard.CoverPlayer.Playing() {
				s.Dashboard.CoverPlayer.Pause()
			}
		}()
	}
}

// PickDashboardCover 打开系统文件选择器选择封面（图片 / 动图 / 视频）。
func (s *State) PickDashboardCover() {
	if s.OpenFile == nil {
		s.Toast("当前环境不支持打开文件选择器")
		return
	}
	run := s.runAsync
	if run == nil {
		run = func(work func()) { go work() }
	}
	run(func() {
		paths, err := s.OpenFile(mygo.OpenDialogOptions{
			Title: "选择概览页封面（图片 / 动图 / 视频）",
			Filters: []mygo.FileFilter{
				{Name: "支持的媒体（图片 / 动图 / 视频）", Extensions: []string{"png", "jpg", "jpeg", "webp", "bmp", "gif", "apng", "mp4", "m4v", "mov", "webm", "3gp", "mkv"}},
				{Name: "静态图片", Extensions: []string{"png", "jpg", "jpeg", "webp", "bmp"}},
				{Name: "动图", Extensions: []string{"gif", "apng"}},
				{Name: "视频", Extensions: []string{"mp4", "m4v", "mov", "webm", "3gp", "mkv"}},
			},
		})
		if err != nil {
			s.Dispatch(func() { s.Toast("选择封面失败：" + err.Error()) })
			return
		}
		if len(paths) == 0 || strings.TrimSpace(paths[0]) == "" {
			return
		}
		s.Dispatch(func() {
			if err := s.SetDashboardCoverFile(paths[0]); err != nil {
				s.Toast("读取封面文件失败：" + err.Error())
			}
		})
	})
}

// SetDashboardCoverFile 读取并复制本地图片 / 动图 / 视频作为自定义封面，同时进入封面调整界面。
func (s *State) SetDashboardCoverFile(path string) error {
	path = strings.TrimSpace(path)
	if path == "" {
		return errors.New("文件路径为空")
	}
	kind := DashboardCoverKindForFile(path)
	data, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	if err := ValidateDashboardCoverFile(kind, int64(len(data))); err != nil {
		return err
	}

	var bmp *ui.Bitmap
	var img image.Image
	switch kind {
	case DashboardCoverKindAnimated:
		ext := strings.ToLower(filepath.Ext(path))
		if ext == ".apng" {
			if _, decErr := ui.NewAPNGDecoder(data); decErr != nil {
				return fmt.Errorf("无法解析所选动图：%w", decErr)
			}
		} else {
			if _, decErr := ui.NewGIFDecoder(data); decErr != nil {
				return fmt.Errorf("无法解析所选动图：%w", decErr)
			}
		}
		bmp, _ = decodeCoverBitmap(data)
		img, _, _ = image.Decode(bytes.NewReader(data))
	case DashboardCoverKindVideo:
		// 视频画面由系统媒体框架播放，首帧/取色在加载播放器后由播放器呈现。
		bmp = nil
		img = nil
	default:
		bmp, err = decodeCoverBitmap(data)
		if err != nil {
			return fmt.Errorf("不支持的图片格式：%w", err)
		}
		img, _, _ = image.Decode(bytes.NewReader(data))
	}

	// 首次进入编辑（或从无封面开始设置）时记录回滚快照；编辑中「重选」不覆盖最初快照。
	s.captureDashboardCoverBackup()

	name := DashboardCoverFileName(kind, path)
	if !s.DisableIO && strings.TrimSpace(s.DataDir) != "" {
		if err := os.MkdirAll(s.DataDir, 0o700); err != nil {
			return err
		}
		if err := os.WriteFile(filepath.Join(s.DataDir, name), data, 0o600); err != nil {
			return err
		}
	}

	d := &s.Dashboard
	wasEditorOpen := d.CoverEditorOpen
	s.closeDashboardCoverPlayer()
	d.MenuOpen = false
	d.Layout.CoverFile = name
	d.Layout.CoverKind = kind
	d.Layout.CoverPlayback = DashboardCoverPlaybackLoop
	d.Layout.CoverZoom = 1
	d.Layout.CoverOffsetX = 0
	d.Layout.CoverOffsetY = 0
	d.CoverBitmap = bmp
	d.CoverImage = img
	d.CoverTransparent = ImageHasTransparentPixels(img)
	d.CoverLoadedFile = ""
	d.CoverLoadedKind = ""
	d.CoverDraftZoom = 1
	d.CoverDraftOffsetX = 0
	d.CoverDraftOffsetY = 0
	d.CoverDraftExtra = float64(DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))
	if !wasEditorOpen {
		d.CoverDraftMonet = d.Layout.CoverMonet
	}
	d.CoverDraftPlayback = DashboardCoverPlaybackLoop
	d.CoverEditorOpen = true
	d.CoverDragActive = false
	d.HeaderPressOn = false
	d.HeaderResizing = false
	if !strings.HasPrefix(name, "dashboard-cover.img") || kind != DashboardCoverKindStatic {
		d.CoverLoadedFile = name
		d.CoverLoadedKind = kind
	}
	if kind == DashboardCoverKindVideo {
		// 视频不阻塞静态位图，保留 nil 让播放器绘制；标记为已加载避免重复解码失败。
		d.CoverLoadedFile = name
		d.CoverLoadedKind = kind
	}
	s.EnsureDashboardCoverPlayer()
	if d.CoverDraftMonet && kind != DashboardCoverKindVideo {
		// 更换封面图片时立即依据新图重新提取并同步莫奈配色。
		s.ApplyDashboardCoverMonet(true)
	}
	s.DashboardScroll.ScrollTo(0, 0, ui.Smooth)
	return nil
}

// OpenDashboardCoverEditor 打开封面调整界面；无封面时转为选择文件。
func (s *State) OpenDashboardCoverEditor() {
	d := &s.Dashboard
	d.MenuOpen = false
	if strings.TrimSpace(d.Layout.CoverFile) == "" {
		s.PickDashboardCover()
		return
	}
	s.EnsureDashboardCoverLoaded()
	s.captureDashboardCoverBackup()
	d.CoverDraftZoom = clampFloat64(d.Layout.CoverZoom, 1, 3)
	if d.CoverDraftZoom < 1 {
		d.CoverDraftZoom = 1
	}
	d.CoverDraftOffsetX = clampFloat64(d.Layout.CoverOffsetX, -1, 1)
	d.CoverDraftOffsetY = clampFloat64(d.Layout.CoverOffsetY, -1, 1)
	d.CoverDraftExtra = float64(DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))
	d.CoverDraftMonet = d.Layout.CoverMonet
	d.CoverDraftPlayback = NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback)
	d.CoverEditorOpen = true
	d.CoverDragActive = false
	d.Customizing = false
	d.ExitConfirmOpen = false
	d.HeaderPressOn = false
	d.HeaderResizing = false
	s.EnsureDashboardCoverPlayer()
	s.DashboardScroll.ScrollTo(0, 0, ui.Smooth)
}

// CommitDashboardCoverEditor 保存当前封面调整状态（确定 / 返回 / Esc 等价操作）。
func (s *State) CommitDashboardCoverEditor() {
	d := &s.Dashboard
	if !d.CoverEditorOpen {
		return
	}
	backup := d.CoverBackup
	d.MenuOpen = false
	d.CoverDragActive = false
	d.HeaderPressOn = false
	d.HeaderResizing = false
	d.Layout.CoverZoom = clampFloat64(d.CoverDraftZoom, 1, 3)
	if d.Layout.CoverZoom < 1 {
		d.Layout.CoverZoom = 1
	}
	d.Layout.CoverOffsetX = clampFloat64(d.CoverDraftOffsetX, -1, 1)
	d.Layout.CoverOffsetY = clampFloat64(d.CoverDraftOffsetY, -1, 1)
	d.Layout.HeaderExtraHeight = DashboardHeaderExtraClamp(float32(d.CoverDraftExtra))
	d.Layout.Appearance.Landscape = "custom"
	d.Layout.CoverMonet = d.CoverDraftMonet
	d.Layout.CoverPlayback = NormalizeDashboardCoverPlayback(d.CoverDraftPlayback)
	d.CoverEditorOpen = false
	d.CoverBackup = nil
	if backup != nil && backup.CoverFile != "" && backup.CoverFile != d.Layout.CoverFile {
		if !s.DisableIO && strings.TrimSpace(s.DataDir) != "" {
			_ = os.Remove(filepath.Join(s.DataDir, backup.CoverFile))
		}
	}
	s.EnsureDashboardCoverPlayer()
	s.persistDashboardLayout()
	s.Toast("封面调整已保存")
}

// CancelDashboardCoverEditor 丢弃本次封面编辑草稿并完整恢复到进入编辑前的状态。
func (s *State) CancelDashboardCoverEditor() {
	d := &s.Dashboard
	if !d.CoverEditorOpen {
		return
	}
	backup := d.CoverBackup
	d.MenuOpen = false
	d.CoverDragActive = false
	d.HeaderPressOn = false
	d.HeaderResizing = false
	d.CoverEditorOpen = false

	if backup == nil {
		d.CoverDraftZoom = clampFloat64(d.Layout.CoverZoom, 1, 3)
		d.CoverDraftOffsetX = clampFloat64(d.Layout.CoverOffsetX, -1, 1)
		d.CoverDraftOffsetY = clampFloat64(d.Layout.CoverOffsetY, -1, 1)
		d.CoverDraftExtra = float64(DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))
		d.CoverDraftMonet = d.Layout.CoverMonet
		d.CoverDraftPlayback = NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback)
		return
	}

	currentFile := strings.TrimSpace(d.Layout.CoverFile)
	if !s.DisableIO && strings.TrimSpace(s.DataDir) != "" && currentFile != "" && currentFile != backup.CoverFile {
		_ = os.Remove(filepath.Join(s.DataDir, currentFile))
	}
	d.Layout.CoverFile = backup.CoverFile
	d.Layout.CoverKind = NormalizeDashboardCoverKind(backup.CoverKind)
	d.Layout.CoverPlayback = NormalizeDashboardCoverPlayback(backup.CoverPlayback)
	d.Layout.CoverZoom = clampFloat64(backup.CoverZoom, 1, 3)
	if d.Layout.CoverZoom < 1 {
		d.Layout.CoverZoom = 1
	}
	d.Layout.CoverOffsetX = clampFloat64(backup.CoverOffsetX, -1, 1)
	d.Layout.CoverOffsetY = clampFloat64(backup.CoverOffsetY, -1, 1)
	d.Layout.HeaderExtraHeight = DashboardHeaderExtraClamp(backup.HeaderExtraHeight)
	d.Layout.CoverMonet = backup.CoverMonet

	if !s.DisableIO && strings.TrimSpace(s.DataDir) != "" && backup.CoverFile != "" && backup.FileBytes != nil {
		target := filepath.Join(s.DataDir, backup.CoverFile)
		_ = os.MkdirAll(filepath.Dir(target), 0o700)
		_ = os.WriteFile(target, backup.FileBytes, 0o600)
	}

	s.ColorSource = backup.ColorSource
	s.SeedColor = backup.SeedColor
	s.ColorVariant = backup.ColorVariant
	s.ExtractedPalette = append([]ui.Color(nil), backup.ExtractedPalette...)
	s.persistColorPreferences()

	d.CoverBackup = nil
	s.closeDashboardCoverPlayer()
	d.CoverLoadedFile = ""
	d.CoverLoadedKind = ""
	d.CoverBitmap = nil
	d.CoverImage = nil
	d.CoverTransparent = false

	d.CoverDraftZoom = d.Layout.CoverZoom
	d.CoverDraftOffsetX = d.Layout.CoverOffsetX
	d.CoverDraftOffsetY = d.Layout.CoverOffsetY
	d.CoverDraftExtra = float64(DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))
	d.CoverDraftMonet = d.Layout.CoverMonet
	d.CoverDraftPlayback = NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback)
	s.EnsureDashboardCoverLoaded()
	s.persistDashboardLayout()
	s.Toast("已取消封面调整")
}

// SetDashboardCoverMonet 设置并持久化封面莫奈取色开关（菜单即时切换使用）。
func (s *State) SetDashboardCoverMonet(enabled bool) {
	d := &s.Dashboard
	d.Layout.CoverMonet = enabled
	d.CoverDraftMonet = enabled
	s.ApplyDashboardCoverMonet(enabled)
	s.persistDashboardLayout()
}

// ApplyDashboardCoverMonet 应用/关闭封面莫奈取色开关。
func (s *State) ApplyDashboardCoverMonet(enabled bool) {
	if enabled {
		if s.Dashboard.CoverImage != nil {
			palette := theme.ExtractMonetPaletteFromImage(s.Dashboard.CoverImage)
			if len(palette) > 0 {
				s.ExtractedPalette = palette
				s.SetSeedColor(palette[0])
				return
			}
		}
		path := s.DashboardCoverPath()
		if path == "" {
			s.Toast("请先选择封面")
			return
		}
		if palette, err := theme.ExtractMonetPaletteFromFile(path); err == nil && len(palette) > 0 {
			s.ExtractedPalette = palette
			s.SetSeedColor(palette[0])
			return
		}
		s.Toast("未能从封面文件提取莫奈色板")
		return
	}
	if s.ColorSource == theme.ColorSourceMonet {
		s.ResetBrandTheme()
	}
}

// RestoreDefaultDashboardCover 恢复默认风景封面并清除本地封面文件。
func (s *State) RestoreDefaultDashboardCover() {
	d := &s.Dashboard
	wasMonet := d.Layout.CoverMonet
	currentFile := strings.TrimSpace(d.Layout.CoverFile)
	if !s.DisableIO && strings.TrimSpace(s.DataDir) != "" {
		if currentFile != "" {
			_ = os.Remove(filepath.Join(s.DataDir, currentFile))
		}
		_ = os.Remove(filepath.Join(s.DataDir, DashboardCoverFile))
	}
	d.MenuOpen = false
	d.Layout.CoverFile = ""
	d.Layout.Appearance.Landscape = "auto"
	d.Layout.CoverKind = DashboardCoverKindStatic
	d.Layout.CoverPlayback = DashboardCoverPlaybackLoop
	d.Layout.CoverZoom = 1
	d.Layout.CoverOffsetX = 0
	d.Layout.CoverOffsetY = 0
	d.Layout.CoverMonet = false
	d.CoverBitmap = nil
	d.CoverImage = nil
	d.CoverTransparent = false
	d.CoverLoadedFile = ""
	d.CoverLoadedKind = ""
	d.CoverDraftZoom = 1
	d.CoverDraftOffsetX = 0
	d.CoverDraftOffsetY = 0
	d.CoverDraftMonet = false
	d.CoverDraftPlayback = DashboardCoverPlaybackLoop
	d.CoverEditorOpen = false
	d.CoverDragActive = false
	d.HeaderPressOn = false
	d.HeaderResizing = false
	d.CoverBackup = nil
	s.closeDashboardCoverPlayer()
	if currentFile != "" {
		s.persistDashboardLayout()
	}
	if wasMonet {
		s.ApplyDashboardCoverMonet(false)
	}
	s.Toast("已恢复默认封面")
}

// DashboardCoverHasMedia 判断当前封面是否具备可渲染的媒体（静态位图或动态播放器）。
func DashboardCoverHasMedia(d *DashboardState) bool {
	if strings.TrimSpace(d.Layout.CoverFile) == "" {
		return false
	}
	kind := NormalizeDashboardCoverKind(d.Layout.CoverKind)
	if kind == DashboardCoverKindStatic {
		return d.CoverBitmap != nil
	}
	return d.CoverPlayer != nil || d.CoverBitmap != nil
}
