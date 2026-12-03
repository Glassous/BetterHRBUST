//go:build !windows

package cli

import "os"

func openPrinter(file *os.File) *Printer {
	if file == nil {
		return &Printer{}
	}
	return &Printer{pipe: file}
}
