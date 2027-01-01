package config

import (
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"math"
	"os"
	"path/filepath"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// desktopAIConfigFile 与桌面端 Rust 侧 ai.rs 的 CONFIG_FILE 保持一致。
// 文件位于教务数据目录（与 storage.json 同目录），由图形界面与本模块共享维护。
const desktopAIConfigFile = "ai-config.json"

// desktopStorageFile 是桌面端拥有的键值存储文件。
const desktopStorageFile = store.StorageFileName

// desktopAcademicBaseKey 与 Rust/server.rs 的 ACADEMIC_BASE_KEY、前端 base.js 的键一致。
const desktopAcademicBaseKey = model.KeyAcademicBase

// OverlayDesktopAI 用桌面端（图形界面）保存的 AI 配置覆盖 LLM 段。
//
// 目的：三端共享同一份 AI 配置——在设置页填一次接口地址、模型与 API Key，
// 终端界面不必再抄一遍。
//
// 规则：
//   - 桌面配置不存在 / 解析失败 / 未启用 → 保持终端自己的配置不变（返回 false）；
//   - 桌面配置已启用 → 整体替换 LLM 段，包括 enabled 与 consent：
//     用户已经对同一服务商确认过数据出网，终端再问一次只是重复劳动。
//
// 该函数**只读**：终端界面不写桌面的 ai-config.json（那是图形界面拥有的文件，
// 两个进程同时写会互相覆盖，桌面进程的内存镜像还会把终端写入直接盖掉）。
func OverlayDesktopAI(settings Config, dataDir string) (Config, bool) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return settings, false
	}
	bytes, err := os.ReadFile(filepath.Join(dir, desktopAIConfigFile))
	if err != nil {
		return settings, false
	}
	var desktop LLMSettings
	if err := json.Unmarshal(bytes, &desktop); err != nil {
		return settings, false
	}
	if !desktop.Enabled {
		return settings, false
	}
	// api_key_env 桌面端没有这个概念，保留终端既有的环境变量名
	if strings.TrimSpace(desktop.APIKeyEnv) == "" {
		desktop.APIKeyEnv = settings.LLM.APIKeyEnv
	}
	settings.LLM = desktop
	return settings.Normalized(), true
}

// OverlayDesktopAcademicBase 用桌面端（图形界面）保存的教务地址覆盖 academic 段。
//
// 目的：在图形端设置页改过一次地址后，终端不必再抄一遍。
//
// 规则（沿用 OverlayDesktopAI 的只读范式）：
//   - 终端自己配过地址 → 用终端的，不覆盖；
//   - 桌面 storage.json 缺失 / 解析失败 / 该键为空 → 保持不变；
//   - 地址非法 → 忽略（设置页保存时已校验，这里防手工改坏文件）。
//
// 该函数**只读**：终端不写 storage.json 的这个键，避免与图形界面的内存镜像互相覆盖。
func OverlayDesktopAcademicBase(settings Config, dataDir string) (Config, bool) {
	if strings.TrimSpace(settings.Academic.BaseURL) != "" {
		return settings, false
	}
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return settings, false
	}
	bytes, err := os.ReadFile(filepath.Join(dir, desktopStorageFile))
	if err != nil {
		return settings, false
	}
	var store map[string]string
	if err := json.Unmarshal(bytes, &store); err != nil {
		return settings, false
	}
	raw := strings.TrimSpace(store[desktopAcademicBaseKey])
	if raw == "" {
		return settings, false
	}
	normalized, err := campus.NormalizeBase(raw)
	if err != nil {
		return settings, false
	}
	settings.Academic.BaseURL = normalized
	return settings.Normalized(), true
}

const (
	desktopDefaultAIBaseURL = "https://api.deepseek.com/v1"
	desktopDefaultAIModel   = "deepseek-flash"
)

// DesktopAIFile 表示桌面端共享的 `{dataDir}/ai-config.json` 持久化结构（不含 api_key_env）。
//
// AutoFillCaptcha / SilentLogin 是登录辅助开关。验证码识别已改为本机内嵌模型，
// 这两项在语义上不再属于 AI 配置，但为兼容用户磁盘上已有的文件仍放在这里。
// AutoFillCaptcha 用指针区分"没写"（→ 默认开）与"显式写了 false"。
type DesktopAIFile struct {
	Enabled         bool     `json:"enabled"`
	Consent         bool     `json:"consent"`
	BaseURL         string   `json:"base_url"`
	Model           string   `json:"model"`
	APIKey          string   `json:"api_key"`
	Temperature     float64  `json:"temperature"`
	MaxToolRounds   int      `json:"max_tool_rounds"`
	TimeoutSeconds  int      `json:"timeout_seconds"`
	SendProfile     bool     `json:"send_profile"`
	AutoFillCaptcha *bool    `json:"auto_fill_captcha,omitempty"`
	SilentLogin     bool     `json:"silent_login"`
}

