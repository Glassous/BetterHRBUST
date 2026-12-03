//go:build windows

package cli

import (
	"os"
	"strings"
	"unicode/utf16"

	"golang.org/x/sys/windows"
)

func openPrinter(file *os.File) *Printer {
	if file == nil {
		return &Printer{}
	}
	handle := windows.Handle(file.Fd())
	var mode uint32
	if handle != 0 && handle != windows.InvalidHandle && windows.GetConsoleMode(handle, &mode) == nil {
		return &Printer{
			console: func(text string) bool {
				return writeConsoleUTF16(handle, text)
			},
			pipe: file,
		}
	}
	return &Printer{pipe: file}
}

func writeConsoleUTF16(handle windows.Handle, text string) bool {
	normalized := strings.ReplaceAll(strings.ReplaceAll(text, "\r\n", "\n"), "\n", "\r\n")
	units := utf16.Encode([]rune(normalized))
	const maxChunk = 8192
	for offset := 0; offset < len(units); {
		end := offset + maxChunk
		if end > len(units) {
			end = len(units)
		}
		chunk := units[offset:end]
		var written uint32
		if err := windows.WriteConsole(handle, &chunk[0], uint32(len(chunk)), &written, nil); err != nil || written == 0 {
			return false
		}
		offset += int(written)
	}
	return true
}
