package academic

import (
	"regexp"
	"sort"
	"strconv"
	"strings"
	"unicode"

	"golang.org/x/text/unicode/norm"

	"github.com/Glassous/BetterHRBUST/core/model"
)

var (
	classSplitRe   = regexp.MustCompile(`^([^\d]*)(\d{2})(.*)$`)
	classYearRe    = regexp.MustCompile(`(?:19|20)\d{2}`)
	classTwoDigits = regexp.MustCompile(`\d{2}`)
	classShortNums = regexp.MustCompile(`\d{1,2}`)
	classDigitsRe  = regexp.MustCompile(`\d+`)
)

// ParsedClassName 是从教学进程表缩写中拆解出的结构化字段。
type ParsedClassName struct {
	Abbr    string `json:"abbr"`
	Grade   string `json:"grade"`
	Numbers []int  `json:"numbers"`
}

// ClassCandidate 是教学进程表中可供匹配的候选班级。
type ClassCandidate struct {
	Name         string `json:"name"`
	Campus       string `json:"campus"`
	Hours        int    `json:"hours,omitempty"`
	PatternIndex int    `json:"patternIndex,omitempty"`
}

// ClassMatch 是班级推测结果。Confident 为 true 才建议默认选中（仍由用户确认）。
type ClassMatch struct {
	Name      string `json:"name"`
	Campus    string `json:"campus"`
	Score     int    `json:"score"`
	Margin    int    `json:"margin"`
	Confident bool   `json:"confident"`
}

// NormalizeClassName 对班级名执行 NFKC 规范化、去除空白/分隔符并小写化。
func NormalizeClassName(raw string) string {
	nfkc := norm.NFKC.String(raw)
	var b strings.Builder
	b.Grow(len(nfkc))
	for _, r := range nfkc {
		if unicode.IsSpace(r) || r == '\u00a0' || r == '\u3000' {
			continue
		}
		switch r {
		case '·', '、', ',', '，':
			continue
		}
		b.WriteRune(unicode.ToLower(r))
	}
	return b.String()
}

// ParseClassName 拆出班级缩写、两位年级与班号列表，如「材型23（1-4）」→ {Abbr:"材型", Grade:"23", Numbers:[1,4]}。
func ParseClassName(raw string) ParsedClassName {
	text := NormalizeClassName(raw)
	matched := classSplitRe.FindStringSubmatch(text)
	if matched == nil {
		return ParsedClassName{Abbr: text}
	}
	numStrings := classDigitsRe.FindAllString(matched[3], -1)
	numbers := make([]int, 0, len(numStrings))
	for _, s := range numStrings {
		if v, err := strconv.Atoi(s); err == nil {
			numbers = append(numbers, v)
		}
	}
	return ParsedClassName{
		Abbr:    matched[1],
		Grade:   matched[2],
		Numbers: numbers,
	}
}

func trimClassYear(text string) string {
	return classYearRe.ReplaceAllString(text, "")
}

// ProfileGrade 提取学籍档案里的两位年级（优先 grade 字段，其次班级名里的两位年级）。
func ProfileGrade(profile model.Profile) string {
	if four := classYearRe.FindString(profile.Grade); four != "" {
		return four[2:]
	}
	trimmed := trimClassYear(NormalizeClassName(profile.ClassName))
	return classTwoDigits.FindString(trimmed)
}

// ProfileClassNumber 提取学籍档案班级名中的班号（排除年级数字）。
func ProfileClassNumber(profile model.Profile) int {
	trimmed := trimClassYear(NormalizeClassName(profile.ClassName))
	grade := ProfileGrade(profile)
	gradeNum, hasGrade := -1, false
	if grade != "" {
		if parsed, err := strconv.Atoi(grade); err == nil {
			gradeNum = parsed
			hasGrade = true
		}
	}
	rawNums := classShortNums.FindAllString(trimmed, -1)
	values := make([]int, 0, len(rawNums))
	for idx, s := range rawNums {
		val, err := strconv.Atoi(s)
		if err != nil {
			continue
		}
		if idx == 0 && hasGrade && val == gradeNum {
			continue
		}
		values = append(values, val)
	}
	if len(values) == 0 {
		return 0
	}
	return values[len(values)-1]
}

func commonRunePrefixLength(left, right string) int {
	lr := []rune(left)
	rr := []rune(right)
	index := 0
	for index < len(lr) && index < len(rr) && lr[index] == rr[index] {
		index++
	}
	return index
}

