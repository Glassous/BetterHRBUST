package app

import (
	"bytes"
	"context"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo/ui"
)

// ElectiveUIState 持有桌面端选课中心的状态。
type ElectiveUIState struct {
	Loading       bool
	RefreshingCap bool
	Error         string
	Banner        string
	Tab           int // 0=待选, 1=已选, 2=课组与规则, 3=全校开课

	Overview   *campus.ElectiveOverview
	Dataset    *campus.ElectiveDataset
	Capacities map[string]campus.ElectiveCapacity

	Query        string
	GroupFilter  string // ""=全部 | A/B/C/D/E
	OpenOnly     bool
	HideConflict bool
	IncludeTaken bool

	Staged         []campus.ElectiveCourse
	SubmitOpen     bool
	Submitting     bool
	CaptchaBytes   []byte
	CaptchaBitmap  *ui.Bitmap
	CaptchaInput   string
	DropTarget     *campus.ElectiveFinishedCourse
	Catalog        campus.ElectiveCatalogResult
	CatalogQuery   string
	CatalogDepID   string
	CatalogLoading bool
}

// ElectiveCandidates 返回当前筛选条件前的全部候选课程（已应用原站限制）。
func (s *State) ElectiveCandidates() []campus.ElectiveCourse {
	e := &s.Elective
	if e.Overview == nil || e.Overview.Meta.State != campus.ElectiveStateOpen || e.Dataset == nil {
		return nil
	}
	prop := 2
	sgid := ""
	if len(e.Overview.Meta.OpenTabs) > 0 {
		prop = e.Overview.Meta.OpenTabs[0].Prop
		sgid = e.Overview.Meta.OpenTabs[0].SGID
	}
	return campus.FilterElectiveCourses(e.Dataset, e.Overview.Meta, prop, sgid, e.Overview.SelectedCIDs, e.IncludeTaken)
}

// ElectiveConflictsFor 返回某门候选课与当前课表缓存及暂存单之间的冲突。
func (s *State) ElectiveConflictsFor(c campus.ElectiveCourse) []academic.ElectiveConflict {
	input := electiveCourseToAcademic(c)
	staged := make([]academic.ElectiveCourseInput, 0, len(s.Elective.Staged))
	for _, st := range s.Elective.Staged {
		if st.EPID != c.EPID {
			staged = append(staged, electiveCourseToAcademic(st))
		}
	}
	return academic.DetectElectiveConflicts(input, s.Snapshot.Timetable(false).Cells, staged)
}

func electiveCourseToAcademic(c campus.ElectiveCourse) academic.ElectiveCourseInput {
	slots := make([]academic.ElectiveSlotInput, 0, len(c.Arrangements))
	for _, a := range c.Arrangements {
		d := academic.ParseElectiveWeekday(a.Weeks)
		sec := academic.ParseElectiveSection(a.SectionName)
		if d > 0 && sec > 0 {
			slots = append(slots, academic.ElectiveSlotInput{
				Day:          d,
				SectionIndex: sec,
				Weeks:        a.HourDist,
				Room:         a.RoomName,
			})
		}
	}
	return academic.ElectiveCourseInput{
		EPID:             c.EPID,
		CourseCode:       c.PCourseID,
		CourseName:       c.CourseName,
		Prop:             c.Prop,
		Credit:           c.Credit,
		AreaID:           c.AreaID,
		HasCapacity:      c.HasCapacity,
		RemainCapability: c.RemainCapability,
		AlreadyTaken:     c.AlreadyTaken,
		Slots:            slots,
	}
}

func (s *State) runElectiveAsync(fn func()) {
	if s.runAsync != nil {
		s.runAsync(fn)
		return
	}
	go fn()
}

// FetchElectiveAll 拉取选课概览、静态数据集与实时容量。
func (s *State) FetchElectiveAll() {
	if s.DisableIO || s.Elective.Loading || s.Campus == nil {
		return
	}
	s.Elective.Loading = true
	s.Elective.Error = ""
	svc := s.Campus
	s.runElectiveAsync(func() {
		ov, err := svc.ElectiveOverview(context.Background())
		if err != nil {
			s.Dispatch(func() {
				s.Elective.Loading = false
				s.Elective.Overview = &ov
				s.Elective.Error = err.Error()
			})
			return
		}
		if ov.Meta.State != campus.ElectiveStateOpen {
			cat, _ := svc.ElectiveCourseCatalog(context.Background(), "", "", 1, 20)
			s.Dispatch(func() {
				s.Elective.Loading = false
				s.Elective.Overview = &ov
				s.Elective.Catalog = cat
				if ov.Meta.State == campus.ElectiveStateClosed {
					s.Elective.Tab = 3
				}
			})
			return
		}
		ds, _ := svc.ElectiveLoadDataset(context.Background(), ov.Meta)
		prop := 2
		sgid := ""
		if len(ov.Meta.OpenTabs) > 0 {
			prop = ov.Meta.OpenTabs[0].Prop
			sgid = ov.Meta.OpenTabs[0].SGID
		}
		filtered := campus.FilterElectiveCourses(ds, ov.Meta, prop, sgid, ov.SelectedCIDs, false)
		epids := make([]string, 0, len(filtered))
		for _, c := range filtered {
			epids = append(epids, c.EPID)
		}
		caps, _ := svc.ElectiveRefreshCapacity(context.Background(), epids)
		s.Dispatch(func() {
			s.Elective.Loading = false
			s.Elective.Overview = &ov
			s.Elective.Dataset = ds
			s.Elective.Capacities = caps
		})
	})
}

