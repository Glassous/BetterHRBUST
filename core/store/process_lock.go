package store

import (
	"fmt"
	"os"
	"path/filepath"
	"time"
)

const (
	storageLockWait = 15 * time.Second
	storageLockPoll = 15 * time.Millisecond
)

func lockStorageFile(path string) (func(), error) {
	return lockStorageFileFor(path, storageLockWait)
}

// Lock a stable sidecar, not storage.json: an atomic rename replaces the latter's
// identity. Never unlink the sidecar after unlock; other processes may already
// hold an open handle to it. The kernel releases locks when a process exits.
func lockStorageFileFor(path string, wait time.Duration) (func(), error) {
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return nil, fmt.Errorf("无法创建本地缓存目录：%w", err)
	}
	lockPath := path + ".lock"
	f, err := os.OpenFile(lockPath, os.O_CREATE|os.O_RDWR, 0o600)
	if err != nil {
		return nil, fmt.Errorf("无法打开共享缓存写入锁：%w", err)
	}
	deadline := time.Now().Add(wait)
	for {
		acquired, err := tryStorageFileLock(f)
		if err != nil {
			_ = f.Close()
			return nil, fmt.Errorf("无法锁定共享缓存：%w", err)
		}
		if acquired {
			return func() {
				unlockStorageFile(f)
				// Closing the descriptor releases the kernel lock even if an
				// explicit unlock was interrupted.
				_ = f.Close()
			}, nil
		}
		remaining := time.Until(deadline)
		if remaining <= 0 {
			_ = f.Close()
			return nil, fmt.Errorf("其他 BetterHRBUST 进程正在写入共享缓存，请稍后重试")
		}
		time.Sleep(min(remaining, storageLockPoll))
	}
}
