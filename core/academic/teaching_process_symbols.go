package academic

import (
	"sort"
	"strings"
	"unicode"
)

// ProcessUnknownKey 表示未在符号字典中收录的字形语义 key。
const ProcessUnknownKey = "unknown"

// UndocumentedProcessGlyphs 是原表出现过但图例未说明的字形白名单。
var UndocumentedProcessGlyphs = []string{"♥", "❉", "[1]"}

// ProcessGroupOrder 是图例与分组展示的固定顺序。
var ProcessGroupOrder = []string{"theory", "design", "practice", "exam", "ceremony", "break", "idle", "unknown"}

// ProcessSymbolGroup 描述阶段大类分组。
type ProcessSymbolGroup struct {
	Group string `json:"group"`
	Label string `json:"label"`
	Hue   *int   `json:"hue"`
}

// ProcessSymbolMeta 描述一个教学进程符号语义项。
type ProcessSymbolMeta struct {
	Key    string   `json:"key"`
	Label  string   `json:"label"`
	Short  string   `json:"short"`
	Group  string   `json:"group"`
	Hue    *int     `json:"hue,omitempty"`
	Glyphs []string `json:"glyphs"`
}

// ProcessSymbolPart 是单个周单元格拆解后的一个语义分段。
type ProcessSymbolPart struct {
	Key   string `json:"key"`
	Label string `json:"label"`
	Short string `json:"short"`
	Group string `json:"group"`
	Note  string `json:"note"`
}

// ProcessParsedCell 是单元格字形解析结果。
type ProcessParsedCell struct {
	Parts   []ProcessSymbolPart `json:"parts"`
	Unknown []string            `json:"unknown"`
}

// ProcessLegendSymbol 是图例中的一个符号条目。
type ProcessLegendSymbol struct {
	Key   string `json:"key"`
	Label string `json:"label"`
	Glyph string `json:"glyph"`
}

// ProcessLegendGroup 是按大类聚合的图例组。
type ProcessLegendGroup struct {
	Group   string                `json:"group"`
	Label   string                `json:"label"`
	Hue     *int                  `json:"hue"`
	Symbols []ProcessLegendSymbol `json:"symbols"`
}

func intPtr(v int) *int { return &v }

var processSymbolGroupsMap = map[string]ProcessSymbolGroup{
	"theory":   {Group: "theory", Label: "理论教学", Hue: intPtr(214)},
	"design":   {Group: "design", Label: "设计与论文", Hue: intPtr(268)},
	"practice": {Group: "practice", Label: "实习与实践", Hue: intPtr(158)},
	"exam":     {Group: "exam", Label: "考试", Hue: intPtr(352)},
	"ceremony": {Group: "ceremony", Label: "入学与毕业教育", Hue: intPtr(38)},
	"break":    {Group: "break", Label: "假期与节假日", Hue: nil},
	"idle":     {Group: "idle", Label: "常规教学", Hue: nil},
	"unknown":  {Group: "unknown", Label: "未收录符号", Hue: nil},
}

