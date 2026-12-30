package app

import (
	"bytes"
	"errors"
	"image"
	"image/gif"
	_ "image/jpeg"
	"image/png"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	"golang.org/x/image/draw"
	_ "golang.org/x/image/webp"
)

const DefaultAssistantName = "BetterHRBUST"

// Appearance is stored locally alongside the dashboard layout. The presence
// of Font distinguishes a saved square corner (0) from a legacy layout.
type Appearance struct {
	Font              float64 `json:"font"`
	Radius            float64 `json:"radius"`
	PowerSaving       bool    `json:"power_saving,omitempty"`
	ReduceMotion      bool    `json:"reduce_motion,omitempty"`
	InterfacePalette  string  `json:"interface_palette,omitempty"` // Empty: preserve the existing brand, system or Monet configuration.
	Landscape         string  `json:"landscape,omitempty"`
	LandscapeMonet    bool    `json:"landscape_monet,omitempty"`
	AssistantName     string  `json:"assistant_name,omitempty"`
	AvatarTransparent bool    `json:"avatar_transparent,omitempty"`
	AvatarBorder      *bool   `json:"avatar_border,omitempty"`
	AvatarAnimated    bool    `json:"avatar_animated,omitempty"`
}

// Landscapes 按展示顺序排列：「自定义封面」排在第一位，其后为自动与预设风景。
var Landscapes = []struct{ ID, Label, Seed string }{
	{"custom", "自定义封面", ""},
	{"auto", "自动", ""},
	{"coast", "海滨", "#058daa"},
	{"mountain", "群山", "#5474ae"},
	{"forest", "森林", "#27856a"},
	{"city", "城市", "#9c5973"},
	{"stars", "星空", "#6956c5"},
	{"aurora", "北境极光", "#218a82"},
	{"meadow", "金色原野", "#a97936"},
}

func (a Appearance) Seed() string {
	for _, l := range Landscapes {
		if l.ID == a.Landscape {
			return l.Seed
		}
	}
	return ""
}
func (a Appearance) normalized(hasCover bool) Appearance {
	if a.Font == 0 {
		a.Font, a.Radius = 1, 1
	}
	if a.Font < .75 || a.Font > 1.5 {
		a.Font = 1
	}
	if a.Radius < 0 || a.Radius > 2 {
		a.Radius = 1
	}
	if a.Landscape == "" && hasCover {
		a.Landscape = "custom"
	}
	if a.Seed() == "" && !(a.Landscape == "custom" && hasCover) {
		a.Landscape = "auto"
	}
	if _, ok := theme.InterfacePaletteByID(a.InterfacePalette); !ok {
		a.InterfacePalette = ""
	}
	a.AssistantName = strings.TrimSpace(a.AssistantName)
	return a
}
func (s *State) UsingCover() bool {
	d := &s.Dashboard
	return d.CoverEditorOpen || (d.Layout.CoverFile != "" && (d.Layout.Appearance.Landscape == "custom" || d.Layout.Appearance.Landscape == ""))
}

func (s *State) SaveAppearance() {
	a := &s.Dashboard.Layout.Appearance
	*a = a.normalized(s.Dashboard.Layout.CoverFile != "")
	s.ReduceMotion = s.forceReduceMotion || a.ReduceMotion || a.PowerSaving
	if !s.UsingCover() {
		s.closeDashboardCoverPlayer()
	}
	s.persistDashboardLayout()
	s.syncThemeAndInvalidate()
}

func (s *State) ChooseLandscape(id string) {
	if id == "custom" && s.Dashboard.Layout.CoverFile == "" {
		s.PickDashboardCover()
		return
	}
	s.Dashboard.Layout.Appearance.Landscape = id
	s.SaveAppearance()
}

func (s *State) ResetAppearance() {
	a := &s.Dashboard.Layout.Appearance
	*a = Appearance{Font: 1, Radius: 1, Landscape: "auto", ReduceMotion: a.ReduceMotion}
	s.AvatarDraft = nil
	s.SaveAvatar(nil)
	s.SaveAppearance()
}

// AssistantName 返回当前 AI 助手显示名称，留空时回退默认名称。
func (s *State) AssistantName() string {
	name := strings.TrimSpace(s.Dashboard.Layout.Appearance.AssistantName)
	if name == "" {
		return DefaultAssistantName
	}
	return name
}

