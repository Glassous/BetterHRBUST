package cli

import (
	"bufio"
	"context"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// ElectiveCLIOptions 描述 `BetterHRBUSTCLI elective <subcmd> [flags]` 的解析结果。
type ElectiveCLIOptions struct {
	Subcommand   string // status | list | show | selected | stats | catalog | check | add | drop
	JSON         bool
	DataDir      string
	BaseURL      string
	ATrust       bool
	Prop         int // -1 表示自动选择开放的第一个
	Group        string
	Campus       string
	Query        string
	Sort         string // remain | credit | code | name
	Limit        int
	OpenOnly     bool
	Online       bool
	Offline      bool
	NoConflict   bool
	IncludeTaken bool
	DepID        string
	Page         int
	DryRun       bool
	CaptchaOut   string
	Args         []string
}

var electiveSubAliases = map[string]string{
	"status": "status", "状态": "status",
	"list": "list", "ls": "list", "列表": "list",
	"show": "show", "info": "show", "详情": "show",
	"selected": "selected", "已选": "selected",
	"stats": "stats", "stat": "stats", "统计": "stats",
	"catalog": "catalog", "all": "catalog", "全校": "catalog", "开课": "catalog",
	"check": "check", "预检": "check",
	"add": "add", "select": "add", "选课": "add",
	"drop": "drop", "remove": "drop", "退课": "drop",
}

// ParseElectiveArgs 解析 `elective` 命令之后的子命令与选项。
func ParseElectiveArgs(argv []string) (ElectiveCLIOptions, error) {
	opts := ElectiveCLIOptions{
		Subcommand: "status",
		Prop:       -1,
		Sort:       "remain",
		Page:       1,
		DepID:      "1",
	}
	subSeen := false
	for i := 0; i < len(argv); i++ {
		arg := argv[i]
		if arg == "" {
			continue
		}
		if !strings.HasPrefix(arg, "-") {
			if !subSeen {
				canonical, ok := electiveSubAliases[strings.ToLower(arg)]
				if !ok {
					return opts, fmt.Errorf("未知选课子命令 %q（可选：status / list / show / selected / stats / catalog / check / add / drop）", arg)
				}
				opts.Subcommand = canonical
				subSeen = true
			} else {
				opts.Args = append(opts.Args, arg)
			}
			continue
		}

		name := arg
		inline := ""
		hasInline := false
		if pos := strings.Index(arg, "="); pos > 0 {
			name = arg[:pos]
			inline = arg[pos+1:]
			hasInline = true
		}

		val := func() (string, error) {
			if hasInline {
				return inline, nil
			}
			if i+1 >= len(argv) {
				return "", fmt.Errorf("选项 %s 缺少取值", name)
			}
			i++
			return argv[i], nil
		}

		switch name {
		case "--json":
			opts.JSON = true
		case "--help", "-h":
			opts.Subcommand = "help"
		case "--open-only":
			opts.OpenOnly = true
		case "--online":
			opts.Online = true
		case "--offline":
			opts.Offline = true
		case "--no-conflict":
			opts.NoConflict = true
		case "--include-taken":
			opts.IncludeTaken = true
		case "--dry-run":
			opts.DryRun = true
		case "--atrust":
			opts.ATrust = true
			opts.BaseURL = campus.ATrustBaseURL
		case "--data-dir":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.DataDir = v
		case "--base-url":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.BaseURL = v
		case "--prop":
			v, err := val()
			if err != nil {
				return opts, err
			}
			switch strings.ToLower(strings.TrimSpace(v)) {
			case "0", "required", "必修":
				opts.Prop = 0
			case "1", "limited", "限选":
				opts.Prop = 1
			case "2", "free", "任选":
				opts.Prop = 2
			default:
				return opts, fmt.Errorf("--prop 只能是 required|limited|free|0|1|2")
			}
		case "--group":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.Group = strings.TrimSpace(v)
		case "--campus":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.Campus = strings.TrimSpace(v)
		case "--query":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.Query = strings.TrimSpace(v)
		case "--sort":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.Sort = strings.ToLower(strings.TrimSpace(v))
		case "--limit":
			v, err := val()
			if err != nil {
				return opts, err
			}
			n, convErr := strconv.Atoi(v)
			if convErr != nil || n < 0 {
				return opts, fmt.Errorf("--limit 需要非负整数")
			}
			opts.Limit = n
		case "--dep":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.DepID = strings.TrimSpace(v)
		case "--page":
			v, err := val()
			if err != nil {
				return opts, err
			}
			n, convErr := strconv.Atoi(v)
			if convErr != nil || n < 1 {
				return opts, fmt.Errorf("--page 需要正整数")
			}
			opts.Page = n
		case "--captcha-out":
			v, err := val()
			if err != nil {
				return opts, err
			}
			opts.CaptchaOut = strings.TrimSpace(v)
		default:
			return opts, fmt.Errorf("未知选课选项 %s", name)
		}
	}
	return opts, nil
}

func runElectiveCommand(mode EntryMode, rawArgs []string, out, errOut *Printer) int {
	opts, err := ParseElectiveArgs(rawArgs)
	if err != nil {
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective", "ok": false, "error": map[string]string{"code": "INVALID_ARGS", "message": err.Error()}})
		} else {
			errOut.Line("参数错误：" + err.Error())
		}
		return store.ExitError
	}
	if opts.Subcommand == "help" {
		printElectiveHelp(out, BinaryName(mode))
		return store.ExitOK
	}

	// 安全防线：非交互 / --json 模式下严禁执行真实选退课写操作。
	if (opts.Subcommand == "add" || opts.Subcommand == "drop") && !opts.DryRun {
		if opts.JSON || !isStdinTTY() {
			msg := "选/退课会真实修改教务数据并需要图形验证码，请在交互式终端或 TUI（按 x）完成，或加 --dry-run 做零写入预检。"
			if opts.JSON {
				printJSON(out, map[string]any{"command": "elective " + opts.Subcommand, "ok": false, "error": map[string]string{"code": "MUTATION_REQUIRES_TTY", "message": msg}})
			} else {
				errOut.Line("已拒绝：" + msg)
			}
			return store.ExitError
		}
	}

	env := store.SystemEnv()
	dataDir, _ := store.ResolveDataDir(opts.DataDir, env)
	configPath, _ := store.ResolveConfigPath(env)
	settings := config.Load(configPath).Normalized()
	if opts.BaseURL != "" {
		settings.Academic.BaseURLOverride = opts.BaseURL
	} else if opts.ATrust {
		settings.Academic.BaseURLOverride = campus.ATrustBaseURL
	}
	settings, _ = config.OverlayDesktopAcademicBase(settings, dataDir)

	svc := campus.NewService(dataDir, time.Now)
	if base := settings.EffectiveAcademicBase(); base != "" {
		_ = svc.SetBaseURL(base)
	}
	snapshot := store.ReadSnapshot(dataDir)
	timetableCells := snapshot.Timetable(false).Cells

	if !svc.Status().HasSession {
		msg := "未找到教务登录会话，请先运行 `BetterHRBUSTCLI tui` 按 9 登录。"
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective " + opts.Subcommand, "ok": false, "error": map[string]string{"code": "NO_SESSION", "message": msg}})
		} else {
			errOut.Line(msg)
		}
		return store.ExitNeedLogin
	}

	ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
	defer cancel()

	if opts.Subcommand == "catalog" {
		res, err := svc.ElectiveCourseCatalog(ctx, opts.DepID, opts.Query, opts.Page, 20)
		if err != nil {
			return reportElectiveErr(out, errOut, opts, err)
		}
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective catalog", "ok": true, "data": res})
			return store.ExitOK
		}
		renderHeader(out, fmt.Sprintf("全校开课（%d/%d 页 · 共 %d 条）", res.Page, max(1, res.TotalPages), res.Total))
		if len(res.Items) == 0 {
			out.Line("未匹配到开课记录。")
		} else {
			t := NewTable("课程号", "序", "课程名称", "学院", "校区", "属性", "已选/容量").MaxWidth(2, 26).MaxWidth(3, 14)
			for _, it := range res.Items {
				t.Push(it.CourseCode, it.Seq, it.CourseName, it.Department, it.Campus, it.Property, it.Amount+"/"+it.Capacity)
			}
			t.Render(out)
		}
		return store.ExitOK
	}

	ov, err := svc.ElectiveOverview(ctx)
	if err != nil {
		return reportElectiveErr(out, errOut, opts, err)
	}

	if opts.Subcommand == "status" {
		return renderElectiveStatus(out, opts, ov)
	}

	// 闭窗态：非 status 命令友好返回提示
	if ov.Meta.State != campus.ElectiveStateOpen {
		msg := ov.Meta.Message
		if msg == "" {
			msg = "现在不能选课！"
		}
		if opts.JSON {
			printJSON(out, map[string]any{
				"command": "elective " + opts.Subcommand,
				"ok":      true,
				"data": map[string]any{
					"open":    false,
					"state":   ov.Meta.State,
					"message": msg,
				},
			})
			return store.ExitOK
		}
		out.Line("选课未开放：" + msg)
		out.Line("提示：可用 `BetterHRBUSTCLI elective catalog --query <关键字>` 只读检索全校开课。")
		return store.ExitOK
	}

	switch opts.Subcommand {
	case "selected":
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective selected", "ok": true, "data": ov.Finished})
			return store.ExitOK
		}
		renderHeader(out, fmt.Sprintf("已选课程（共 %d 门）", len(ov.Finished.Courses)))
		if len(ov.Finished.Courses) == 0 {
			out.Line("当前暂无已选课程记录。")
		} else {
			t := NewTable("EPID", "课程号", "课程名称", "属性", "学分", "退课状态").MaxWidth(2, 26)
			for _, c := range ov.Finished.Courses {
				st := "可退"
				if !c.CanDrop {
					st = c.DropLockReason
				}
				t.Push(c.EPID, c.PCourseID, c.CourseName, c.CourseProp, c.Credit, st)
			}
			t.Render(out)
		}
		return store.ExitOK

	case "stats":
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective stats", "ok": true, "data": map[string]any{"courseStats": ov.CourseStats, "groupStats": ov.GroupStats, "memo": ov.GroupMemo}})
			return store.ExitOK
		}
		renderHeader(out, "选课课组与通识统计")
		for _, s := range ov.CourseStats {
			out.Line(fmt.Sprintf("%s\n  [%s] 已过 %.1f/%.1f 学分 · %d/%d 门",
				s.CourseGroupName, ProgressBar(s.PassedCredit, s.ReqCredit, 14), s.PassedCredit, s.ReqCredit, s.PassedAmount, s.ReqAmount))
		}
		return store.ExitOK
	}

	// 加载数据集 + 实时容量
	ds, _ := svc.ElectiveLoadDataset(ctx, ov.Meta)
	prop := opts.Prop
	sgid := ""
	if prop < 0 {
		if len(ov.Meta.OpenTabs) > 0 {
			prop = ov.Meta.OpenTabs[0].Prop
			sgid = ov.Meta.OpenTabs[0].SGID
		} else {
			prop = 2
		}
	}
	baseList := campus.FilterElectiveCourses(ds, ov.Meta, prop, sgid, ov.SelectedCIDs, opts.IncludeTaken)
	epids := make([]string, 0, len(baseList))
	for _, c := range baseList {
		epids = append(epids, c.EPID)
	}
	caps, _ := svc.ElectiveRefreshCapacity(ctx, epids)
	for i := range baseList {
		if capInfo, ok := caps[baseList[i].EPID]; ok {
			baseList[i].HasCapacity = true
			baseList[i].CourseCapability = capInfo.CourseCapability
			baseList[i].Amount = capInfo.Amount
			baseList[i].RemainCapability = capInfo.RemainCapability
		}
	}

	switch opts.Subcommand {
	case "list":
		return renderElectiveList(out, opts, baseList, timetableCells)
	case "show":
		if len(opts.Args) == 0 {
			errOut.Line("用法：BetterHRBUSTCLI elective show <epid|课程号>")
			return store.ExitError
		}
		return renderElectiveShow(out, errOut, opts, baseList, timetableCells)
	case "check", "add":
		return runElectiveCheckOrAdd(ctx, svc, out, errOut, opts, ov, baseList, timetableCells)
	case "drop":
		return runElectiveDrop(ctx, svc, out, errOut, opts, ov)
	default:
		return store.ExitError
	}
}

