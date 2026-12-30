package cli

import (
	"errors"
	"flag"
	"fmt"
	"io"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/version"
)

type componentFlags map[string]string

func (p *componentFlags) String() string { return "" }
func (p *componentFlags) Set(raw string) error {
	label, value, ok := strings.Cut(raw, "=")
	label = strings.TrimSpace(label)
	if !ok || label == "" {
		return fmt.Errorf("考核项目格式：项目=分数")
	}
	if _, ok := (*p)[label]; ok {
		return fmt.Errorf("考核项目 %s 重复", label)
	}
	if _, ok := academic.ForecastHundredths(value); !ok {
		return fmt.Errorf("%s 分数必须是 0–100，最多两位小数", label)
	}
	(*p)[label] = value
	return nil
}

type forecastCourseView struct {
	CourseID   string                    `json:"courseId"`
	CourseSeq  string                    `json:"courseSeq"`
	Name       string                    `json:"courseName"`
	Credit     *float64                  `json:"credit"`
	Property   string                    `json:"property"`
	Assessment string                    `json:"assessment"`
	Parts      []academic.AssessmentPart `json:"parts"`
}

func forecastCourseInfo(c model.CurrentCourse) forecastCourseView {
	var credit *float64
	if c.CreditKnown {
		v := c.Credit
		credit = &v
	}
	return forecastCourseView{c.CourseID, c.CourseSeq, c.CourseName, credit, c.Property, c.ExamWay, academic.AssessmentParts(c.ExamWay)}
}
func runGradeForecastCommand(mode EntryMode, args []string, out, errOut *Printer) int {
	flags := flag.NewFlagSet("forecast", flag.ContinueOnError)
	flags.SetOutput(io.Discard)
	dataDir := flags.String("data-dir", "", "本地数据目录")
	asJSON := flags.Bool("json", false, "JSON 输出")
	selector := flags.String("course", "", "课程号、完整课程名")
	seq := flags.String("course-seq", "", "课序号")
	manual := flags.String("total", "", "假设总评")
	target := flags.String("target", "80", "目标总评")
	unknown := flags.String("unknown", "", "反推项目")
	parts := componentFlags{}
	flags.Var(&parts, "part", "项目=假设分数，可多次指定")
	fail := func(e error) int {
		if *asJSON {
			printJSON(out, map[string]any{"command": "forecast", "ok": false, "error": map[string]string{"code": "FORECAST", "message": e.Error()}})
		} else {
			errOut.Line("成绩试算：" + e.Error())
		}
		return store.ExitError
	}
	err := flags.Parse(args)
	if errors.Is(err, flag.ErrHelp) {
		out.Line(fmt.Sprintf("%s forecast [--course <课程号>] [--part 项目=分数] [--target 80] [--unknown 期末]", BinaryName(mode)))
		out.Line("不指定课程：列出本学期课程及真实考核方式。")
		out.Line("完整考核：例如 forecast --course Q --part 平时=90 --part 实验=80 --target 80 --unknown 期末")
		out.Line("不完整考核：forecast --course Q --total 80")
		out.Line("--course-seq 用于区分同一课程号的不同课序；--json 可输出结构化试算。")
		return store.ExitOK
	}
	if err != nil {
		return fail(err)
	}
	if flags.NArg() != 0 {
		return fail(fmt.Errorf("多余参数 %q", flags.Arg(0)))
	}
	if _, ok := academic.ForecastHundredths(*target); !ok {
		return fail(fmt.Errorf("目标总评必须是 0–100，最多两位小数"))
	}
	if *manual != "" {
		if _, ok := academic.ForecastHundredths(*manual); !ok {
			return fail(fmt.Errorf("总评必须是 0–100，最多两位小数"))
		}
	}
	dir, _ := store.ResolveDataDir(*dataDir, store.SystemEnv())
	service := query.New(store.ReadSnapshot(dir), query.SystemClock(), version.String())
	sources := academic.ForecastSources(service.Snapshot)
	readiness := service.Readiness()
	// A verified current-course cache alone can support a single-course forecast.
	if !readiness.OK() && !sources.CoursesAvailable {
		if *asJSON {
			printJSON(out, service.Failure("forecast", readiness.ErrorCode(), readiness.Message))
		} else {
			reportTextBlocked(errOut, readiness)
		}
		return readiness.ExitCode()
	}
	if !sources.CoursesAvailable {
		return fail(fmt.Errorf("未取得当前账号在修课程，请同步课程"))
	}
	if *selector == "" {
		if len(parts) > 0 || *manual != "" || *unknown != "" || *seq != "" {
			return fail(fmt.Errorf("假设分数需要指定 --course"))
		}
		rows := []forecastCourseView{}
		for _, c := range sources.Courses {
			rows = append(rows, forecastCourseInfo(c))
		}
		if *asJSON {
			printJSON(out, service.Envelope("forecast", map[string]any{"courses": rows, "scoresAvailable": sources.ScoresAvailable}))
			return store.ExitOK
		}
		renderHeader(out, "成绩试算 · 本学期课程")
		for _, c := range rows {
			out.Line(c.CourseID + " · " + c.Name + " · " + c.Assessment)
		}
		if len(rows) == 0 {
			out.Line("目前没有可试算课程。")
		}
		return store.ExitOK
	}
	candidates := []model.CurrentCourse{}
	selection := strings.TrimSpace(*selector)
	for _, c := range sources.Courses {
		if (c.CourseID == selection || c.CourseName == selection) && (*seq == "" || c.CourseSeq == *seq) {
			candidates = append(candidates, c)
		}
	}
	if len(candidates) != 1 {
		return fail(fmt.Errorf("未找到唯一课程，请核对课程号与课序号"))
	}
	course := candidates[0]
	assessment := academic.AssessmentParts(course.ExamWay)
	if len(assessment) == 0 {
		if len(parts) > 0 || *unknown != "" {
			return fail(fmt.Errorf("考核比例不完整；请使用 --total 填入假设总评"))
		}
	} else {
		if *manual != "" {
			return fail(fmt.Errorf("该课程具备完整考核比例，请填写 --part 项目=分数"))
		}
		labels := map[string]bool{}
		for _, p := range assessment {
			labels[p.Label] = true
		}
		for label := range parts {
			if !labels[label] {
				return fail(fmt.Errorf("未知考核项目 %q", label))
			}
		}
		if *unknown == "" {
			*unknown = assessment[len(assessment)-1].Label
			for _, p := range assessment {
				if strings.Contains(p.Label, "期末") || strings.Contains(p.Label, "卷面") {
					*unknown = p.Label
					break
				}
			}
		}
		if !labels[*unknown] {
			return fail(fmt.Errorf("未知反推项目 %q", *unknown))
		}
	}
	r := academic.GradeForecast(sources.Scores, course, map[string]string(parts), *manual, *target, *unknown)
	if !sources.ScoresAvailable {
		r.Projection = academic.GradeProjection{}
	}
	if *asJSON {
		printJSON(out, service.Envelope("forecast", map[string]any{"course": forecastCourseInfo(course), "total": r.Total, "point": r.Point,
			"targetNeed": r.TargetNeed, "target": *target, "unknown": *unknown, "projection": r.Projection, "scoresAvailable": sources.ScoresAvailable}))
		return store.ExitOK
	}
	renderHeader(out, "成绩试算 · "+course.CourseName)
	out.Line("假设分数 · 不修改真实成绩单")
	if course.ExamWay != "" {
		out.Line(course.ExamWay)
	}
	if len(assessment) == 0 && r.Total == nil {
		out.Line("考核比例不完整，请填入假设总评。")
	}
	for _, p := range assessment {
		out.Line(fmt.Sprintf("%s · %g%% · %s", p.Label, float64(p.Weight)/100, fallback(parts[p.Label], "待填写")))
	}
	if r.TargetNeed != nil {
		if *r.TargetNeed > 100 {
			out.Line("即使这一项满分，也达不到目标总评。")
		} else {
			out.Line(fmt.Sprintf("%s 至少 %d 分", *unknown, *r.TargetNeed))
		}
	}
	if r.Total != nil && r.Point != nil {
		out.Line(fmt.Sprintf("试算总评 %.2f 分 · 单科绩点 %.2f", *r.Total, *r.Point))
		if r.Projection.After != nil {
			out.Line(fmt.Sprintf("试算必修 GPA %.2f", *r.Projection.After))
			if r.Projection.Repeated {
				out.Line("已有课程按择优规则合并，学分不重复累加。")
			}
		} else if !sources.ScoresAvailable {
			out.Line("尚未取得成绩缓存，仅显示单科试算。")
		} else {
			out.Line("该课没有可计入的必修学分。")
		}
	}
	return store.ExitOK
}