// SetAssistantName 保存自定义 AI 助手名称（最多 24 个字符，留空恢复默认）。
func (s *State) SetAssistantName(raw string) {
	runes := []rune(strings.TrimSpace(raw))
	if len(runes) > 24 {
		runes = runes[:24]
	}
	name := string(runes)
	if name == DefaultAssistantName {
		name = ""
	}
	s.Dashboard.Layout.Appearance.AssistantName = name
	s.SaveAppearance()
}

// HasCustomAvatar 返回用户是否设置了自定义头像。
func (s *State) HasCustomAvatar() bool {
	return s.avatar != nil || len(s.avatarFrames) > 0
}

// AssistantShowBorder 返回头像是否应渲染正圆形边框（不透明图强制为 true，透明图默认 false）。
func (s *State) AssistantShowBorder() bool {
	if !s.HasCustomAvatar() {
		return false
	}
	a := s.Dashboard.Layout.Appearance
	if !a.AvatarTransparent {
		return true
	}
	if a.AvatarBorder != nil {
		return *a.AvatarBorder
	}
	return false
}

// ReplayAssistantAvatar 重新播放动图头像（播完后自动停在最后一帧）。
func (s *State) ReplayAssistantAvatar(now time.Time) {
	s.avatarPlayStart = now
	s.avatarPlayDone = false
}

// AssistantAvatarBitmap 返回当前帧头像位图；若动图仍在播放中则返回 needsFrame=true。
func (s *State) AssistantAvatarBitmap(now time.Time) (*ui.Bitmap, bool) {
	if len(s.avatarFrames) > 1 && !s.ReduceMotion {
		if s.avatarPlayDone {
			return s.avatarFrames[len(s.avatarFrames)-1], false
		}
		if s.avatarPlayStart.IsZero() {
			s.avatarPlayStart = now
		}
		elapsed := now.Sub(s.avatarPlayStart)
		if elapsed < 0 {
			elapsed = 0
		}
		var acc time.Duration
		for i, d := range s.avatarDelays {
			if d <= 0 {
				d = 80 * time.Millisecond
			}
			acc += d
			if elapsed < acc {
				return s.avatarFrames[i], true
			}
		}
		s.avatarPlayDone = true
		return s.avatarFrames[len(s.avatarFrames)-1], false
	}
	return s.AssistantImage(), false
}

const avatarLimit = 5 << 20
const avatarGifLimit = 15 << 20

type AvatarCrop struct {
	Source      image.Image
	Matted      image.Image
	Strength    MattingStrength
	X, Y, Zoom  float64
	Transparent bool
	Border      bool
	Animated    bool
	GifFrames   []image.Image
	GifDelays   []time.Duration
	GifRaw      []byte
	preview     *ui.Bitmap
	last        image.Rectangle
	lastMatted  bool
}

func readAvatar(path string) (image.Image, error) {
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	data, err := io.ReadAll(io.LimitReader(f, avatarLimit+1))
	if err != nil {
		return nil, err
	}
	cfg, format, err := image.DecodeConfig(bytes.NewReader(data))
	if len(data) > avatarLimit || err != nil || (format != "png" && format != "jpeg" && format != "webp") || cfg.Width < 1 || cfg.Height < 1 || int64(cfg.Width)*int64(cfg.Height) > 32000000 {
		return nil, errors.New("仅支持 5 MB 以内的 PNG、JPEG 或 WebP 图片，最多 3200 万像素")
	}
	img, _, err := image.Decode(bytes.NewReader(data))
	return img, err
}

