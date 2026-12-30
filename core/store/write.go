package store

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// 缓存写回。
//
// 到这里之前，终端界面一直是 `storage.json` 的纯读者；接入"在终端里登录并同步"
// 之后它必须成为写者，规则如下：
//
//  1. **合并写**：跨进程锁住读-改-写全过程，只改自己负责的键，其余键原样保留；
//  2. **原子替换**：先写 `storage.json.tmp` 再改名，与图形界面的写盘方式一致，
//     崩溃不会留下半截文件；
//  3. **不碰损坏文件**：文件存在但解析不了时报错让人去修，而不是覆盖掉现场；
//  4. **同步正在运行的图形界面**：若本地服务在线（127.0.0.1:1950…），
//     把改动同时推给它的 `/__app/storage` 端点，图形界面的内存镜像因此不会
//     在下一次写入时把我们刚写的数据覆盖掉。

// StorageFileName 是共享缓存文件名。
const StorageFileName = "storage.json"

// Patch 是一次合并写：Set 写入、Delete 删除。
type Patch struct {
	Set    map[string]string
	Delete []string
}

// Empty 表示没有任何改动。
func (p Patch) Empty() bool { return len(p.Set) == 0 && len(p.Delete) == 0 }

// WriteReport 是写回结果。
type WriteReport struct {
	// Written 是写入 / 删除的键数。
	Written int
	// Path 是缓存文件路径。
	Path string
	// BridgePort 非 0 表示改动已推送给运行中的图形界面。
	BridgePort int
	// BridgeError 非空表示推送图形界面失败（文件本身已写好）。
	BridgeError string
}

// Writer 是 `storage.json` 的合并写实现。
type Writer struct {
	dir string
	// ports 是图形界面本地服务的候选端口；nil 表示使用生产端口段。
	ports []int
	// bridge 缓存一次探测结果，避免每次同步都扫九个端口。
	bridgeMu  sync.Mutex
	bridge    *bridge
	bridgedAt time.Time
}

// NewWriter 构造写入器。
func NewWriter(dir string) *Writer { return &Writer{dir: dir} }

// Apply 把改动合并写回缓存，并在图形界面在线时同步给它。
func (w *Writer) Apply(patch Patch) (WriteReport, error) {
	path := filepath.Join(w.dir, StorageFileName)
	if patch.Empty() {
		return WriteReport{Path: path}, nil
	}
	unlock, err := lockStorageFile(path)
	if err != nil {
		return WriteReport{Path: path}, err
	}
	defer unlock()
	return w.applyLocked(patch)
}

func (w *Writer) applyLocked(patch Patch) (WriteReport, error) {
	path := filepath.Join(w.dir, StorageFileName)
	report := WriteReport{Path: path}
	if patch.Empty() {
		return report, nil
	}

	raw, err := readRawMap(path)
	if err != nil {
		return report, err
	}
	written := 0
	if _, establishesTerm := patch.Set[model.KeyAcademicTerm]; establishesTerm {
		if _, alreadyCaptured := raw[model.KeyLegacyOverrideOwner]; !alreadyCaptured {
			// Capture before replacing the old profile. An unknown legacy owner remains unknown.
			previous := model.NewFromPairs(w.dir, raw).Profile()
			owner := model.AcademicOverrideOwner(previous.StudentNumber, previous.InternalID)
			sets := make(map[string]string, len(patch.Set)+1)
			for k, v := range patch.Set {
				sets[k] = v
			}
			sets[model.KeyLegacyOverrideOwner] = owner
			patch.Set = sets
		}
	}
	for key, value := range patch.Set {
		raw[key] = value
		written++
	}
	for _, key := range patch.Delete {
		if _, exists := raw[key]; exists {
			delete(raw, key)
			written++
		}
	}

	if err := writeRawMap(path, raw); err != nil {
		return report, err
	}
	report.Written = written

	// 图形界面在线时把改动推过去：它持有内存镜像，否则下一次写入会把
	// 终端刚写的数据覆盖掉。
	if bridged := w.bridgeFor(); bridged != nil {
		report.BridgePort = bridged.port
		if err := bridged.push(patch); err != nil {
			report.BridgeError = err.Error()
		}
	}
	return report, nil
}

// bridgeFor 返回可用的图形界面桥，未运行时返回 nil。
//
// 结果缓存 10 秒：一次同步会调用 Apply 一次，但连续手动刷新时
// 没必要每次都扫一遍端口。
func (w *Writer) bridgeFor() *bridge {
	w.bridgeMu.Lock()
	defer w.bridgeMu.Unlock()
	if w.bridge != nil && time.Since(w.bridgedAt) < 10*time.Second {
		return w.bridge
	}
	w.bridge = detectBridge(w.dir, w.ports)
	w.bridgedAt = time.Now()
	if w.bridge == nil {
		// 明确记下"这次没有"，避免 nil 判定被缓存逻辑绕过
		w.bridgedAt = time.Time{}
	}
	return w.bridge
}

// readRawMap 读取缓存文件的键值表。
//
// 文件不存在视为空表；存在但解析失败返回错误（绝不覆盖现场）。
func readRawMap(path string) (map[string]string, error) {
	read, err := readWithRetry(path)
	if err != nil {
		if errors.Is(err, fs.ErrNotExist) {
			return map[string]string{}, nil
		}
		return nil, fmt.Errorf("无法读取本地缓存：%w", err)
	}
	raw, err := decodeRawStorage(read.content)
	if err != nil {
		return nil, fmt.Errorf(
			"本地缓存无法解析（%w）：为避免覆盖现场，本次未写回。请先在图形界面刷新一次以重建缓存", err)
	}
	return raw, nil
}

// boundedStorageWriter prevents a merge from writing a cache too large for
// ReadSnapshot. The temporary file is discarded if the encoder hits this cap.
type boundedStorageWriter struct {
	writer    io.Writer
	remaining int
}

func (w *boundedStorageWriter) Write(data []byte) (int, error) {
	if len(data) > w.remaining {
		return 0, errStorageTooLarge
	}
	n, err := w.writer.Write(data)
	w.remaining -= n
	return n, err
}

// writeRawMap 原子写回缓存文件（使用唯一临时文件 + 重试，避免 Windows 并发/杀毒锁文件失败）。
func writeRawMap(path string, raw map[string]string) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return fmt.Errorf("无法创建数据目录：%w", err)
	}
	tmpFile, err := os.CreateTemp(dir, "storage.json.*.tmp")
	if err != nil {
		return fmt.Errorf("无法创建临时缓存文件：%w", err)
	}
	tmp := tmpFile.Name()
	defer os.Remove(tmp)
	// Encode directly to the temporary file instead of retaining a second
	// full encoded copy; successful writes and reads use the same byte cap.
	encoder := json.NewEncoder(&boundedStorageWriter{writer: tmpFile, remaining: MaxStorageBytes})
	encoder.SetEscapeHTML(false)
	if err := encoder.Encode(raw); err != nil {
		_ = tmpFile.Close()
		return fmt.Errorf("无法编码或写入本地缓存：%w", err)
	}
	if err := tmpFile.Close(); err != nil {
		return fmt.Errorf("无法关闭临时缓存文件：%w", err)
	}
	_ = os.Chmod(tmp, 0o600)

	var renameErr error
	for attempt := 0; attempt < 6; attempt++ {
		renameErr = os.Rename(tmp, path)
		if renameErr == nil {
			return nil
		}
		time.Sleep(time.Duration(attempt+1) * 15 * time.Millisecond)
	}
	return fmt.Errorf("无法替换本地缓存：%w", renameErr)
}