func renderElectiveStatus(out *Printer, opts ElectiveCLIOptions, ov campus.ElectiveOverview) int {
	open := ov.Meta.State == campus.ElectiveStateOpen
	if opts.JSON {
		printJSON(out, map[string]any{
			"command": "elective status",
			"ok":      true,
			"data": map[string]any{
				"open":     open,
				"state":    ov.Meta.State,
				"message":  ov.Meta.Message,
				"meta":     ov.Meta,
				"messages": ov.Messages,
				"selected": len(ov.Finished.Courses),
			},
		})
		return store.ExitOK
	}
	renderHeader(out, "选课状态")
	if !open {
		msg := ov.Meta.Message
		if msg == "" {
			msg = "现在不能选课！"
		}
		stateLabel := "未开放"
		if ov.Meta.State == campus.ElectiveStateTimeout {
			stateLabel = "暂不可用（超时/并发上限）"
		} else if ov.Meta.State == campus.ElectiveStateSessionExpired {
			stateLabel = "会话已失效"
		}
		KV(out, []Pair{
			{Label: "窗口状态", Value: stateLabel},
			{Label: "服务端提示", Value: msg},
		}, 12)
		return store.ExitOK
	}
	KV(out, []Pair{
		{Label: "窗口状态", Value: "开放中"},
		{Label: "时间窗", Value: ov.Messages.StartTime + " ~ " + ov.Messages.EndTime},
		{Label: "跨校区", Value: boolLabel(ov.Meta.CrossCampusAllowed, "允许", "禁止")},
		{Label: "允许选/退", Value: boolLabel(ov.Meta.CanAdd, "可选", "禁选") + " / " + boolLabel(ov.Meta.CanDropGlobal, "可退", "禁退")},
		{Label: "批量上限", Value: fmt.Sprintf("%d 门/次", ov.Meta.BatchMaxNum)},
		{Label: "规则提示", Value: fallback(ov.Messages.RuleMemo, "-")},
		{Label: "当前已选", Value: fmt.Sprintf("%d 门", len(ov.Finished.Courses))},
	}, 12)
	return store.ExitOK
}

