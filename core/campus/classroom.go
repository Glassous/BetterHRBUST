package campus

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"golang.org/x/net/html"
)

// NamedOption 表示下拉框的文本键值选项。
type NamedOption struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// IntOption 表示下拉框的整数键值选项。
type IntOption struct {
	ID   int    `json:"id"`
	Name string `json:"name"`
}

// ClassroomQueryOptions 表示空教室查询页的级联筛选项。
type ClassroomQueryOptions struct {
	Areas     []NamedOption `json:"areas"`
	Buildings []NamedOption `json:"buildings"`
	Rooms     []NamedOption `json:"rooms"`
	Weeks     []IntOption   `json:"weeks"`
	Days      []IntOption   `json:"days"`
}

// ClassroomDaySchedule 表示单个星期的一栋楼占用情况（由 roomschedule_week.jsdo 解析）。
type ClassroomDaySchedule struct {
	Heading      string                   `json:"heading"`
	Semester     string                   `json:"semester"`
	BuildingName string                   `json:"buildingName"`
	Week         int                      `json:"week"`
	Day          int                      `json:"day"`
	Date         string                   `json:"date"`
	Rooms        []academic.ClassroomRoom `json:"rooms"`
}

// ClassroomWeekSchedule 表示整周聚合后的整栋教学楼占用与空闲汇总。
type ClassroomWeekSchedule struct {
	Semester     string                          `json:"semester"`
	BuildingName string                          `json:"buildingName"`
	Week         int                             `json:"week"`
	Days         []ClassroomDaySchedule          `json:"days"`
	Rooms        []academic.ClassroomRoom        `json:"rooms"`
	Summaries    []academic.ClassroomRoomSummary `json:"summaries"`
	FailedDays   []int                           `json:"failedDays,omitempty"`
	Errors       map[int]string                  `json:"errors,omitempty"`
}

const (
	classroomQueryPath = "teacher/teachresource/roomschedulequery.jsdo"
	classroomWeekPath  = "teacher/teachresource/roomschedule_week.jsdo"
)

var (
	classroomWeekdays     = []string{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}
	classroomWeekPattern  = regexp.MustCompile(`第\s*(\d+)\s*周`)
	classroomDayDateRegex = regexp.MustCompile(`(周[一二三四五六日])\s*[（(]\s*(\d{1,2}-\d{1,2})\s*[)）]`)
	classroomHeadStrip    = regexp.MustCompile(`\s*第\s*\d+\s*周[\s\S]*$`)
	classroomSemesterRe   = regexp.MustCompile(`^(\d{4}(?:-\d{4})?\s*(?:春|夏|秋|冬)?)(.*)$`)
	occupancySplitPattern = regexp.MustCompile(`(?:\r?\n|&#13;|\s{2,})`)
)

var classroomOccupancyColors = map[string]string{
	"#ff0000": "course",
	"#ff6600": "exam",
	"#006600": "other",
}

var classroomOccupancyLabels = map[string]string{
	"course":   "课程",
	"exam":     "考试",
	"other":    "其它",
	"occupied": "占用",
}

// ParseClassroomQueryOptions 解析教室查询页（roomschedulequery.jsdo）的教学区、教学楼、教室、周次、星期选项。
func ParseClassroomQueryOptions(rawHTML string) ClassroomQueryOptions {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return ClassroomQueryOptions{}
	}
	out := ClassroomQueryOptions{
		Areas:     readClassroomSelect(doc, "aid"),
		Buildings: readClassroomSelect(doc, "buildingid"),
		Rooms:     readClassroomSelect(doc, "room"),
		Weeks:     []IntOption{},
		Days:      []IntOption{},
	}
	for _, item := range readClassroomSelect(doc, "whichweek") {
		if id, err := strconv.Atoi(item.ID); err == nil && id > 0 {
			out.Weeks = append(out.Weeks, IntOption{ID: id, Name: item.Name})
		}
	}
	for _, item := range readClassroomSelect(doc, "week") {
		dayID := weekdayTextIndex(item.Name)
		if dayID == 0 {
			if parsed, err := strconv.Atoi(item.ID); err == nil {
				dayID = parsed
			}
		}
		if dayID >= 1 && dayID <= 7 {
			out.Days = append(out.Days, IntOption{ID: dayID, Name: item.Name})
		}
	}
	return out
}