func readAvatarMedia(path string) (*AvatarCrop, error) {
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	data, err := io.ReadAll(io.LimitReader(f, avatarGifLimit+1))
	if err != nil {
		return nil, err
	}
	if len(data) > avatarGifLimit {
		return nil, errors.New("文件不能超过 15 MB")
	}
	cfg, format, err := image.DecodeConfig(bytes.NewReader(data))
	if err != nil || cfg.Width < 1 || cfg.Height < 1 || int64(cfg.Width)*int64(cfg.Height) > 32000000 {
		return nil, errors.New("仅支持 PNG、JPEG、WebP 或 GIF 图片")
	}
	if format == "gif" {
		g, err := gif.DecodeAll(bytes.NewReader(data))
		if err != nil || len(g.Image) == 0 {
			return nil, errors.New("无法解析动图")
		}
		frames, delays := composeGIFFrames(g)
		if len(frames) > 1 {
			transparent := HasTransparentPixels(frames[0])
			return &AvatarCrop{
				Source:      frames[0],
				X:           0.5,
				Y:           0.5,
				Zoom:        1,
				Strength:    MattingBalanced,
				Transparent: transparent,
				Border:      !transparent,
				Animated:    true,
				GifFrames:   frames,
				GifDelays:   delays,
				GifRaw:      data,
			}, nil
		}
		transparent := HasTransparentPixels(frames[0])
		return &AvatarCrop{
			Source:      frames[0],
			X:           0.5,
			Y:           0.5,
			Zoom:        1,
			Strength:    MattingBalanced,
			Transparent: transparent,
			Border:      !transparent,
		}, nil
	}
	if len(data) > avatarLimit || (format != "png" && format != "jpeg" && format != "webp") {
		return nil, errors.New("仅支持 5 MB 以内的 PNG、JPEG、WebP 或 15 MB 以内的 GIF")
	}
	img, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	transparent := HasTransparentPixels(img)
	return &AvatarCrop{
		Source:      img,
		X:           0.5,
		Y:           0.5,
		Zoom:        1,
		Strength:    MattingBalanced,
		Transparent: transparent,
		Border:      !transparent,
	}, nil
}

func composeGIFFrames(g *gif.GIF) ([]image.Image, []time.Duration) {
	w, h := g.Config.Width, g.Config.Height
	if w <= 0 || h <= 0 {
		b := g.Image[0].Bounds()
		w, h = b.Dx(), b.Dy()
	}
	canvas := image.NewNRGBA(image.Rect(0, 0, w, h))
	frames := make([]image.Image, 0, len(g.Image))
	delays := make([]time.Duration, 0, len(g.Image))
	for i, src := range g.Image {
		var prev *image.NRGBA
		disposal := byte(0)
		if i < len(g.Disposal) {
			disposal = g.Disposal[i]
		}
		if disposal == gif.DisposalPrevious {
			prev = image.NewNRGBA(canvas.Bounds())
			copy(prev.Pix, canvas.Pix)
		}
		draw.Draw(canvas, src.Bounds(), src, src.Bounds().Min, draw.Over)
		snap := image.NewNRGBA(canvas.Bounds())
		copy(snap.Pix, canvas.Pix)
		frames = append(frames, snap)

		d := 80 * time.Millisecond
		if i < len(g.Delay) && g.Delay[i] > 0 {
			d = time.Duration(g.Delay[i]) * 10 * time.Millisecond
		}
		delays = append(delays, d)

		switch disposal {
		case gif.DisposalBackground:
			draw.Draw(canvas, src.Bounds(), image.Transparent, image.Point{}, draw.Src)
		case gif.DisposalPrevious:
			if prev != nil {
				copy(canvas.Pix, prev.Pix)
			}
		}
	}
	return frames, delays
}

func (a *AvatarCrop) currentSource() image.Image {
	if a.Matted != nil {
		return a.Matted
	}
	return a.Source
}

func (a *AvatarCrop) EffectiveTransparent() bool {
	if a.Matted != nil {
		return true
	}
	return a.Transparent
}

func (a *AvatarCrop) EffectiveBorder() bool {
	if !a.EffectiveTransparent() {
		return true
	}
	return a.Border
}

func (a *AvatarCrop) rect() image.Rectangle {
	src := a.currentSource()
	b := src.Bounds()
	size := max(1, int(float64(min(b.Dx(), b.Dy()))/max(1, a.Zoom)+.5))
	x := b.Min.X + int(float64(b.Dx()-size)*a.X+.5)
	y := b.Min.Y + int(float64(b.Dy()-size)*a.Y+.5)
	return image.Rect(x, y, x+size, y+size)
}

func (a *AvatarCrop) Image() image.Image {
	return a.cropImage(a.currentSource(), 256)
}