func renderElectiveList(out *Printer, opts ElectiveCLIOptions, courses []campus.ElectiveCourse, tt []model.TimetableCell) int {
	kw := strings.ToLower(opts.Query)
	gp := strings.ToUpper(opts.Group)
	campusFilter := strings.ToLower(opts.Campus)

	type row struct {
		Course    campus.ElectiveCourse       `json:"course"`
		Conflicts []academic.ElectiveConflict `json:"conflicts,omitempty"`
	}
	var rows []row
	for _, c := range courses {
		if gp != "" {
			letter := academic.ParseElectiveGroupLetter(c.ScheduleGroup)
			if !strings.EqualFold(letter, gp) && !strings.Contains(strings.ToUpper(c.ScheduleGroup), gp) {
				continue
			}
		}
		if campusFilter != "" && !strings.Contains(strings.ToLower(c.AreaName), campusFilter) && c.AreaID != opts.Campus {
			continue
		}
		if opts.OpenOnly && (!c.HasCapacity || c.RemainCapability <= 0) {
			continue
		}
		if opts.Online && !c.IsOnline {
			continue
		}
		if opts.Offline && c.IsOnline {
			continue
		}
		if kw != "" {
			hay := strings.ToLower(c.CourseName + " " + c.PCourseID + " " + c.TeacherNames + " " + c.Alias + " " + strings.Join(c.Teachers, " "))
			if !strings.Contains(hay, kw) {
				continue
			}
		}
		conflicts := academic.DetectElectiveConflicts(courseToAcademicInput(c), tt, nil)
		if opts.NoConflict && len(conflicts) > 0 {
			continue
		}
		rows = append(rows, row{Course: c, Conflicts: conflicts})
	}

	sort.SliceStable(rows, func(i, j int) bool {
		switch opts.Sort {
		case "credit":
			return rows[i].Course.Credit > rows[j].Course.Credit
		case "code":
			return rows[i].Course.PCourseID < rows[j].Course.PCourseID
		case "name":
			return rows[i].Course.CourseName < rows[j].Course.CourseName
		default:
			if rows[i].Course.HasCapacity != rows[j].Course.HasCapacity {
				return rows[i].Course.HasCapacity
			}
			return rows[i].Course.RemainCapability > rows[j].Course.RemainCapability
		}
	})
	total := len(rows)
	if opts.Limit > 0 && len(rows) > opts.Limit {
		rows = rows[:opts.Limit]
	}

	if opts.JSON {
		printJSON(out, map[string]any{"command": "elective list", "ok": true, "total": total, "data": rows})
		return store.ExitOK
	}

	renderHeader(out, fmt.Sprintf("待选课程（显示 %d / 匹配 %d 门）", len(rows), total))
	if len(rows) == 0 {
		out.Line("没有符合条件的候选课程。")
		return store.ExitOK
	}
	t := NewTable("状态", "EPID", "课程名称", "组", "学分", "余/容", "校区").MaxWidth(2, 26)
	for _, r := range rows {
		c := r.Course
		st := "✓"
		if len(r.Conflicts) > 0 {
			st = "!"
		} else if !c.HasCapacity {
			st = "·"
		} else if c.RemainCapability <= 0 {
			st = "○"
		}
		capText := "未排"
		if c.HasCapacity {
			capText = fmt.Sprintf("%d/%d", c.RemainCapability, c.CourseCapability)
		}
		t.Push(st, c.EPID, c.CourseName, fallback(academic.ParseElectiveGroupLetter(c.ScheduleGroup), "-"),
			fmt.Sprintf("%.1f", c.Credit), capText, fallback(c.AreaName, "-"))
	}
	t.Render(out)
	return store.ExitOK
}

