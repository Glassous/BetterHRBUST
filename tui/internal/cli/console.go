package cli

import (
	"bytes"
	"io"
	"os"
	"sync"
)

// Printer 管理命令行标准输出/标准错误输出：
// Windows 交互式控制台自动走 UTF-16 WriteConsole，管道/重定向/Unix 直接输出 UTF-8。
type Printer struct {
	mu      sync.Mutex
	console func(string) bool
	pipe    io.Writer
}

// StdoutPrinter 返回面向标准输出的 Printer。
func StdoutPrinter() *Printer { return openPrinter(os.Stdout) }

// StderrPrinter 返回面向标准错误的 Printer。
func StderrPrinter() *Printer { return openPrinter(os.Stderr) }

// CapturePrinter 返回写入内存缓冲的 Printer（供单元测试断言排版）。
func CapturePrinter() (*Printer, *bytes.Buffer) {
	buf := &bytes.Buffer{}
	return &Printer{pipe: buf}, buf
}

// Write 输出原始文本。
func (p *Printer) Write(text string) {
	if text == "" {
		return
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.console != nil && p.console(text) {
		return
	}
	if p.pipe != nil {
		_, _ = io.WriteString(p.pipe, text)
	}
}

// Line 输出一行。
func (p *Printer) Line(text string) {
	p.Write(text)
	p.Write("\n")
}

// Blank 输出空行。
func (p *Printer) Blank() {
	p.Write("\n")
}