// processSymbolOrder 保持与前端 SYMBOL_DICT 一致的固定定义顺序。
var processSymbolOrder = []ProcessSymbolMeta{
	{Key: "theory", Label: "理论教学", Short: "理论教学", Group: "theory", Glyphs: []string{"□", "口"}},
	{Key: "courseDesign", Label: "课程设计", Short: "课程设计", Group: "design", Glyphs: []string{"※"}},
	{Key: "thesis", Label: "毕业设计", Short: "毕业设计", Group: "design", Glyphs: []string{"﹡", "＊", "*"}},
	{Key: "yearDesign", Label: "学年设计（论文）", Short: "学年设计", Group: "design", Glyphs: []string{"■"}},
	{Key: "research", Label: "科研训练", Short: "科研训练", Group: "practice", Hue: intPtr(152), Glyphs: []string{"::", "²", "§"}},
	{Key: "cognition", Label: "认识实习", Short: "认识实习", Group: "practice", Hue: intPtr(176), Glyphs: []string{"©"}},
	{Key: "eePractice", Label: "电工电子实习", Short: "电工电子实习", Group: "practice", Hue: intPtr(188), Glyphs: []string{"Ä", "◆"}},
	{Key: "computer", Label: "计算机实践", Short: "计算机实践", Group: "practice", Hue: intPtr(191), Glyphs: []string{"#", "﹟", "＃"}},
	{Key: "metalwork", Label: "金工实习/工程训练", Short: "工程训练", Group: "practice", Hue: intPtr(163), Glyphs: []string{"╳", "Ⅹ", "X"}},
	{Key: "production", Label: "生产实习", Short: "生产实习", Group: "practice", Hue: intPtr(145), Glyphs: []string{"△"}},
	{Key: "enrollment", Label: "入学教育", Short: "入学教育", Group: "ceremony", Glyphs: []string{"○"}},
	{Key: "exam", Label: "考试", Short: "考试", Group: "exam", Glyphs: []string{"：", ":"}},
	{Key: "military", Label: "军训", Short: "军训", Group: "ceremony", Glyphs: []string{"★", "☆"}},
	{Key: "graduation", Label: "毕业教育", Short: "毕业教育", Group: "ceremony", Glyphs: []string{"＋", "+"}},
	{Key: "vacation", Label: "假期", Short: "假期", Group: "break", Glyphs: []string{"＝", "="}},
	{Key: "idle", Label: "常规教学", Short: "常规教学", Group: "idle", Glyphs: []string{"—", "－", "-", "–"}},
	{Key: "sports", Label: "运动会、节假日", Short: "运动会/节假日", Group: "break", Glyphs: []string{"∨", "V"}},
	{Key: "offCampus", Label: "外地教学", Short: "外地教学", Group: "practice", Hue: intPtr(190), Glyphs: []string{"⊙"}},
	{Key: "skills", Label: "技能训练", Short: "技能训练", Group: "practice", Hue: intPtr(184), Glyphs: []string{"◎"}},
	{Key: "coursePractice", Label: "课程实践", Short: "课程实践", Group: "practice", Hue: intPtr(168), Glyphs: []string{"▲"}},
	{Key: "majorIntern", Label: "专业实习", Short: "专业实习", Group: "practice", Hue: intPtr(158), Glyphs: []string{"◇"}},
	{Key: "majorPractice", Label: "专业实践", Short: "专业实践", Group: "practice", Hue: intPtr(180), Glyphs: []string{"∮"}},
	{Key: "language", Label: "语言实践", Short: "语言实践", Group: "practice", Hue: intPtr(170), Glyphs: []string{"¤"}},
	{Key: "comprehensive", Label: "综合实践（自主学习）", Short: "综合实践", Group: "practice", Hue: intPtr(172), Glyphs: []string{"⊕"}},
	{Key: "innovation", Label: "创新创业实践", Short: "创新创业实践", Group: "practice", Hue: intPtr(136), Glyphs: []string{"∞"}},
}

type glyphEntry struct {
	glyph string
	key   string
}

var (
	processSymbolDict  map[string]ProcessSymbolMeta
	processGlyphIndex  []glyphEntry
	processUnknownMeta = ProcessSymbolMeta{Key: ProcessUnknownKey, Label: "未收录符号", Short: "未收录", Group: "unknown"}
)

func init() {
	processSymbolDict = make(map[string]ProcessSymbolMeta, len(processSymbolOrder))
	for _, meta := range processSymbolOrder {
		processSymbolDict[meta.Key] = meta
		for _, glyph := range meta.Glyphs {
			processGlyphIndex = append(processGlyphIndex, glyphEntry{glyph: glyph, key: meta.Key})
		}
	}
	// 多字符字形优先匹配（如 "::" 先于 ":"）。
	sort.SliceStable(processGlyphIndex, func(i, j int) bool {
		return len([]rune(processGlyphIndex[i].glyph)) > len([]rune(processGlyphIndex[j].glyph))
	})
}

// ProcessGroupMeta 返回阶段大类的元信息。
func ProcessGroupMeta(group string) ProcessSymbolGroup {
	if meta, ok := processSymbolGroupsMap[group]; ok {
		return meta
	}
	return processSymbolGroupsMap[ProcessUnknownKey]
}

// ProcessSymbolLookup 返回单个符号语义定义。
func ProcessSymbolLookup(key string) (ProcessSymbolMeta, bool) {
	meta, ok := processSymbolDict[key]
	return meta, ok
}

// ProcessStageHue 返回某阶段语义项对应的 HSL 色相（中性分组返回 false）。
func ProcessStageHue(group, key string) (int, bool) {
	if meta, ok := processSymbolDict[key]; ok && meta.Hue != nil {
		return *meta.Hue, true
	}
	gm := ProcessGroupMeta(group)
	if gm.Hue != nil {
		return *gm.Hue, true
	}
	return 0, false
}

func normalizeProcessCellText(raw string) string {
	var b strings.Builder
	b.Grow(len(raw))
	for _, r := range raw {
		if unicode.IsSpace(r) || r == '\u00a0' || r == '\u3000' {
			continue
		}
		if r == '／' {
			b.WriteByte('/')
			continue
		}
		b.WriteRune(r)
	}
	return b.String()
}