func renderElectiveShow(out, errOut *Printer, opts ElectiveCLIOptions, courses []campus.ElectiveCourse, tt []model.TimetableCell) int {
	target := strings.TrimSpace(opts.Args[0])
	var found *campus.ElectiveCourse
	for i := range courses {
		if courses[i].EPID == target || strings.EqualFold(courses[i].PCourseID, target) {
			found = &courses[i]
			break
		}
	}
	if found == nil {
		msg := "未在当前可选列表中找到课程：" + target
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective show", "ok": false, "error": map[string]string{"code": "NOT_FOUND", "message": msg}})
		} else {
			errOut.Line(msg)
		}
		return store.ExitError
	}
	conflicts := academic.DetectElectiveConflicts(courseToAcademicInput(*found), tt, nil)
	if opts.JSON {
		printJSON(out, map[string]any{"command": "elective show", "ok": true, "data": map[string]any{"course": found, "conflicts": conflicts}})
		return store.ExitOK
	}
	renderHeader(out, found.CourseName)
	teachers := strings.Join(found.Teachers, "、")
	if teachers == "" {
		teachers = found.TeacherNames
	}
	capText := "未排课/未开放"
	if found.HasCapacity {
		capText = fmt.Sprintf("余 %d / 容量 %d（已选 %d）", found.RemainCapability, found.CourseCapability, found.Amount)
	}
	KV(out, []Pair{
		{Label: "EPID", Value: found.EPID},
		{Label: "课程号/序", Value: found.PCourseID + " · " + found.CSeq},
		{Label: "课组", Value: fallback(found.ScheduleGroup, "-")},
		{Label: "学分", Value: fmt.Sprintf("%.1f", found.Credit)},
		{Label: "教师", Value: fallback(teachers, "-")},
		{Label: "校区/单位", Value: found.AreaName + " / " + found.DepName},
		{Label: "容量", Value: capText},
	}, 12)
	for _, a := range found.Arrangements {
		out.Line(fmt.Sprintf("  安排：%s %s %s %s", a.HourDist, a.Weeks, a.SectionName, a.RoomName))
	}
	if len(conflicts) > 0 {
		out.Blank()
		out.Line("时间冲突：")
		for _, cf := range conflicts {
			out.Line(fmt.Sprintf("  ! %s（周%d 第%d大节 · %s）", cf.OtherName, cf.Day, cf.SectionIndex, academic.FormatWeekRanges(cf.OverlapWeeks)))
		}
	} else {
		out.Line("冲突检查：✓ 与本地课表无冲突")
	}
	return store.ExitOK
}