func (a *AvatarCrop) cropImage(src image.Image, edge int) image.Image {
	img := image.NewNRGBA(image.Rect(0, 0, edge, edge))
	draw.BiLinear.Scale(img, img.Bounds(), src, a.rect(), draw.Src, nil)
	return img
}

func (a *AvatarCrop) Preview() *ui.Bitmap {
	matted := a.Matted != nil
	if a.preview == nil || a.last != a.rect() || a.lastMatted != matted {
		a.preview = ui.NewBitmap(a.Image())
		a.last = a.rect()
		a.lastMatted = matted
	}
	return a.preview
}

func (a *AvatarCrop) InvalidatePreview() {
	a.preview = nil
}

// OpenExistingAvatarForEdit 将当前已保存的自定义头像载入编辑草稿（便于抠图或切换边框）。
func (s *State) OpenExistingAvatarForEdit() {
	if s.AvatarDraft != nil || !s.HasCustomAvatar() || s.avatarRaw == nil {
		return
	}
	a := s.Dashboard.Layout.Appearance
	transparent := a.AvatarTransparent || HasTransparentPixels(s.avatarRaw)
	border := !transparent
	if transparent && a.AvatarBorder != nil {
		border = *a.AvatarBorder
	}
	s.AvatarDraft = &AvatarCrop{
		Source:      s.avatarRaw,
		X:           0.5,
		Y:           0.5,
		Zoom:        1,
		Strength:    MattingBalanced,
		Transparent: transparent,
		Border:      border,
		Animated:    a.AvatarAnimated && len(s.avatarFrames) > 1,
	}
}

// RunAvatarMatting 在后台协程对当前草稿头像执行本地离线抠图。
func (s *State) RunAvatarMatting(strength MattingStrength) {
	draft := s.AvatarDraft
	if draft == nil || draft.Source == nil || draft.Animated || s.AI.AvatarMattingBusy {
		return
	}
	s.AI.AvatarMattingBusy = true
	draft.Strength = strength
	src := draft.Source
	run := s.runAsync
	if run == nil {
		run = func(work func()) { go work() }
	}
	run(func() {
		res, alreadyTransparent := RemoveAvatarBackground(src, strength)
		s.Dispatch(func() {
			s.AI.AvatarMattingBusy = false
			if s.AvatarDraft != draft {
				return
			}
			if alreadyTransparent {
				s.Toast("已有透明背景")
				return
			}
			draft.Matted = res
			draft.Border = false
			draft.InvalidatePreview()
		})
	})
}

func (s *State) PickAvatar() {
	if s.OpenFile == nil {
		s.Toast("无法打开文件选择器")
		return
	}
	run := s.runAsync
	if run == nil {
		run = func(work func()) { go work() }
	}
	run(func() {
		paths, err := s.OpenFile(mygo.OpenDialogOptions{
			Title: "选择头像图片或动图",
			Filters: []mygo.FileFilter{
				{Name: "图片与动图", Extensions: []string{"png", "jpg", "jpeg", "webp", "gif"}},
			},
		})
		if err != nil {
			s.Dispatch(func() { s.Toast("选择图片失败") })
			return
		}
		if len(paths) == 0 || paths[0] == "" {
			return
		}
		draft, err := readAvatarMedia(paths[0])
		s.Dispatch(func() {
			if err != nil {
				s.Toast("图标无效：" + err.Error())
				return
			}
			s.AvatarDraft = draft
		})
	})
}

func (s *State) AssistantImage() *ui.Bitmap {
	if s.avatar != nil {
		return s.avatar
	}
	return assets.AICopilotBitmap()
}

func (s *State) avatarPath() string    { return filepath.Join(s.DataDir, "assistant-avatar.png") }
func (s *State) avatarGifPath() string { return filepath.Join(s.DataDir, "assistant-avatar.gif") }