// DesktopAIPatch 表示对桌面端 AI 配置的局部更新载荷；未传入字段保持原值。
type DesktopAIPatch struct {
	Enabled         *bool    `json:"enabled,omitempty"`
	Consent         *bool    `json:"consent,omitempty"`
	BaseURL         *string  `json:"base_url,omitempty"`
	Model           *string  `json:"model,omitempty"`
	APIKey          *string  `json:"api_key,omitempty"`
	Temperature     *float64 `json:"temperature,omitempty"`
	MaxToolRounds   *int     `json:"max_tool_rounds,omitempty"`
	TimeoutSeconds  *int     `json:"timeout_seconds,omitempty"`
	SendProfile     *bool    `json:"send_profile,omitempty"`
	AutoFillCaptcha *bool    `json:"auto_fill_captcha,omitempty"`
	SilentLogin     *bool    `json:"silent_login,omitempty"`
	ClearKey        *bool    `json:"clear_key,omitempty"`
}

// DesktopAIView 是脱敏后的桌面 AI 配置视图（绝不含明文 API Key）。
type DesktopAIView struct {
	Enabled         bool    `json:"enabled"`
	Consent         bool    `json:"consent"`
	BaseURL         string  `json:"base_url"`
	Model           string  `json:"model"`
	Temperature     float64 `json:"temperature"`
	MaxToolRounds   int     `json:"max_tool_rounds"`
	TimeoutSeconds  int     `json:"timeout_seconds"`
	SendProfile     bool    `json:"send_profile"`
	AutoFillCaptcha bool    `json:"auto_fill_captcha"`
	SilentLogin     bool    `json:"silent_login"`
	HasKey          bool    `json:"has_key"`
	APIKeyMasked    string  `json:"api_key_masked"`
	Path            string  `json:"path"`
}

// DesktopAcademicBaseState 描述当前生效的桌面自定义教务地址状态。
type DesktopAcademicBaseState struct {
	Custom    string `json:"custom"`
	Effective string `json:"effective"`
	Default   string `json:"default"`
	IsCustom  bool   `json:"is_custom"`
	Mode      string `json:"mode"`
}

// DefaultDesktopAI 返回桌面 AI 配置的默认值（与 ai.rs AiConfig::default 一致）。
func DefaultDesktopAI() DesktopAIFile {
	return DesktopAIFile{
		BaseURL:        desktopDefaultAIBaseURL,
		Model:          desktopDefaultAIModel,
		Temperature:    0.3,
		MaxToolRounds:  8,
		TimeoutSeconds: 120,
	}
}

// Normalized 对桌面 AI 配置执行边界夹紧与 DeepSeek 模型归一化。
func (d DesktopAIFile) Normalized() DesktopAIFile {
	d.BaseURL = strings.TrimSpace(d.BaseURL)
	if d.BaseURL == "" {
		d.BaseURL = desktopDefaultAIBaseURL
	}
	d.Model = strings.TrimSpace(d.Model)
	if d.Model == "" {
		d.Model = desktopDefaultAIModel
	} else if strings.Contains(strings.ToLower(d.BaseURL), "api.deepseek.com") && strings.EqualFold(d.Model, "deepseek-chat") {
		d.Model = desktopDefaultAIModel
	}
	if math.IsNaN(d.Temperature) || d.Temperature < 0 || d.Temperature > 2.0 {
		d.Temperature = 0.3
	}
	if d.MaxToolRounds < 1 || d.MaxToolRounds > 32 {
		d.MaxToolRounds = 8
	}
	if d.TimeoutSeconds < 5 || d.TimeoutSeconds > 600 {
		d.TimeoutSeconds = 120
	}
	return d
}

// HasKey 返回是否配置了非空 API Key。
func (d DesktopAIFile) HasKey() bool {
	return strings.TrimSpace(d.APIKey) != ""
}

// Assist 返回桌面端的登录辅助开关。AutoFillCaptcha 为 nil 表示旧文件没写这项，按默认（开）处理。
func (d DesktopAIFile) Assist() LoginAssist {
	a := DefaultLoginAssist()
	if d.AutoFillCaptcha != nil {
		a.AutoFillCaptcha = *d.AutoFillCaptcha
	}
	a.SilentLogin = d.SilentLogin
	return a
}