func runElectiveCheckOrAdd(
	ctx context.Context,
	svc *campus.Service,
	out, errOut *Printer,
	opts ElectiveCLIOptions,
	ov campus.ElectiveOverview,
	courses []campus.ElectiveCourse,
	tt []model.TimetableCell,
) int {
	if len(opts.Args) == 0 {
		errOut.Line("请提供至少一个课程 EPID，例如：BetterHRBUSTCLI elective check 235365951")
		return store.ExitError
	}
	var picked []campus.ElectiveCourse
	var inputs []academic.ElectiveCourseInput
	for _, arg := range opts.Args {
		for _, c := range courses {
			if c.EPID == arg {
				picked = append(picked, c)
				inputs = append(inputs, courseToAcademicInput(c))
				break
			}
		}
	}
	var maxFreeCredits float64
	var maxFreeAmount int
	for _, lim := range ov.Messages.Limits {
		if lim.CourseProperty == "任选" {
			if lim.HasCreditMax {
				maxFreeCredits = lim.CreditMax
			}
			if lim.HasAmountMax {
				maxFreeAmount = lim.AmountMax
			}
		}
	}
	alreadyCredits, _ := strconv.ParseFloat(ov.Messages.Finished.FCredit, 64)
	alreadyAmount, _ := strconv.Atoi(ov.Messages.Finished.FCount)

	check := academic.CheckElectiveSelection(
		inputs, ov.Meta.BatchMaxNum, ov.Meta.CanAdd, ov.Meta.CrossCampusAllowed,
		ov.Meta.StudentAreaID, maxFreeCredits, maxFreeAmount, alreadyCredits, alreadyAmount, tt,
	)

	if opts.JSON {
		printJSON(out, map[string]any{"command": "elective " + opts.Subcommand, "ok": check.OK, "data": check})
		if !check.OK {
			return store.ExitError
		}
		return store.ExitOK
	}

	renderHeader(out, "选课联合预检（零写入）")
	for _, c := range picked {
		out.Line(fmt.Sprintf("  · %s (%s · %.1f学分)", c.CourseName, c.EPID, c.Credit))
	}
	for _, b := range check.Blockers {
		out.Line("  [阻塞] " + b)
	}
	for _, w := range check.Warnings {
		out.Line("  [警告] " + w)
	}
	if opts.Subcommand == "check" || opts.DryRun {
		if check.OK {
			out.Line("预检通过。")
			return store.ExitOK
		}
		out.Line("预检未通过。")
		return store.ExitError
	}
	if !check.OK {
		errOut.Line("存在阻塞问题，已取消提交。")
		return store.ExitError
	}

	reader := bufio.NewReader(os.Stdin)
	captchaCode := ""
	if ov.Meta.CaptchaRequired {
		raw, _, err := svc.ElectiveCaptcha(ctx)
		if err != nil {
			errOut.Line("获取选课验证码失败：" + err.Error())
			return store.ExitError
		}
		path := opts.CaptchaOut
		if path == "" {
			path = filepath.Join(os.TempDir(), "betterhrbust-elective-captcha.jpg")
		}
		if err := os.WriteFile(path, raw, 0o600); err != nil {
			errOut.Line("写入验证码文件失败：" + err.Error())
			return store.ExitError
		}
		out.Line("验证码已保存到：" + path)
		out.Write("请输入图中验证码（直接回车取消）：")
		line, _ := reader.ReadString('\n')
		captchaCode = strings.TrimSpace(line)
		if captchaCode == "" {
			out.Line("已取消。")
			return store.ExitOK
		}
	}
	out.Write("确认单次提交以上选课？[y/N] ")
	ans, _ := reader.ReadString('\n')
	if !strings.EqualFold(strings.TrimSpace(ans), "y") {
		out.Line("已取消。")
		return store.ExitOK
	}
	res, err := svc.ElectiveAdd(ctx, opts.Args, captchaCode, ov.Meta.CaptchaRequired)
	if err != nil {
		errOut.Line("提交失败：" + err.Error())
		return store.ExitError
	}
	if len(res.Items) > 0 {
		for _, it := range res.Items {
			out.Line(fmt.Sprintf("  %s：%s", fallback(it.CourseName, it.EPID), it.Message))
		}
	} else {
		out.Line(res.Message)
	}
	if res.Status != 0 {
		return store.ExitError
	}
	return store.ExitOK
}

