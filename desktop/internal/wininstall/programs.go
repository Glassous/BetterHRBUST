package wininstall

import (
	"errors"
	"os"
	"path/filepath"
)

const AppName = "BetterHRBUST"

// RemovePrograms removes only installed executables. The installation directory
// may also contain unrelated files, especially when /D was used.
func RemovePrograms(dir string) error {
	for _, suffix := range []string{".exe", "CLI.exe", "TUI.exe"} {
		path := filepath.Join(dir, AppName+suffix)
		st, err := os.Lstat(path)
		if errors.Is(err, os.ErrNotExist) {
			continue
		}
		if err != nil {
			return err
		}
		if !st.Mode().IsRegular() {
			return errors.New("安装文件类型异常：" + path)
		}
		if err := os.Remove(path); err != nil && !errors.Is(err, os.ErrNotExist) {
			return err
		}
	}
	return nil
}
