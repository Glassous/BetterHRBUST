package cli

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
)

const syncTimeout = 120 * time.Second

func runSyncCommand(
	out, errOut *Printer,
	service *query.Service,
	dataDir string,
	settings config.Config,
	jsonMode bool,
) int {
	syncService := buildSync(dataDir, settings, errOut)
	ctx, cancel := context.WithTimeout(context.Background(), syncTimeout)
	defer cancel()

	account := ""
	if service != nil && service.Snapshot != nil {
		account = service.Snapshot.Account()
	}
	result, err := syncService.Sync(ctx, campus.SyncOptions{Account: account})

	failures := result.Failures
	if failures == nil {
		failures = []string{}
	}
	payload := map[string]any{
		"command":  "sync",
		"ok":       err == nil && len(failures) == 0,
		"written":  result.Written,
		"failures": failures,
		"expired":  result.Expired,
		"bridged":  result.Report.BridgePort != 0,
	}
	if !result.CompletedAt.IsZero() {
		payload["completedAt"] = result.CompletedAt.Format(time.RFC3339)
	}
	if result.Report.StoragePath != "" {
		payload["storagePath"] = result.Report.StoragePath
	}
	if result.Report.BridgeError != "" {
		payload["bridgeError"] = result.Report.BridgeError
	}

	switch {
	case errors.Is(err, campus.ErrNoSession):
		msg := "尚未登录教务系统：请运行 `BetterHRBUSTCLI tui` 或 `BetterHRBUSTTUI` 后按 9 打开「登录与同步」完成登录"
		if jsonMode {
			payload["ok"] = false
			payload["error"] = map[string]string{"code": "NEED_LOGIN", "message": msg}
			printJSON(out, payload)
		} else {
			errOut.Line("同步失败：" + msg)
		}
		return store.ExitNeedLogin
	case errors.Is(err, campus.ErrVPNExpired):
		msg := "校园 VPN（aTrust）未连接或已过期：请运行 `BetterHRBUSTTUI` 按 9 进入「登录与同步」后按 ctrl+v 连接 aTrust，或在桌面端连接后重试"
		if jsonMode {
			payload["ok"] = false
			payload["error"] = map[string]string{"code": "VPN_EXPIRED", "message": msg}
			printJSON(out, payload)
		} else {
			errOut.Line("同步失败：" + msg)
		}
		return store.ExitNeedLogin
	case errors.Is(err, campus.ErrSessionExpired):
		msg := "教务会话已失效：请重新登录后再同步（在交互界面按 9）"
		if jsonMode {
			payload["ok"] = false
			payload["error"] = map[string]string{"code": "SESSION_EXPIRED", "message": msg}
			printJSON(out, payload)
		} else {
			errOut.Line("同步失败：" + msg)
		}
		return store.ExitNeedLogin
	case err != nil:
		if jsonMode {
			payload["ok"] = false
			payload["error"] = map[string]string{"code": "SYNC_FAILED", "message": err.Error()}
			printJSON(out, payload)
		} else {
			errOut.Line("同步失败：" + err.Error())
		}
		return store.ExitError
	}

	if jsonMode {
		if len(failures) > 0 {
			payload["error"] = map[string]string{
				"code":    "PARTIAL_SYNC",
				"message": "部分数据同步失败：" + strings.Join(failures, "；"),
			}
		}
		printJSON(out, payload)
		if result.Written == 0 && len(failures) > 0 {
			return store.ExitNoData
		}
		return store.ExitOK
	}

	out.Line("BetterHRBUST · 同步结果")
	pairs := []Pair{
		{Label: "写入键值", Value: fmt.Sprintf("%d 项", result.Written)},
	}
	if result.Report.StoragePath != "" {
		pairs = append(pairs, Pair{Label: "存储文件", Value: result.Report.StoragePath})
	}
	if !result.CompletedAt.IsZero() {
		pairs = append(pairs, Pair{Label: "完成时间", Value: result.CompletedAt.Local().Format("2006-01-02 15:04:05")})
	}
	KV(out, pairs, 10)
	if len(failures) > 0 {
		out.Blank()
		out.Line("以下模块同步失败：")
		for _, item := range failures {
			out.Line("  - " + item)
		}
		if result.Written == 0 {
			return store.ExitNoData
		}
	} else {
		out.Blank()
		out.Line("同步完成，共享缓存已更新。")
	}
	return store.ExitOK
}