func runElectiveDrop(
	ctx context.Context,
	svc *campus.Service,
	out, errOut *Printer,
	opts ElectiveCLIOptions,
	ov campus.ElectiveOverview,
) int {
	if len(opts.Args) == 0 {
		errOut.Line("用法：BetterHRBUSTCLI elective drop <epid> [--dry-run]")
		return store.ExitError
	}
	epid := strings.TrimSpace(opts.Args[0])
	var target *campus.ElectiveFinishedCourse
	for i := range ov.Finished.Courses {
		if ov.Finished.Courses[i].EPID == epid {
			target = &ov.Finished.Courses[i]
			break
		}
	}
	if target == nil {
		msg := "已选课程中未找到 EPID：" + epid
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective drop", "ok": false, "error": map[string]string{"code": "NOT_FOUND", "message": msg}})
		} else {
			errOut.Line(msg)
		}
		return store.ExitError
	}
	if opts.DryRun {
		if opts.JSON {
			printJSON(out, map[string]any{"command": "elective drop", "ok": target.CanDrop, "data": target})
			return store.ExitOK
		}
		out.Line(fmt.Sprintf("退课干跑：%s (%s) · canDrop=%v · %s", target.CourseName, target.EPID, target.CanDrop, target.DropLockReason))
		return store.ExitOK
	}
	if !target.CanDrop {
		errOut.Line("不可退课：" + target.DropLockReason)
		return store.ExitError
	}
	out.Write(fmt.Sprintf("确认退选「%s」（%s）？[y/N] ", target.CourseName, target.PCourseID))
	reader := bufio.NewReader(os.Stdin)
	ans, _ := reader.ReadString('\n')
	if !strings.EqualFold(strings.TrimSpace(ans), "y") {
		out.Line("已取消。")
		return store.ExitOK
	}
	res, err := svc.ElectiveDrop(ctx, target.EPID, target.ScoreID)
	if err != nil {
		errOut.Line("退课失败：" + err.Error())
		return store.ExitError
	}
	out.Line(res.Message)
	if res.Status != 0 {
		return store.ExitError
	}
	return store.ExitOK
}

