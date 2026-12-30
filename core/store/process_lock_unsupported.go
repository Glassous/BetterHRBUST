//go:build !windows && !linux && !darwin && !freebsd && !netbsd && !openbsd && !dragonfly && !solaris

package store

import (
	"errors"
	"os"
)

func tryStorageFileLock(_ *os.File) (bool, error) {
	// A platform that cannot acquire a process lock must not silently perform
	// an unsafe read-modify-write transaction.
	return false, errors.New("当前系统不支持共享缓存文件锁")
}

func unlockStorageFile(_ *os.File) {}