func readClassroomSelect(doc *html.Node, name string) []NamedOption {
	selectNode := queryFirst(doc, fmt.Sprintf(`select[name="%s"]`, name))
	if selectNode == nil {
		return []NamedOption{}
	}
	options := make([]NamedOption, 0)
	for _, opt := range queryAll(selectNode, "option") {
		text := collapseSpace(nodeText(opt))
		val, hasVal := attrValue(opt, "value")
		id := strings.TrimSpace(val)
		if !hasVal {
			id = text
		}
		if id == "" || id == "-1" || strings.HasPrefix(text, "请选择") {
			continue
		}
		options = append(options, NamedOption{ID: id, Name: text})
	}
	return options
}

func weekdayTextIndex(text string) int {
	for idx, label := range classroomWeekdays {
		if label == text {
			return idx + 1
		}
	}
	return 0
}

// ParseClassroomDaySchedule 解析按周查询的单日整楼占用页（roomschedule_week.jsdo）。
func ParseClassroomDaySchedule(rawHTML string, fallbackDay int) ClassroomDaySchedule {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return ClassroomDaySchedule{Day: fallbackDay, Rooms: []academic.ClassroomRoom{}}
	}
	schedule := parseScheduleHeading(doc, fallbackDay)
	schedule.Rooms = []academic.ClassroomRoom{}

	table := queryFirst(doc, "table.infolist_tab")
	if table == nil {
		return schedule
	}
	effectiveDay := schedule.Day
	if effectiveDay == 0 {
		effectiveDay = fallbackDay
	}

	for _, row := range tableRows(table) {
		if len(childElementsByTag(row, "th")) > 0 {
			continue
		}
		cells := rowCells(row)
		if len(cells) < 7 {
			continue
		}
		name := collapseSpace(nodeText(cells[0]))
		if name == "" {
			continue
		}
		id := strings.TrimPrefix(strings.TrimSpace(attrOf(row, "id")), "tr")
		nested := queryFirst(cells[6], "table")
		schedule.Rooms = append(schedule.Rooms, academic.ClassroomRoom{
			ID:               id,
			Name:             name,
			Seats:            parseOptionalInt(collapseSpace(nodeText(cells[1]))),
			ScheduleCapacity: parseOptionalInt(collapseSpace(nodeText(cells[2]))),
			ExamCapacity:     parseOptionalInt(collapseSpace(nodeText(cells[3]))),
			DeskType:         collapseSpace(nodeText(cells[4])),
			RoomType:         collapseSpace(nodeText(cells[5])),
			Occupancy:        parseNestedOccupancy(nested, effectiveDay),
		})
	}
	return schedule
}

func parseScheduleHeading(doc *html.Node, fallbackDay int) ClassroomDaySchedule {
	heading := collapseSpace(nodeText(queryFirst(doc, "table#title td div")))
	week := 0
	if m := classroomWeekPattern.FindStringSubmatch(heading); len(m) == 2 {
		week, _ = strconv.Atoi(m[1])
	}
	day := 0
	date := ""
	if m := classroomDayDateRegex.FindStringSubmatch(heading); len(m) == 3 {
		day = weekdayTextIndex(m[1])
		date = m[2]
	}
	if day == 0 {
		day = fallbackDay
	}
	head := strings.TrimSpace(classroomHeadStrip.ReplaceAllString(heading, ""))
	semester := ""
	buildingName := head
	if m := classroomSemesterRe.FindStringSubmatch(head); len(m) == 3 {
		semester = strings.TrimSpace(m[1])
		buildingName = strings.TrimSpace(m[2])
	}
	return ClassroomDaySchedule{
		Heading:      heading,
		Semester:     semester,
		BuildingName: buildingName,
		Week:         week,
		Day:          day,
		Date:         date,
	}
}

func parseOptionalInt(text string) int {
	n, err := strconv.Atoi(strings.TrimSpace(text))
	if err != nil {
		return 0
	}
	return n
}

func parseNestedOccupancy(nested *html.Node, day int) []academic.ClassroomOccupancy {
	if nested == nil {
		return []academic.ClassroomOccupancy{}
	}
	rows := tableRows(nested)
	if len(rows) < 2 {
		return []academic.ClassroomOccupancy{}
	}
	cells := rowCells(rows[1])
	items := make([]academic.ClassroomOccupancy, 0)
	for idx, cell := range cells {
		occType := detectOccupancyType(cell)
		if occType == "" {
			continue
		}
		label := classroomOccupancyLabels[occType]
		if label == "" {
			label = "占用"
		}
		reason := parseOccupancyTitle(queryFirst(cell, "a[title]"))
		items = append(items, academic.ClassroomOccupancy{
			Day:    day,
			Start:  idx + 1,
			Span:   1,
			Type:   occType,
			Label:  label,
			Reason: reason,
		})
	}
	return items
}

