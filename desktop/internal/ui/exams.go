package ui

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

// examIsFinished 判断考试是否已经结束。
//
// 查询层的 Status 只按日期区分「今日考试 / 已结束」，同一天考完后仍会标成今日考试。
// 这里与 Web / Android 对齐：过去日期视为已结束；当天若解析出结束时刻且当前分钟已过结束时刻，也视为已结束。
// 只有日期、没有结束时刻的当天考试，仍按未结束处理。
func examIsFinished(rawTime, status string, clock query.Clock) bool {
	if status == "已结束" {
		return true
	}
	parsed, ok := academic.ParseExamTime(rawTime)
	if !ok {
		return false
	}
	days := parsed.Date.DayNumber() - clock.Today.DayNumber()
	if days < 0 {
		return true
	}
	if days > 0 {
		return false
	}
	if !parsed.HasEnd {
		return false
	}
	return parsed.EndHour*60+parsed.EndMinute < clock.MinuteOfDay
}

func upcomingExamItems(exams []query.ExamWithStatus, clock query.Clock) []query.ExamWithStatus {
	out := make([]query.ExamWithStatus, 0, len(exams))
	for _, item := range exams {
		if !examIsFinished(item.Exam.Time, item.Status, clock) {
			out = append(out, item)
		}
	}
	return out
}

// buildExamsView 渲染独立的考试日程页面。
func buildExamsView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.ExamsScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, s.T("desktop.exams.title"), md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				md3e.TextWith(c, s.T("desktop.exams.subtitle"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
		})

		if s.Snapshot != nil && s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && !s.Syncing {
			if overlap := academic.UpcomingExamOverlap(s.Snapshot.Exams(), s.Snapshot.SyncMeta(), time.Now()); overlap != nil {
				theme.FeedbackBanner(c, "exam-overlap", theme.StatusWarning, s.T("desktop.exams.overlap"), overlap.Label())
			}
		}
		buildExamsTab(c, s, th)
	})
}
