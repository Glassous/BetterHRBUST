package store

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// MaxStorageBytes 是允许解析的 `storage.json` 上限。
//
// 真实缓存（四年成绩 + 五个学期课表 + 全部公告）约 1–2 MB；
// 32 MB 足以容纳任何合理数据，同时挡住"文件被替换成别的东西"这种事故。
const MaxStorageBytes = 32 << 20

// readRetryDelay 是共享冲突后的重试间隔。
// 图形界面写文件是 tmp + rename，理论上不会读到半截文件；
// 但 Windows 上杀毒软件短暂锁住文件很常见，重试一次能省掉一整类误报。
const readRetryDelay = 50 * time.Millisecond

// ReadSnapshot 读取数据目录下的 `storage.json`，返回只读快照。
//
// 契约（与 Rust 的 `storage::read_snapshot` 一致，且更宽容）：
//   - 文件不存在 → 空快照，不视为错误（未登录不等于文件坏了）；
//   - 文件存在但读不出（权限 / 共享冲突）→ 记 LoadError，重试一次；
//   - 内容为空或只有 BOM → 空快照；
//   - 超过 MaxStorageBytes → 记 LoadError；
//   - JSON 损坏 → 记 LoadError，**绝不重命名、删除或重建文件**。
func ReadSnapshot(dir string) *model.Snapshot {
	path := filepath.Join(dir, StorageFileName)
	read, err := readWithRetry(path)
	if err != nil {
		if errors.Is(err, fs.ErrNotExist) {
			// 未登录：目录和文件都还没建立。这是正常状态。
			return model.New(dir, path, false, "", 0, nil)
		}
		if errors.Is(err, errStorageTooLarge) {
			return model.New(dir, path, true, fmt.Sprintf(
				"本地数据文件过大（%s，超过 %s 上限）：请确认该文件确实是 BetterHRBUST 的缓存，或到图形界面刷新一次",
				humanSize(read.size), humanSize(MaxStorageBytes),
			), read.size, nil)
		}
		return model.New(dir, path, read.exists, fmt.Sprintf(
			"无法读取本地数据文件（%v）。请确认文件权限，或在 BetterHRBUST 图形界面刷新一次", err,
		), read.size, nil)
	}

	raw, err := decodeRawStorage(read.content)
	if err != nil {
		return model.New(dir, path, true, fmt.Sprintf(
			"无法解析本地数据文件（%v）。请在 BetterHRBUST 图形界面刷新一次以重建缓存", err,
		), read.size, nil)
	}
	return model.New(dir, path, true, "", read.size, raw)
}

var (
	errStorageTooLarge   = errors.New("本地缓存文件过大")
	errStorageNotRegular = errors.New("本地缓存不是普通文件")
)

type storageRead struct {
	content []byte
	size    int64
	exists  bool
}

// readStorageOnce checks the path before opening it, then checks the opened
// file again. A concurrent rename or file growth must not bypass the cap.
func readStorageOnce(path string) (storageRead, error) {
	info, err := os.Stat(path)
	if err != nil {
		return storageRead{}, err
	}
	result := storageRead{size: info.Size(), exists: !info.IsDir()}
	if !info.Mode().IsRegular() {
		return result, errStorageNotRegular
	}
	if result.size > MaxStorageBytes {
		return result, errStorageTooLarge
	}

	file, err := os.Open(path)
	if err != nil {
		return result, err
	}
	defer file.Close()
	info, err = file.Stat()
	if err != nil {
		return result, err
	}
	result.size = info.Size()
	if !info.Mode().IsRegular() {
		return result, errStorageNotRegular
	}
	if result.size > MaxStorageBytes {
		return result, errStorageTooLarge
	}
	content, size, err := readStorageContents(file, result.size)
	result.size = size
	if err != nil {
		return result, err
	}
	result.content = content
	return result, nil
}

// readStorageContents bounds the actual bytes read, regardless of the size hint.
func readStorageContents(reader io.Reader, sizeHint int64) ([]byte, int64, error) {
	if sizeHint > MaxStorageBytes {
		return nil, sizeHint, errStorageTooLarge
	}
	// Preallocate for a stable ordinary cache without the repeated reallocations
	// of io.ReadAll, but never trust the size to cap the actual read.
	buf := bytes.NewBuffer(make([]byte, 0, int(max(0, sizeHint))+bytes.MinRead))
	size, err := io.Copy(buf, io.LimitReader(reader, MaxStorageBytes+1))
	if err != nil {
		return nil, size, err
	}
	if size > MaxStorageBytes {
		return nil, size, errStorageTooLarge
	}
	return buf.Bytes(), size, nil
}

// decodeRawStorage shares the exact BOM, empty-file and JSON semantics
// between snapshot readers and writers without converting the full file twice.
func decodeRawStorage(content []byte) (map[string]string, error) {
	text := bytes.TrimSpace(bytes.TrimPrefix(content, []byte("\ufeff")))
	raw := map[string]string{}
	if len(text) > 0 {
		if err := json.Unmarshal(text, &raw); err != nil {
			return nil, err
		}
	}
	if raw == nil {
		raw = map[string]string{}
	}
	return raw, nil
}

// readWithRetry 读文件，遇到共享冲突之类的临时错误重试多次。
func readWithRetry(path string) (storageRead, error) {
	var result storageRead
	var err error
	for attempt := 0; attempt < 5; attempt++ {
		result, err = readStorageOnce(path)
		if err == nil || errors.Is(err, fs.ErrNotExist) || errors.Is(err, errStorageTooLarge) || errors.Is(err, errStorageNotRegular) {
			return result, err
		}
		if attempt < 4 {
			time.Sleep(readRetryDelay)
		}
	}
	return result, err
}

// SidecarFiles 返回可能存在的残留文件（诊断用，只报告不处理）。
//
// `storage.json.tmp` 是原子写的中间文件，`storage.json.corrupt` 是图形界面
// 解析失败后留下的备份。终端界面**不得**清理它们：那是图形界面的职责，
// 而且 `.corrupt` 往往是用户找回数据的唯一线索。
func SidecarFiles(dir string) []string {
	var found []string
	for _, name := range []string{"storage.json.tmp", "storage.json.corrupt"} {
		path := filepath.Join(dir, name)
		if info, err := os.Stat(path); err == nil && !info.IsDir() {
			found = append(found, fmt.Sprintf("%s（%s）", name, humanSize(info.Size())))
		}
	}
	return found
}

// EncodeSnapshot 把键值表重新编码成 `storage.json` 的字节形式，仅用于测试与诊断导出。
func EncodeSnapshot(raw map[string]string) ([]byte, error) {
	buffer := &bytes.Buffer{}
	encoder := json.NewEncoder(buffer)
	encoder.SetEscapeHTML(false)
	encoder.SetIndent("", "  ")
	if err := encoder.Encode(raw); err != nil {
		return nil, err
	}
	return buffer.Bytes(), nil
}

// humanSize 把字节数转成人类可读形式。
func humanSize(size int64) string {
	const unit = 1024.0
	value := float64(size)
	switch {
	case value < unit:
		return fmt.Sprintf("%d B", size)
	case value < unit*unit:
		return fmt.Sprintf("%.1f KB", value/unit)
	default:
		return fmt.Sprintf("%.1f MB", value/(unit*unit))
	}
}