func sharedRuneCount(left, right string) int {
	pool := make(map[rune]bool)
	for _, r := range right {
		pool[r] = true
	}
	seen := make(map[rune]bool)
	count := 0
	for _, r := range left {
		if seen[r] {
			continue
		}
		seen[r] = true
		if pool[r] {
			count++
		}
	}
	return count
}

func isHanRune(r rune) bool {
	return r >= 0x4e00 && r <= 0x9fff
}

// ScoreClassMatch 计算候选班级名与学籍档案的匹配评分（0..100）。
func ScoreClassMatch(profile model.Profile, name string) int {
	className := NormalizeClassName(profile.ClassName)
	target := NormalizeClassName(name)
	if className != "" && className == target {
		return 100
	}

	candidate := ParseClassName(name)
	majorKey := NormalizeClassName(profile.Major)
	grade := ProfileGrade(profile)
	prefix := commonRunePrefixLength(candidate.Abbr, majorKey)
	overlap := sharedRuneCount(candidate.Abbr, majorKey)

	missing := 0
	if majorKey != "" {
		majorPool := make(map[rune]bool)
		for _, r := range majorKey {
			majorPool[r] = true
		}
		seenAbbr := make(map[rune]bool)
		for _, r := range candidate.Abbr {
			if !isHanRune(r) || seenAbbr[r] {
				continue
			}
			seenAbbr[r] = true
			if !majorPool[r] {
				missing++
			}
		}
	}

	score := 0
	if grade != "" && candidate.Grade != "" {
		if grade == candidate.Grade {
			score += 35
		} else {
			score -= 40
		}
	}
	prefixBonus := prefix * 5
	if prefixBonus > 25 {
		prefixBonus = 25
	}
	score += prefixBonus

	if (prefix > 0 || overlap > 0) && len(candidate.Numbers) > 0 {
		classNumber := ProfileClassNumber(profile)
		if classNumber > 0 {
			from := candidate.Numbers[0]
			to := from
			if len(candidate.Numbers) > 1 {
				to = candidate.Numbers[1]
			}
			if classNumber >= from && classNumber <= to {
				score += 20
			} else {
				score -= 5
			}
		}
	}

	overlapBonus := overlap * 2
	if overlapBonus > 10 {
		overlapBonus = 10
	}
	score += overlapBonus

	missingPenalty := missing * 9
	if missingPenalty > 18 {
		missingPenalty = 18
	}
	score -= missingPenalty

	if score < 0 {
		return 0
	}
	if score > 100 {
		return 100
	}
	return score
}

// PickBestClass 在候选中挑选最可能的班级；无档案或候选为空时返回 false。
func PickBestClass(profile *model.Profile, candidates []ClassCandidate) (ClassMatch, bool) {
	if profile == nil || len(candidates) == 0 {
		return ClassMatch{}, false
	}
	if strings.TrimSpace(profile.ClassName) == "" &&
		strings.TrimSpace(profile.Major) == "" &&
		strings.TrimSpace(profile.Grade) == "" {
		return ClassMatch{}, false
	}

	type scoredItem struct {
		candidate ClassCandidate
		score     int
	}
	scored := make([]scoredItem, 0, len(candidates))
	for _, cand := range candidates {
		scored = append(scored, scoredItem{
			candidate: cand,
			score:     ScoreClassMatch(*profile, cand.Name),
		})
	}
	sort.SliceStable(scored, func(i, j int) bool {
		return scored[i].score > scored[j].score
	})

	best := scored[0]
	secondScore := 0
	if len(scored) > 1 {
		secondScore = scored[1].score
	}
	margin := best.score - secondScore
	return ClassMatch{
		Name:      best.candidate.Name,
		Campus:    best.candidate.Campus,
		Score:     best.score,
		Margin:    margin,
		Confident: best.score >= 60 && margin >= 10,
	}, true
}

// SemesterClassCandidates 从指定学期的所有校区提取候选班级列表。
func SemesterClassCandidates(semester ProcessSemester) []ClassCandidate {
	var candidates []ClassCandidate
	for _, campus := range semester.Campuses {
		for _, cls := range campus.Classes {
			candidates = append(candidates, ClassCandidate{
				Name:         cls.Name,
				Campus:       campus.Name,
				Hours:        cls.Hours,
				PatternIndex: cls.PatternIndex,
			})
		}
	}
	return candidates
}