func detectOccupancyType(cell *html.Node) string {
	if marker := queryFirst(cell, "font[color]"); marker != nil {
		color := strings.ToLower(strings.TrimSpace(attrOf(marker, "color")))
		if mapped, ok := classroomOccupancyColors[color]; ok {
			return mapped
		}
		return "occupied"
	}
	if collapseSpace(nodeText(cell)) == "" {
		return ""
	}
	return "occupied"
}

func parseOccupancyTitle(anchor *html.Node) string {
	if anchor == nil {
		return ""
	}
	title := attrOf(anchor, "title")
	if title == "" {
		return ""
	}
	rawParts := occupancySplitPattern.Split(title, -1)
	parts := make([]string, 0, len(rawParts))
	for _, raw := range rawParts {
		clean := collapseSpace(raw)
		if clean == "" || strings.HasPrefix(clean, "占用人") {
			continue
		}
		parts = append(parts, clean)
	}
	return strings.Join(parts, " · ")
}

// AggregateClassroomWeekSchedule 把 1~7 天单日整楼占用按教室合并，供 SummarizeClassrooms 统计整周。
func AggregateClassroomWeekSchedule(days []ClassroomDaySchedule) ([]academic.ClassroomRoom, ClassroomDaySchedule) {
	byKey := map[string]*academic.ClassroomRoom{}
	order := make([]string, 0)
	var meta ClassroomDaySchedule

	sorted := append([]ClassroomDaySchedule(nil), days...)
	sort.SliceStable(sorted, func(i, j int) bool {
		return sorted[i].Day < sorted[j].Day
	})

	for _, day := range sorted {
		if meta.Semester == "" && day.Semester != "" {
			meta.Semester = day.Semester
		}
		if meta.BuildingName == "" && day.BuildingName != "" {
			meta.BuildingName = day.BuildingName
		}
		if meta.Week == 0 && day.Week != 0 {
			meta.Week = day.Week
		}
		for _, room := range day.Rooms {
			key := room.ID
			if key == "" {
				key = room.Name
			}
			existing, ok := byKey[key]
			if !ok {
				copied := room
				copied.Occupancy = append([]academic.ClassroomOccupancy(nil), room.Occupancy...)
				byKey[key] = &copied
				order = append(order, key)
				continue
			}
			if existing.Seats == 0 && room.Seats > 0 {
				existing.Seats = room.Seats
			}
			if existing.ScheduleCapacity == 0 && room.ScheduleCapacity > 0 {
				existing.ScheduleCapacity = room.ScheduleCapacity
			}
			if existing.ExamCapacity == 0 && room.ExamCapacity > 0 {
				existing.ExamCapacity = room.ExamCapacity
			}
			if existing.DeskType == "" && room.DeskType != "" {
				existing.DeskType = room.DeskType
			}
			if existing.RoomType == "" && room.RoomType != "" {
				existing.RoomType = room.RoomType
			}
			existing.Occupancy = append(existing.Occupancy, room.Occupancy...)
		}
	}

	rooms := make([]academic.ClassroomRoom, 0, len(order))
	for _, key := range order {
		rooms = append(rooms, *byKey[key])
	}
	return rooms, meta
}

// ClassroomQueryOptions 拉取空教室查询页初始筛选项。
func (s *Service) ClassroomQueryOptions(ctx context.Context) (ClassroomQueryOptions, error) {
	resp, err := s.getPage(ctx, classroomQueryPath)
	if err != nil {
		return ClassroomQueryOptions{}, err
	}
	if err := checkUrupError(resp.HTML); err != nil {
		return ClassroomQueryOptions{}, err
	}
	return ParseClassroomQueryOptions(resp.HTML), nil
}

// ClassroomBuildings 选定教学区后拉取级联教学楼列表。
func (s *Service) ClassroomBuildings(ctx context.Context, aid string) (ClassroomQueryOptions, error) {
	return s.postClassroomQueryPage(ctx, aid, "-1", "-1")
}

// ClassroomRooms 选定教学楼后拉取级联教室列表。
func (s *Service) ClassroomRooms(ctx context.Context, aid, buildingID string) (ClassroomQueryOptions, error) {
	return s.postClassroomQueryPage(ctx, aid, buildingID, "-1")
}