// RefreshElectiveCapacity 仅刷新实时课容量。
func (s *State) RefreshElectiveCapacity() {
	if s.DisableIO || s.Elective.RefreshingCap || s.Campus == nil {
		return
	}
	cands := s.ElectiveCandidates()
	if len(cands) == 0 {
		return
	}
	epids := make([]string, 0, len(cands))
	for _, c := range cands {
		epids = append(epids, c.EPID)
	}
	s.Elective.RefreshingCap = true
	svc := s.Campus
	s.runElectiveAsync(func() {
		caps, err := svc.ElectiveRefreshCapacity(context.Background(), epids)
		s.Dispatch(func() {
			s.Elective.RefreshingCap = false
			if err != nil {
				s.Elective.Error = err.Error()
				return
			}
			s.Elective.Capacities = caps
			s.Elective.Banner = fmt.Sprintf("已刷新实时余量（返回 %d / %d 门）", len(caps), len(epids))
		})
	})
}

// SearchElectiveCatalog 查询全校开课列表。
func (s *State) SearchElectiveCatalog(page int) {
	if s.DisableIO || s.Elective.CatalogLoading || s.Campus == nil {
		return
	}
	depID := s.Elective.CatalogDepID
	if depID == "" {
		depID = "1"
	}
	kw := s.Elective.CatalogQuery
	s.Elective.CatalogLoading = true
	svc := s.Campus
	s.runElectiveAsync(func() {
		res, err := svc.ElectiveCourseCatalog(context.Background(), depID, kw, page, 20)
		s.Dispatch(func() {
			s.Elective.CatalogLoading = false
			if err != nil {
				s.Elective.Error = err.Error()
				return
			}
			s.Elective.Catalog = res
		})
	})
}

// ToggleElectiveStage 加入或移出暂存选课单。
func (s *State) ToggleElectiveStage(c campus.ElectiveCourse) {
	for i, st := range s.Elective.Staged {
		if st.EPID == c.EPID {
			s.Elective.Staged = append(s.Elective.Staged[:i], s.Elective.Staged[i+1:]...)
			return
		}
	}
	maxN := 1
	if s.Elective.Overview != nil && s.Elective.Overview.Meta.BatchMaxNum > 0 {
		maxN = s.Elective.Overview.Meta.BatchMaxNum
	}
	if len(s.Elective.Staged) >= maxN {
		s.Elective.Error = fmt.Sprintf("超过单次批量上限（最多 %d 门）", maxN)
		return
	}
	s.Elective.Error = ""
	s.Elective.Staged = append(s.Elective.Staged, c)
}

// RefreshElectiveCaptcha 拉取选课验证码图片。
func (s *State) RefreshElectiveCaptcha() {
	if s.DisableIO || s.Campus == nil {
		return
	}
	svc := s.Campus
	s.runElectiveAsync(func() {
		raw, _, err := svc.ElectiveCaptcha(context.Background())
		var bmp *ui.Bitmap
		if err == nil && len(raw) > 0 {
			if img, _, dErr := image.Decode(bytes.NewReader(raw)); dErr == nil {
				bmp = ui.NewBitmap(img)
			}
		}
		s.Dispatch(func() {
			if err != nil {
				s.Elective.Error = err.Error()
				return
			}
			s.Elective.CaptchaBytes = raw
			s.Elective.CaptchaBitmap = bmp
		})
	})
}

// SubmitElectiveStaged 单次提交暂存选课单（绝不自动重试）。
func (s *State) SubmitElectiveStaged() {
	if s.DisableIO || s.Elective.Submitting || len(s.Elective.Staged) == 0 || s.Campus == nil {
		return
	}
	epids := make([]string, 0, len(s.Elective.Staged))
	for _, c := range s.Elective.Staged {
		epids = append(epids, c.EPID)
	}
	needCap := true
	if s.Elective.Overview != nil {
		needCap = s.Elective.Overview.Meta.CaptchaRequired
	}
	code := strings.TrimSpace(s.Elective.CaptchaInput)
	if needCap && code == "" {
		s.Elective.Error = "请输入验证码"
		return
	}
	s.Elective.Submitting = true
	svc := s.Campus
	s.runElectiveAsync(func() {
		res, err := svc.ElectiveAdd(context.Background(), epids, code, needCap)
		s.Dispatch(func() {
			s.Elective.Submitting = false
			if err != nil {
				s.Elective.Error = err.Error()
				return
			}
			s.Elective.SubmitOpen = false
			if len(res.Items) > 0 {
				var parts []string
				for _, it := range res.Items {
					label := it.CourseName
					if label == "" {
						label = it.EPID
					}
					parts = append(parts, fmt.Sprintf("%s：%s", label, it.Message))
				}
				s.Elective.Banner = strings.Join(parts, "；")
			} else {
				s.Elective.Banner = res.Message
			}
			if res.Status == 0 {
				s.Elective.Staged = nil
				s.FetchElectiveAll()
			}
		})
	})
}

// DropElectiveCourse 单次提交退课请求。
func (s *State) DropElectiveCourse(course campus.ElectiveFinishedCourse) {
	if s.DisableIO || s.Campus == nil {
		return
	}
	s.Elective.DropTarget = nil
	svc := s.Campus
	s.runElectiveAsync(func() {
		res, err := svc.ElectiveDrop(context.Background(), course.EPID, course.ScoreID)
		s.Dispatch(func() {
			if err != nil {
				s.Elective.Error = err.Error()
				return
			}
			s.Elective.Banner = res.Message
			if res.Status == 0 {
				s.FetchElectiveAll()
			}
		})
	})
}
