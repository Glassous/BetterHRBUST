package cli

import (
	"math"
	"strings"
	"unicode"

	"github.com/Glassous/BetterHRBUST/core/academic"
)

// PadEnd 右补空格到指定显示宽度。
func PadEnd(text string, width int) string {
	current := academic.DisplayWidth(text)
	if current >= width {
		return text
	}
	return text + strings.Repeat(" ", width-current)
}

// Wrap 按显示宽度折行（中英混排按字符边界断开，不切开半个汉字）。
func Wrap(text string, width int) []string {
	if width < 8 {
		width = 8
	}
	var lines []string
	var current strings.Builder
	currentWidth := 0

	for _, r := range text {
		if r == '\n' {
			lines = append(lines, current.String())
			current.Reset()
			currentWidth = 0
			continue
		}
		w := academic.CharWidth(r)
		if currentWidth+w > width {
			lines = append(lines, current.String())
			current.Reset()
			currentWidth = 0
		}
		current.WriteRune(r)
		currentWidth += w
	}
	if current.Len() > 0 {
		lines = append(lines, current.String())
	}
	if len(lines) == 0 {
		lines = append(lines, "")
	}
	return lines
}

// Table 是极简空格对齐表格：列宽取各列最大显示宽度，表头下用 ASCII `-` 分隔。
// 不用 Unicode `─`，因为它在部分 CJK 终端里占 2 列会破坏对齐。
type Table struct {
	headers    []string
	rows       [][]string
	rightAlign map[int]bool
	maxWidths  map[int]int
	indent     int
}

// NewTable 创建一张表格。
func NewTable(headers ...string) *Table {
	return &Table{
		headers:    headers,
		rightAlign: make(map[int]bool),
		maxWidths:  make(map[int]int),
	}
}

// RightAlign 指定需要右对齐的列序号（分数、学分等数值列）。
func (t *Table) RightAlign(cols ...int) *Table {
	for _, col := range cols {
		t.rightAlign[col] = true
	}
	return t
}

// MaxWidth 限制某列最大显示宽度，超出部分以 `..` 截断。
func (t *Table) MaxWidth(col, width int) *Table {
	if col >= 0 && width > 0 {
		t.maxWidths[col] = width
	}
	return t
}

// Indent 设置整张表格的左侧缩进空格数。
func (t *Table) Indent(spaces int) *Table {
	if spaces >= 0 {
		t.indent = spaces
	}
	return t
}

// Push 添加一行记录。
func (t *Table) Push(row ...string) {
	t.rows = append(t.rows, row)
}

func (t *Table) cell(row []string, index int) string {
	raw := ""
	if index < len(row) {
		raw = row[index]
	}
	if limit, ok := t.maxWidths[index]; ok && limit > 0 {
		return academic.Truncate(raw, limit)
	}
	return raw
}

// Render 将表格写入输出句柄。
func (t *Table) Render(out *Printer) {
	cols := len(t.headers)
	if cols == 0 {
		return
	}
	widths := make([]int, cols)
	for i, h := range t.headers {
		widths[i] = academic.DisplayWidth(h)
	}
	rows := make([][]string, len(t.rows))
	for rIdx, row := range t.rows {
		formatted := make([]string, cols)
		for cIdx := 0; cIdx < cols; cIdx++ {
			cell := t.cell(row, cIdx)
			formatted[cIdx] = cell
			if w := academic.DisplayWidth(cell); w > widths[cIdx] {
				widths[cIdx] = w
			}
		}
		rows[rIdx] = formatted
	}

	indent := strings.Repeat(" ", t.indent)

	headerCells := make([]string, cols)
	sepCells := make([]string, cols)
	for i, h := range t.headers {
		headerCells[i] = PadEnd(academic.Truncate(h, widths[i]), widths[i])
		sepCells[i] = strings.Repeat("-", widths[i])
	}
	out.Line(indent + strings.TrimRightFunc(strings.Join(headerCells, "  "), unicode.IsSpace))
	out.Line(indent + strings.Join(sepCells, "  "))

	for _, row := range rows {
		cells := make([]string, cols)
		for i := 0; i < cols; i++ {
			cell := row[i]
			if t.rightAlign[i] {
				fill := widths[i] - academic.DisplayWidth(cell)
				if fill < 0 {
					fill = 0
				}
				cells[i] = strings.Repeat(" ", fill) + cell
			} else {
				cells[i] = PadEnd(cell, widths[i])
			}
		}
		out.Line(indent + strings.TrimRightFunc(strings.Join(cells, "  "), unicode.IsSpace))
	}
}

// Pair 表示键值块的一对文本。
type Pair struct {
	Label string
	Value string
}

// KV 输出对齐的键值块。
func KV(out *Printer, pairs []Pair, labelWidth int) {
	for _, pair := range pairs {
		out.Line("  " + PadEnd(pair.Label, labelWidth) + "  " + pair.Value)
	}
}

// ProgressBar 输出 ASCII 进度条（`#` 已完成、`-` 未完成）。
func ProgressBar(earned, required float64, width int) string {
	if width <= 0 {
		return ""
	}
	if required <= 0 {
		return strings.Repeat("-", width)
	}
	ratio := earned / required
	if ratio < 0 {
		ratio = 0
	} else if ratio > 1 {
		ratio = 1
	}
	filled := int(math.Round(ratio * float64(width)))
	if filled > width {
		filled = width
	}
	return strings.Repeat("#", filled) + strings.Repeat("-", width-filled)
}