func (s *Service) postClassroomQueryPage(ctx context.Context, aid, buildingID, room string) (ClassroomQueryOptions, error) {
	fields := []FormField{
		{Name: "aid", Value: defaultPlaceholder(aid, "-1")},
		{Name: "buildingid", Value: defaultPlaceholder(buildingID, "-1")},
		{Name: "room", Value: defaultPlaceholder(room, "-1")},
		{Name: "whichweek", Value: "-1"},
		{Name: "week", Value: "1"},
	}
	resp, err := s.postFormGBKPage(ctx, classroomQueryPath, fields, classroomQueryPath)
	if err != nil {
		return ClassroomQueryOptions{}, err
	}
	if err := checkUrupError(resp.HTML); err != nil {
		return ClassroomQueryOptions{}, err
	}
	return ParseClassroomQueryOptions(resp.HTML), nil
}

// ClassroomDaySchedule 拉取指定周、指定星期的整栋教学楼教室占用。
func (s *Service) ClassroomDaySchedule(
	ctx context.Context,
	aid string,
	buildingID string,
	week int,
	day int,
) (ClassroomDaySchedule, error) {
	fields := []FormField{
		{Name: "aid", Value: defaultPlaceholder(aid, "-1")},
		{Name: "buildingid", Value: defaultPlaceholder(buildingID, "-1")},
		{Name: "room", Value: "-1"},
		{Name: "whichweek", Value: strconv.Itoa(week)},
		{Name: "week", Value: strconv.Itoa(day)},
	}
	resp, err := s.postFormGBKPage(ctx, classroomWeekPath, fields, classroomQueryPath)
	if err != nil {
		return ClassroomDaySchedule{}, err
	}
	if err := checkUrupError(resp.HTML); err != nil {
		return ClassroomDaySchedule{}, err
	}
	return ParseClassroomDaySchedule(resp.HTML, day), nil
}

// ClassroomWeekSchedule 并发拉取第 week 周周一至周日（1~7）整楼占用，并聚合生成每周汇总。
func (s *Service) ClassroomWeekSchedule(
	ctx context.Context,
	aid string,
	buildingID string,
	week int,
) (ClassroomWeekSchedule, error) {
	if err := s.requireSession(); err != nil {
		return ClassroomWeekSchedule{}, err
	}

	type dayResult struct {
		day      int
		schedule ClassroomDaySchedule
		err      error
	}
	results := make([]dayResult, 7)
	var wg sync.WaitGroup
	for d := 1; d <= 7; d++ {
		wg.Add(1)
		go func(day int) {
			defer wg.Done()
			sched, err := s.ClassroomDaySchedule(ctx, aid, buildingID, week, day)
			results[day-1] = dayResult{day: day, schedule: sched, err: err}
		}(d)
	}
	wg.Wait()

	var (
		okDays     []ClassroomDaySchedule
		failedDays []int
		errMap     = map[int]string{}
		firstErr   error
	)
	for _, r := range results {
		if r.err != nil {
			if errors.Is(r.err, ErrSessionExpired) {
				return ClassroomWeekSchedule{}, ErrSessionExpired
			}
			if firstErr == nil {
				firstErr = r.err
			}
			failedDays = append(failedDays, r.day)
			errMap[r.day] = r.err.Error()
			continue
		}
		okDays = append(okDays, r.schedule)
	}
	if len(okDays) == 0 {
		if firstErr == nil {
			firstErr = fmt.Errorf("未拉取到第 %d 周教学楼占用数据", week)
		}
		return ClassroomWeekSchedule{}, firstErr
	}

	merged, meta := AggregateClassroomWeekSchedule(okDays)
	if meta.Week == 0 {
		meta.Week = week
	}
	if len(errMap) == 0 {
		errMap = nil
	}
	return ClassroomWeekSchedule{
		Semester:     meta.Semester,
		BuildingName: meta.BuildingName,
		Week:         meta.Week,
		Days:         okDays,
		Rooms:        merged,
		Summaries:    academic.SummarizeClassrooms(merged, academic.ClassroomScheduleOptions{}),
		FailedDays:   failedDays,
		Errors:       errMap,
	}, nil
}

func defaultPlaceholder(val, fallback string) string {
	trimmed := strings.TrimSpace(val)
	if trimmed == "" {
		return fallback
	}
	return trimmed
}
