package screens

import (
	"testing"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

func f2Key() tea.KeyPressMsg {
	return tea.KeyPressMsg(tea.Key{Code: tea.KeyF2})
}

func escKey() tea.KeyPressMsg {
	return tea.KeyPressMsg(tea.Key{Code: tea.KeyEscape})
}

func TestSyncATrustToggleWithF2AndEscDoesNotOverwriteConfig(t *testing.T) {
	deps := renderSyncDepsWithService(t, theme.TierUnicode)
	deps.Config.Academic.BaseURL = "https://proxy.example.edu.cn/academic/"
	deps.Config.Academic.BaseURLOverride = "https://override.example.edu.cn/academic/"

	screen := NewSync(deps).(*Sync)
	screen.SetSize(120, 40)

	// f2 进入 aTrust 面板：不应发出 ApplyConfigMsg 覆盖自定义地址或 --base-url
	_, cmd := screen.Update(f2Key())
	if !screen.atrustMode {
		t.Fatal("f2 应进入 aTrust 面板")
	}
	if cmd != nil {
		if msg := cmd(); msg != nil {
			if _, ok := msg.(ui.ApplyConfigMsg); ok {
				t.Fatalf("切换 aTrust 面板不应立即发出 ApplyConfigMsg 覆盖配置：%#v", msg)
			}
		}
	}

	// 输入密码，随后通过 HandleEsc（外壳全局 esc 钩子）退出，密码应被清空
	screen.atrustFocus = 1
	screen.Update(keyPressMsg("s"))
	screen.Update(keyPressMsg("e"))
	if screen.atrustFields[1].value != "se" {
		t.Fatalf("期望输入密码 'se'，实际 %q", screen.atrustFields[1].value)
	}

	handled, _ := screen.HandleEsc()
	if !handled {
		t.Fatal("atrustMode 下 HandleEsc 应消费 esc")
	}
	if screen.atrustMode {
		t.Fatal("esc 应退出 aTrust 面板回到教务登录表单")
	}
	if screen.atrustFields[1].value != "" {
		t.Fatalf("退出 aTrust 面板后应清空密码，实际 %q", screen.atrustFields[1].value)
	}
	if screen.deps.Config.Academic.BaseURL != "https://proxy.example.edu.cn/academic/" ||
		screen.deps.Config.Academic.BaseURLOverride != "https://override.example.edu.cn/academic/" {
		t.Fatal("退出面板不应改动自定义地址或 --base-url")
	}

	// 非 atrustMode 下 HandleEsc 不应消费 esc
	if handled, _ := screen.HandleEsc(); handled {
		t.Fatal("非 atrustMode 下 HandleEsc 不应消费 esc")
	}
}

func TestSyncATrustCasCaptchaDoesNotClearBusyAndIsIsolated(t *testing.T) {
	screen := NewSync(renderSyncDepsWithService(t, theme.TierUnicode)).(*Sync)
	screen.SetSize(120, 40)
	screen.Update(f2Key())

	// 预先设置教务验证码
	acadImg := encodeTestImage(t, "png")
	screen.Update(syncEventMsg{kind: "captcha", image: acadImg})
	if screen.captcha == nil {
		t.Fatal("教务验证码应已设置")
	}

	// 进入 CAS 验证码状态并模拟正在提交
	screen.atrustNeedCap = true
	screen.atrustCapLoading = true
	screen.busy = "连接 aTrust"

	casImg := encodeTestImage(t, "jpeg")
	screen.Update(atrustEventMsg{kind: "cas_captcha", image: casImg})

	if screen.busy != "连接 aTrust" {
		t.Fatalf("cas_captcha 不应清空 s.busy，实际 %q", screen.busy)
	}
	if screen.atrustCapLoading {
		t.Fatal("cas_captcha 回执后应清除 atrustCapLoading")
	}
	if screen.atrustCaptcha == nil || screen.atrustCaptchaFormat != "jpeg" {
		t.Fatalf("CAS 验证码应写入独立字段，实际 format=%q", screen.atrustCaptchaFormat)
	}
	if screen.captchaFormat != "png" {
		t.Fatalf("教务验证码不应被 CAS 验证码覆盖，实际 format=%q", screen.captchaFormat)
	}
}

func TestSyncATrustMFATransitionAndStatusDonePreservesCustomURL(t *testing.T) {
	deps := renderSyncDepsWithService(t, theme.TierUnicode)
	deps.Config.Academic.BaseURL = "https://proxy.example.edu.cn/academic/"
	screen := NewSync(deps).(*Sync)
	screen.SetSize(120, 40)
	screen.Update(f2Key())

	// 先进入 NeedCaptcha
	screen.Update(atrustEventMsg{
		kind: "step",
		outcome: &atrust.LoginOutcome{
			Status:       atrust.StatusNeedCaptcha,
			Message:      "请输入认证码",
			Challenge:    &atrust.LoginChallenge{Execution: "e1", Salt: "1234567890abcdef"},
			CaptchaImage: encodeTestImage(t, "jpeg"),
		},
	})
	if !screen.atrustNeedCap || screen.atrustCaptcha == nil || screen.atrustFocus != 2 {
		t.Fatalf("NeedCaptcha 状态异常：needCap=%v focus=%d", screen.atrustNeedCap, screen.atrustFocus)
	}

	// 再进入 NeedMFA：应清除过期 CAS 验证码并切到短信码字段
	screen.Update(atrustEventMsg{
		kind: "step",
		outcome: &atrust.LoginOutcome{
			Status: atrust.StatusNeedMFA,
			MFA:    &atrust.MFAChallenge{Username: "20240001", ReAuthType: "3", SupportedSMS: true, MaskedPhone: "138****5678"},
		},
	})
	if screen.atrustNeedCap || screen.atrustCaptcha != nil || len(screen.atrustFields) != 1 || screen.atrustFields[0].label != "短信码" {
		t.Fatalf("NeedMFA 状态异常：needCap=%v fields=%+v", screen.atrustNeedCap, screen.atrustFields)
	}

	// 完成连接：应退出面板且保留用户的自定义代理 URL（不发出覆盖自定义 URL 的 ApplyConfigMsg）
	_, cmd := screen.Update(atrustEventMsg{
		kind: "step",
		outcome: &atrust.LoginOutcome{
			Status: atrust.StatusDone,
			Online: &atrust.OnlineInfo{IsOnline: true, HasWebProxy: true},
		},
	})
	if screen.atrustMode || screen.atrustMFA != nil || screen.atrustCaptcha != nil {
		t.Fatalf("StatusDone 后状态应清理：mode=%v mfa=%v", screen.atrustMode, screen.atrustMFA)
	}
	if cmd != nil {
		if batch, ok := cmd().(tea.BatchMsg); ok {
			for _, sub := range batch {
				if sub == nil {
					continue
				}
				if apply, isApply := sub().(ui.ApplyConfigMsg); isApply {
					t.Fatalf("自定义代理模式下 StatusDone 不应覆盖配置：%#v", apply)
				}
			}
		}
	}

	// 直连且无 --base-url 覆盖时 StatusDone 应发出切换到 aTrust 的 ApplyConfigMsg
	directDeps := renderSyncDepsWithService(t, theme.TierUnicode)
	directScreen := NewSync(directDeps).(*Sync)
	directScreen.SetSize(120, 40)
	directScreen.Update(f2Key())
	_, directCmd := directScreen.Update(atrustEventMsg{
		kind: "step",
		outcome: &atrust.LoginOutcome{
			Status: atrust.StatusDone,
			Online: &atrust.OnlineInfo{IsOnline: true, HasWebProxy: true},
		},
	})
	sawApply := false
	if directCmd != nil {
		if batch, ok := directCmd().(tea.BatchMsg); ok {
			for _, sub := range batch {
				if sub == nil {
					continue
				}
				if apply, isApply := sub().(ui.ApplyConfigMsg); isApply && apply.Config.Academic.BaseURL == campus.ATrustBaseURL {
					sawApply = true
				}
			}
		}
	}
	if !sawApply {
		t.Fatal("直连模式下 StatusDone 应发出切换到 aTrust 的 ApplyConfigMsg")
	}
}

func TestSettingsConnectionModePreservesCustomAndOverride(t *testing.T) {
	deps := renderSyncDepsWithService(t, theme.TierUnicode)
	custom := "https://proxy.example.edu.cn/academic/"
	deps.Config.Academic.BaseURL = custom
	deps.Config.Academic.BaseURLOverride = "https://override.example.edu.cn/academic/"

	settings := NewSettings(deps).(*Settings)
	var modeRow settingRow
	found := false
	for _, r := range settings.rows {
		if r.label == "接入方式" {
			modeRow = r
			found = true
			break
		}
	}
	if !found {
		t.Fatal("未找到 接入方式 设置项")
	}

	cfg := deps.Config
	// custom -> direct（保留 BaseURLOverride，并记住 custom）
	cfg = modeRow.apply(cfg)
	if cfg.Academic.BaseURL != "" || cfg.Academic.BaseURLOverride != "https://override.example.edu.cn/academic/" {
		t.Fatalf("custom->direct 异常：%+v", cfg.Academic)
	}
	// direct -> atrust
	cfg = modeRow.apply(cfg)
	if cfg.Academic.BaseURL != campus.ATrustBaseURL || cfg.Academic.BaseURLOverride != "https://override.example.edu.cn/academic/" {
		t.Fatalf("direct->atrust 异常：%+v", cfg.Academic)
	}
	// atrust -> custom（恢复之前保存的自定义地址）
	cfg = modeRow.apply(cfg)
	if cfg.Academic.BaseURL != custom || cfg.Academic.BaseURLOverride != "https://override.example.edu.cn/academic/" {
		t.Fatalf("atrust->custom 异常：%+v", cfg.Academic)
	}
	if config.AcademicConnectionMode(cfg.Academic.BaseURL) != config.ConnectionModeCustom {
		t.Fatalf("期望恢复为 custom 模式，实际 %q", cfg.Academic.BaseURL)
	}
}