func makeProcessPart(key, note string) ProcessSymbolPart {
	if key == ProcessUnknownKey {
		label := note
		if label == "" {
			label = processUnknownMeta.Label
		}
		short := note
		if short == "" {
			short = processUnknownMeta.Short
		}
		return ProcessSymbolPart{
			Key:   ProcessUnknownKey,
			Label: label,
			Short: short,
			Group: processUnknownMeta.Group,
			Note:  "",
		}
	}
	meta, ok := processSymbolDict[key]
	if !ok {
		meta = processUnknownMeta
	}
	short := meta.Short
	if short == "" {
		short = meta.Label
	}
	return ProcessSymbolPart{
		Key:   key,
		Label: meta.Label,
		Short: short,
		Group: meta.Group,
		Note:  note,
	}
}

func matchProcessGlyph(text string) (glyphEntry, bool) {
	for _, item := range processGlyphIndex {
		if strings.HasPrefix(text, item.glyph) {
			return item, true
		}
	}
	return glyphEntry{}, false
}

func trimEnclosingParens(s string) string {
	runes := []rune(s)
	start := 0
	for start < len(runes) && (runes[start] == '（' || runes[start] == '(') {
		start++
	}
	end := len(runes)
	for end > start && (runes[end-1] == '）' || runes[end-1] == ')') {
		end--
	}
	return string(runes[start:end])
}

func parseProcessSegment(rawSegment string) []ProcessSymbolPart {
	text := trimEnclosingParens(rawSegment)
	if text == "" {
		return nil
	}

	var parts []ProcessSymbolPart
	var buffer strings.Builder
	flush := func() {
		if buffer.Len() == 0 {
			return
		}
		if len(parts) > 0 {
			parts[len(parts)-1].Note += buffer.String()
		} else {
			parts = append(parts, makeProcessPart(ProcessUnknownKey, buffer.String()))
		}
		buffer.Reset()
	}

	rest := text
	for len(rest) > 0 {
		if matched, ok := matchProcessGlyph(rest); ok {
			flush()
			parts = append(parts, makeProcessPart(matched.key, ""))
			rest = rest[len(matched.glyph):]
			continue
		}
		for _, r := range rest {
			buffer.WriteRune(r)
			rest = rest[len(string(r)):]
			break
		}
	}
	flush()
	return parts
}

// ParseProcessCell 解析本科教学进程表单个周单元格的字形。
func ParseProcessCell(raw string) ProcessParsedCell {
	text := normalizeProcessCellText(raw)
	if text == "" {
		return ProcessParsedCell{}
	}

	rawSegments := strings.Split(text, "/")
	segments := make([]string, 0, 3)
	for _, seg := range rawSegments {
		if len(segments) >= 3 {
			segments[2] += "/" + seg
		} else {
			segments = append(segments, seg)
		}
	}

	var parts []ProcessSymbolPart
	var unknown []string
	for _, seg := range segments {
		parsed := parseProcessSegment(seg)
		if len(parsed) == 0 {
			parts = append(parts, makeProcessPart("idle", ""))
			continue
		}
		for _, part := range parsed {
			if part.Key == ProcessUnknownKey {
				unknown = append(unknown, part.Label)
			}
			parts = append(parts, part)
		}
	}
	return ProcessParsedCell{Parts: parts, Unknown: unknown}
}

// ProcessCellParts 返回某一周的有效分段；空单元格按「常规教学」处理。
func ProcessCellParts(raw string) []ProcessSymbolPart {
	parsed := ParseProcessCell(raw)
	if len(parsed.Parts) > 0 {
		return parsed.Parts
	}
	return []ProcessSymbolPart{makeProcessPart("idle", "")}
}

// ProcessLegendGroups 按大类聚合图例条目（不含 unknown）。
func ProcessLegendGroups() []ProcessLegendGroup {
	groups := make([]ProcessLegendGroup, 0, len(ProcessGroupOrder)-1)
	for _, groupKey := range ProcessGroupOrder {
		if groupKey == ProcessUnknownKey {
			continue
		}
		meta := ProcessGroupMeta(groupKey)
		var symbols []ProcessLegendSymbol
		for _, sym := range processSymbolOrder {
			if sym.Group != groupKey || len(sym.Glyphs) == 0 {
				continue
			}
			symbols = append(symbols, ProcessLegendSymbol{
				Key:   sym.Key,
				Label: sym.Label,
				Glyph: sym.Glyphs[0],
			})
		}
		groups = append(groups, ProcessLegendGroup{
			Group:   groupKey,
			Label:   meta.Label,
			Hue:     meta.Hue,
			Symbols: symbols,
		})
	}
	return groups
}