func courseToAcademicInput(c campus.ElectiveCourse) academic.ElectiveCourseInput {
	slots := make([]academic.ElectiveSlotInput, 0, len(c.Arrangements))
	for _, a := range c.Arrangements {
		d := academic.ParseElectiveWeekday(a.Weeks)
		sec := academic.ParseElectiveSection(a.SectionName)
		if d > 0 && sec > 0 {
			slots = append(slots, academic.ElectiveSlotInput{
				Day: d, SectionIndex: sec, Weeks: a.HourDist, Room: a.RoomName,
			})
		}
	}
	return academic.ElectiveCourseInput{
		EPID: c.EPID, CourseCode: c.PCourseID, CourseName: c.CourseName,
		Prop: c.Prop, Credit: c.Credit, AreaID: c.AreaID,
		HasCapacity: c.HasCapacity, RemainCapability: c.RemainCapability,
		AlreadyTaken: c.AlreadyTaken, Slots: slots,
	}
}

func reportElectiveErr(out, errOut *Printer, opts ElectiveCLIOptions, err error) int {
	code := store.ExitError
	errCode := "ELECTIVE_ERROR"
	if err == campus.ErrSessionExpired || err == campus.ErrNoSession {
		code = store.ExitNeedLogin
		errCode = "SESSION_EXPIRED"
	}
	if opts.JSON {
		printJSON(out, map[string]any{"command": "elective " + opts.Subcommand, "ok": false, "error": map[string]string{"code": errCode, "message": err.Error()}})
	} else {
		errOut.Line("选课查询失败：" + err.Error())
	}
	return code
}

func boolLabel(ok bool, yes, no string) string {
	if ok {
		return yes
	}
	return no
}

func isStdinTTY() bool {
	info, err := os.Stdin.Stat()
	if err != nil {
		return false
	}
	return (info.Mode() & os.ModeCharDevice) != 0
}

func printElectiveHelp(out *Printer, bin string) {
	out.Line(fmt.Sprintf("%s elective <子命令> [选项]", bin))
	out.Blank()
	out.Line("子命令：")
	out.Line("  status                  查看选课开关状态、时间窗与规则（闭窗也返回退出码 0）")
	out.Line("  list / ls               列出并筛选待选课程（支持 --group/--open-only/--no-conflict/--query）")
	out.Line("  show <epid|课程号>      查看单门课程详情与精确时间冲突")
	out.Line("  selected                查看已选课程与退课允许状态")
	out.Line("  stats                   查看通识任选课组统计进度条")
	out.Line("  catalog                 只读检索全校开课（--dep / --query / --page）")
	out.Line("  check <epid...>         零写入联合预检（冲突 / 超限 / 校区 / 容量）")
	out.Line("  add <epid...>           安全交互选课（仅 TTY，支持 --dry-run / --captcha-out）")
	out.Line("  drop <epid>             安全交互退课（仅 TTY，支持 --dry-run）")
}