// RedactDesktopAI 返回不包含明文 API Key 的脱敏配置视图。
func RedactDesktopAI(cfg DesktopAIFile, configPath string) DesktopAIView {
	norm := cfg.Normalized()
	hasKey := norm.HasKey()
	masked := "未设置"
	if hasKey {
		masked = "已设置（已隐藏）"
	}
	assist := norm.Assist()
	return DesktopAIView{
		Enabled:         norm.Enabled,
		Consent:         norm.Consent,
		BaseURL:         norm.BaseURL,
		Model:           norm.Model,
		Temperature:     norm.Temperature,
		MaxToolRounds:   norm.MaxToolRounds,
		TimeoutSeconds:  norm.TimeoutSeconds,
		SendProfile:     norm.SendProfile,
		AutoFillCaptcha: assist.AutoFillCaptcha,
		SilentLogin:     assist.SilentLogin,
		HasKey:          hasKey,
		APIKeyMasked:    masked,
		Path:            configPath,
	}
}

// ReadDesktopAI 读取 `{dataDir}/ai-config.json`；缺失时返回默认值，文件损坏时报错且绝不覆盖。
func ReadDesktopAI(dataDir string) (DesktopAIFile, error) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return DefaultDesktopAI(), errors.New("未指定数据目录")
	}
	path := filepath.Join(dir, desktopAIConfigFile)
	raw, err := os.ReadFile(path)
	if err != nil {
		if errors.Is(err, fs.ErrNotExist) {
			return DefaultDesktopAI(), nil
		}
		return DefaultDesktopAI(), fmt.Errorf("读取 AI 配置文件失败：%w", err)
	}
	text := strings.TrimSpace(strings.TrimPrefix(string(raw), "\ufeff"))
	if text == "" {
		return DefaultDesktopAI(), nil
	}
	cfg := DefaultDesktopAI()
	if err := json.Unmarshal([]byte(text), &cfg); err != nil {
		return DesktopAIFile{}, fmt.Errorf("AI 配置文件损坏（%w）：为保留已有密钥，未覆盖原文件", err)
	}
	return cfg.Normalized(), nil
}

// WriteDesktopAI 将桌面 AI 配置原子写入 `{dataDir}/ai-config.json`（权限 0600）。
func WriteDesktopAI(dataDir string, cfg DesktopAIFile) error {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return errors.New("未指定数据目录")
	}
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return fmt.Errorf("创建数据目录失败：%w", err)
	}
	norm := cfg.Normalized()
	encoded, err := json.MarshalIndent(norm, "", "  ")
	if err != nil {
		return fmt.Errorf("序列化 AI 配置失败：%w", err)
	}
	encoded = append(encoded, '\n')
	path := filepath.Join(dir, desktopAIConfigFile)
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, encoded, 0o600); err != nil {
		return fmt.Errorf("写入 AI 配置失败：%w", err)
	}
	if err := os.Rename(tmp, path); err != nil {
		_ = os.Remove(tmp)
		return fmt.Errorf("替换 AI 配置文件失败：%w", err)
	}
	return nil
}

// ApplyDesktopAIPatch 对 `{dataDir}/ai-config.json` 执行局部更新并原子落盘；若原文件损坏则拒写。
//
// `api_key` 遵循三态规则：`clear_key=true` 清除；非空串覆写；空串/缺省保留原值。
func ApplyDesktopAIPatch(dataDir string, patch DesktopAIPatch) (DesktopAIFile, error) {
	cfg, err := ReadDesktopAI(dataDir)
	if err != nil {
		return DesktopAIFile{}, err
	}
	if patch.Enabled != nil {
		cfg.Enabled = *patch.Enabled
	}
	if patch.Consent != nil {
		cfg.Consent = *patch.Consent
	}
	if patch.BaseURL != nil {
		cfg.BaseURL = strings.TrimSpace(*patch.BaseURL)
	}
	if patch.Model != nil {
		cfg.Model = strings.TrimSpace(*patch.Model)
	}
	if patch.Temperature != nil {
		cfg.Temperature = *patch.Temperature
	}
	if patch.MaxToolRounds != nil {
		cfg.MaxToolRounds = *patch.MaxToolRounds
	}
	if patch.TimeoutSeconds != nil {
		cfg.TimeoutSeconds = *patch.TimeoutSeconds
	}
	if patch.SendProfile != nil {
		cfg.SendProfile = *patch.SendProfile
	}
	if patch.AutoFillCaptcha != nil {
		cfg.AutoFillCaptcha = patch.AutoFillCaptcha
	}
	if patch.SilentLogin != nil {
		cfg.SilentLogin = *patch.SilentLogin
	}
	if patch.ClearKey != nil && *patch.ClearKey {
		cfg.APIKey = ""
	} else if patch.APIKey != nil {
		if trimmed := strings.TrimSpace(*patch.APIKey); trimmed != "" {
			cfg.APIKey = trimmed
		}
	}
	cfg = cfg.Normalized()
	if err := WriteDesktopAI(dataDir, cfg); err != nil {
		return DesktopAIFile{}, err
	}
	return cfg, nil
}