func (s *State) loadAvatar() {
	if s.DisableIO || s.DataDir == "" {
		return
	}
	a := &s.Dashboard.Layout.Appearance
	if a.AvatarAnimated {
		if data, err := os.ReadFile(s.avatarGifPath()); err == nil {
			if g, err := gif.DecodeAll(bytes.NewReader(data)); err == nil && len(g.Image) > 0 {
				frames, delays := composeGIFFrames(g)
				bmps := make([]*ui.Bitmap, len(frames))
				for i, fr := range frames {
					bmps[i] = ui.NewBitmap(fr)
				}
				s.avatarRaw = frames[0]
				s.avatar = bmps[0]
				s.avatarFrames = bmps
				s.avatarDelays = delays
				s.avatarPlayStart = time.Time{}
				s.avatarPlayDone = false
				return
			}
		}
	}
	img, err := readAvatar(s.avatarPath())
	if err == nil {
		s.avatarRaw = img
		s.avatar = ui.NewBitmap(img)
		s.avatarFrames = nil
		s.avatarDelays = nil
		if HasTransparentPixels(img) && !a.AvatarTransparent {
			a.AvatarTransparent = true
		}
	} else if !os.IsNotExist(err) {
		s.Toast("助手图标已损坏，已显示默认图标")
	}
}

// SaveAvatarDraft 保存编辑草稿（支持静态 PNG 与动图 GIF、透明检测与边框偏好）。
func (s *State) SaveAvatarDraft(crop *AvatarCrop) {
	if crop == nil {
		s.SaveAvatar(nil)
		return
	}
	transparent := crop.EffectiveTransparent()
	border := crop.EffectiveBorder()
	borderCopy := border
	if crop.Animated && len(crop.GifFrames) > 1 {
		bmps := make([]*ui.Bitmap, len(crop.GifFrames))
		for i, fr := range crop.GifFrames {
			bmps[i] = ui.NewBitmap(crop.cropImage(fr, 256))
		}
		if !s.DisableIO && s.DataDir != "" && len(crop.GifRaw) > 0 {
			if err := os.MkdirAll(s.DataDir, 0700); err == nil {
				_ = os.WriteFile(s.avatarGifPath(), crop.GifRaw, 0600)
				_ = os.Remove(s.avatarPath())
			}
		}
		s.avatarRaw = crop.GifFrames[0]
		s.avatar = bmps[0]
		s.avatarFrames = bmps
		s.avatarDelays = crop.GifDelays
		s.avatarPlayStart = time.Time{}
		s.avatarPlayDone = false
		s.Dashboard.Layout.Appearance.AvatarTransparent = transparent
		s.Dashboard.Layout.Appearance.AvatarBorder = &borderCopy
		s.Dashboard.Layout.Appearance.AvatarAnimated = true
		s.AvatarDraft = nil
		s.SaveAppearance()
		return
	}
	img := crop.Image()
	s.SaveAvatarWithMeta(img, transparent, border)
}

func (s *State) SaveAvatar(img image.Image) {
	if img == nil {
		s.SaveAvatarWithMeta(nil, false, false)
		return
	}
	transparent := HasTransparentPixels(img)
	s.SaveAvatarWithMeta(img, transparent, !transparent)
}

func (s *State) SaveAvatarWithMeta(img image.Image, transparent, border bool) {
	if !s.DisableIO && s.DataDir != "" {
		path := s.avatarPath()
		_ = os.Remove(s.avatarGifPath())
		if img == nil {
			if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
				s.Toast("未能移除图标")
				return
			}
		} else {
			if err := os.MkdirAll(s.DataDir, 0700); err != nil {
				s.Toast("无法保存图标")
				return
			}
			file, err := os.CreateTemp(s.DataDir, "avatar-*.tmp")
			if err != nil {
				s.Toast("无法保存图标")
				return
			}
			defer os.Remove(file.Name())
			err = png.Encode(file, img)
			if closeErr := file.Close(); err != nil || closeErr != nil || os.Rename(file.Name(), path) != nil {
				s.Toast("无法保存图标")
				return
			}
		}
	}
	s.avatar = nil
	s.avatarRaw = img
	s.avatarFrames = nil
	s.avatarDelays = nil
	s.avatarPlayStart = time.Time{}
	s.avatarPlayDone = false
	a := &s.Dashboard.Layout.Appearance
	a.AvatarAnimated = false
	if img != nil {
		s.avatar = ui.NewBitmap(img)
		a.AvatarTransparent = transparent
		effBorder := !transparent || border
		a.AvatarBorder = &effBorder
	} else {
		a.AvatarTransparent = false
		a.AvatarBorder = nil
	}
	s.AvatarDraft = nil
	s.SaveAppearance()
}