// ReadDesktopAcademicBase 从 `storage.json` 读取当前桌面自定义教务地址状态。
func ReadDesktopAcademicBase(dataDir string) (DesktopAcademicBaseState, error) {
	dir := strings.TrimSpace(dataDir)
	state := DesktopAcademicBaseState{
		Effective: campus.OfficialBaseURL,
		Default:   campus.OfficialBaseURL,
		Mode:      ConnectionModeDirect,
	}
	if dir == "" {
		return state, errors.New("未指定数据目录")
	}
	raw, ok, err := store.NewWriter(dir).ReadKey(model.KeyAcademicBase)
	if err != nil {
		return state, err
	}
	if !ok || strings.TrimSpace(raw) == "" {
		return state, nil
	}
	norm, err := campus.NormalizeBase(raw)
	if err != nil || norm == campus.OfficialBaseURL {
		return state, nil
	}
	state.Custom = norm
	state.Effective = norm
	state.IsCustom = true
	state.Mode = AcademicConnectionMode(norm)
	return state, nil
}

// WriteDesktopAcademicBase 校验并写入自定义教务地址到 `storage.json`；为空或等于官方地址时改为删键重置。
func WriteDesktopAcademicBase(dataDir, raw string) (DesktopAcademicBaseState, store.WriteReport, error) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return DesktopAcademicBaseState{}, store.WriteReport{}, errors.New("未指定数据目录")
	}
	if strings.TrimSpace(raw) == "" {
		return ResetDesktopAcademicBase(dir)
	}
	norm, err := campus.NormalizeBase(raw)
	if err != nil {
		return DesktopAcademicBaseState{}, store.WriteReport{}, err
	}
	if norm == campus.OfficialBaseURL {
		return ResetDesktopAcademicBase(dir)
	}
	report, err := store.NewWriter(dir).Apply(store.Patch{
		Set: map[string]string{model.KeyAcademicBase: norm},
	})
	if err != nil {
		return DesktopAcademicBaseState{}, report, err
	}
	return DesktopAcademicBaseState{
		Custom:    norm,
		Effective: norm,
		Default:   campus.OfficialBaseURL,
		IsCustom:  true,
		Mode:      AcademicConnectionMode(norm),
	}, report, nil
}

// ResetDesktopAcademicBase 删除 `storage.json` 中的自定义教务地址键，恢复官方默认。
func ResetDesktopAcademicBase(dataDir string) (DesktopAcademicBaseState, store.WriteReport, error) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return DesktopAcademicBaseState{}, store.WriteReport{}, errors.New("未指定数据目录")
	}
	report, err := store.NewWriter(dir).Apply(store.Patch{
		Delete: []string{model.KeyAcademicBase},
	})
	return DesktopAcademicBaseState{
		Effective: campus.OfficialBaseURL,
		Default:   campus.OfficialBaseURL,
		Mode:      ConnectionModeDirect,
	}, report, err
}

// ReadDesktopTheme 读取 `storage.json` 中的共享主题偏好（返回 `light` / `dark` / `system`）。
func ReadDesktopTheme(dataDir string) (string, error) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return "system", errors.New("未指定数据目录")
	}
	raw, ok, err := store.NewWriter(dir).ReadKey(model.KeyTheme)
	if err != nil {
		return "system", err
	}
	if !ok {
		return "system", nil
	}
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "light", "dark":
		return strings.ToLower(strings.TrimSpace(raw)), nil
	default:
		return "system", nil
	}
}

// WriteDesktopTheme 写入共享主题偏好到 `storage.json`；传入 `system` / `auto` / 空串时删除该键。
func WriteDesktopTheme(dataDir, theme string) (string, store.WriteReport, error) {
	dir := strings.TrimSpace(dataDir)
	if dir == "" {
		return "system", store.WriteReport{}, errors.New("未指定数据目录")
	}
	norm := strings.ToLower(strings.TrimSpace(theme))
	switch norm {
	case "light", "dark":
		report, err := store.NewWriter(dir).Apply(store.Patch{
			Set: map[string]string{model.KeyTheme: norm},
		})
		return norm, report, err
	case "", "system", "auto":
		report, err := store.NewWriter(dir).Apply(store.Patch{
			Delete: []string{model.KeyTheme},
		})
		return "system", report, err
	default:
		return "", store.WriteReport{}, fmt.Errorf("不支持的主题模式：%q", theme)
	}
}
