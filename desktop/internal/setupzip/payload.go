package setupzip

import (
	"archive/zip"
	"bufio"
	"bytes"
	"encoding/binary"
	"errors"
	"io"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const (
	payloadMagic  = "BHRBZIP2"
	removeMagic   = "BHRBREM2"
	Uninstaller   = "Uninstall.exe"
	payloadSuffix = 24 // magic(8) + offset(8) + size(8)
)

var renameBackoff = [...]time.Duration{
	50 * time.Millisecond,
	100 * time.Millisecond,
	150 * time.Millisecond,
	200 * time.Millisecond,
	250 * time.Millisecond,
	300 * time.Millisecond,
	300 * time.Millisecond,
	300 * time.Millisecond,
}

// Both roles share the same executable prefix. The installer carries a ZIP
// after the prefix. Only the installed uninstaller has a removal trailer.
type Payload struct {
	file   *os.File
	prefix int64
	zip    *zip.Reader
}

func trailer(magic string, offset, size int64) []byte {
	data := binary.LittleEndian.AppendUint64([]byte(magic), uint64(offset))
	return binary.LittleEndian.AppendUint64(data, uint64(size))
}

func InstallerTrailer(offset, size int64) []byte { return trailer(payloadMagic, offset, size) }

func (p *Payload) IsUninstaller() bool { return p != nil && p.zip == nil }

func Open(exe string) (*Payload, error) {
	f, err := os.Open(exe)
	if err != nil {
		return nil, err
	}
	st, err := f.Stat()
	if err != nil {
		f.Close()
		return nil, err
	}
	if st.Size() < payloadSuffix {
		f.Close()
		return nil, errors.New("安装包不完整：缺少内置负载")
	}
	tr := make([]byte, payloadSuffix)
	if _, err := f.ReadAt(tr, st.Size()-payloadSuffix); err != nil {
		f.Close()
		return nil, err
	}
	offset := int64(binary.LittleEndian.Uint64(tr[8:16]))
	size := int64(binary.LittleEndian.Uint64(tr[16:24]))
	if string(tr[:8]) == removeMagic && size == 0 && offset > 0 &&
		offset == st.Size()-payloadSuffix && strings.EqualFold(filepath.Base(exe), Uninstaller) {
		return &Payload{file: f, prefix: offset}, nil
	}
	if string(tr[:8]) != payloadMagic {
		f.Close()
		return nil, errors.New("安装包不完整：未找到内置负载")
	}
	if offset <= 0 || size <= 0 || offset > st.Size()-payloadSuffix || size != st.Size()-payloadSuffix-offset {
		f.Close()
		return nil, errors.New("安装包已损坏：内置负载长度异常")
	}
	zr, err := NewReader(io.NewSectionReader(f, offset, size), size)
	if err != nil {
		f.Close()
		return nil, err
	}
	return &Payload{file: f, prefix: offset, zip: zr}, nil
}

// Close 释放安装包文件句柄。
func (p *Payload) Close() {
	if p != nil && p.file != nil {
		_ = p.file.Close()
	}
}

// TotalSize 返回负载解压后的总字节数，用于展示磁盘占用。
func (p *Payload) TotalSize(terminal bool) int64 {
	if p == nil || p.zip == nil {
		return 0
	}
	total := p.prefix + payloadSuffix
	for _, f := range p.zip.File {
		if !terminal && f.Name == "Terminal.exe" {
			continue
		}
		total += int64(f.UncompressedSize64)
	}
	return total
}

// entry 按文件名（忽略 zip 内的目录前缀）查找负载条目。
func (p *Payload) entry(name string) *zip.File {
	if p == nil || p.zip == nil {
		return nil
	}
	for _, f := range p.zip.File {
		if strings.EqualFold(filepath.Base(f.Name), name) {
			return f
		}
	}
	return nil
}

// Extract 将指定条目写入目录 dir。
func (p *Payload) Extract(name, dir string) error {
	return p.extractWithProgress(name, dir, nil)
}

func (p *Payload) extractWithProgress(name, dir string, onBytes func(int64)) error {
	if p == nil || p.IsUninstaller() {
		return errors.New("缺少安装负载")
	}
	if name == Uninstaller {
		// Copy only the executable, never the ZIP or the installer's trailer.
		prefix := io.NewSectionReader(p.file, 0, p.prefix)
		role := bytes.NewReader(trailer(removeMagic, p.prefix, 0))
		return writeFile(dir, name, wrapProgress(io.MultiReader(prefix, role), onBytes))
	}
	source := name
	if name == "BetterHRBUSTCLI.exe" || name == "BetterHRBUSTTUI.exe" {
		source = "Terminal.exe"
	}
	f := p.entry(source)
	if f == nil {
		return errors.New("安装包缺少文件：" + name)
	}
	rc, err := f.Open()
	if err != nil {
		return err
	}
	defer rc.Close()
	return writeFile(dir, name, wrapProgress(rc, onBytes))
}

type progressReader struct {
	r       io.Reader
	onBytes func(int64)
}

func wrapProgress(r io.Reader, onBytes func(int64)) io.Reader {
	if onBytes == nil {
		return r
	}
	return &progressReader{r: r, onBytes: onBytes}
}

func (pr *progressReader) Read(p []byte) (int, error) {
	n, err := pr.r.Read(p)
	if n > 0 {
		pr.onBytes(int64(n))
	}
	return n, err
}

func writeFile(dir, name string, rc io.Reader) error {
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}

	dst := filepath.Join(dir, name)
	out, err := os.CreateTemp(dir, ".betterhrbust-*.new")
	if err != nil {
		return err
	}
	tmp := out.Name()
	bw := bufio.NewWriterSize(out, ioBufferBytes)
	buf := make([]byte, ioBufferBytes)
	if _, err := io.CopyBuffer(bw, rc, buf); err != nil {
		out.Close()
		_ = os.Remove(tmp)
		return err
	}
	if err := bw.Flush(); err != nil {
		out.Close()
		_ = os.Remove(tmp)
		return err
	}
	if err := out.Close(); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	// 覆盖被占用的旧文件时，先删除再改名，避免出现「拒绝访问」；
	// 杀毒软件短暂扫描可能锁定文件，因此按递增退避重试几次。
	var renameErr error
	for _, delay := range renameBackoff {
		_ = os.Remove(dst)
		if renameErr = os.Rename(tmp, dst); renameErr == nil {
			return nil
		}
		time.Sleep(delay)
	}
	_ = os.Remove(tmp)
	return renameErr
}

// InstallTerminals keeps both entry points independently selectable. Hard links
// share disk blocks on NTFS. Other filesystems get a second verified copy.
func (p *Payload) InstallTerminals(dir string, cli, tui bool) error {
	return p.installTerminalsWithProgress(dir, cli, tui, nil)
}

func (p *Payload) installTerminalsWithProgress(dir string, cli, tui bool, onBytes func(int64)) error {
	const c = "BetterHRBUSTCLI.exe"
	const t = "BetterHRBUSTTUI.exe"
	if cli {
		if err := p.extractWithProgress(c, dir, onBytes); err != nil {
			return err
		}
	} else {
		_ = os.Remove(filepath.Join(dir, c))
	}
	target := filepath.Join(dir, t)
	if !tui {
		_ = os.Remove(target)
		return nil
	}
	if cli {
		_ = os.Remove(target)
		if os.Link(filepath.Join(dir, c), target) == nil {
			return nil
		}
	}
	return p.extractWithProgress(t, dir, onBytes)
}

// InstallFiles 并发解压并写入桌面主程序、可选终端入口与卸载程序，并按累计字节回调进度。
func (p *Payload) InstallFiles(dir string, cli, tui bool, onProgress func(written, total int64)) error {
	if p == nil || p.IsUninstaller() {
		return errors.New("缺少安装负载")
	}
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}

	total := p.TotalSize(cli || tui)
	var (
		written      atomic.Int64
		progressMu   sync.Mutex
		lastReported int64
		onBytes      func(int64)
	)
	if onProgress != nil && total > 0 {
		onBytes = func(n int64) {
			cur := written.Add(n)
			if cur > total {
				cur = total
			}
			progressMu.Lock()
			if cur > lastReported {
				lastReported = cur
				onProgress(cur, total)
			}
			progressMu.Unlock()
		}
	}

	var (
		wg       sync.WaitGroup
		mu       sync.Mutex
		firstErr error
	)
	recordErr := func(err error) {
		if err == nil {
			return
		}
		mu.Lock()
		if firstErr == nil {
			firstErr = err
		}
		mu.Unlock()
	}

	tasks := []func() error{
		func() error { return p.extractWithProgress("BetterHRBUST.exe", dir, onBytes) },
		func() error { return p.installTerminalsWithProgress(dir, cli, tui, onBytes) },
		func() error { return p.extractWithProgress(Uninstaller, dir, onBytes) },
	}
	wg.Add(len(tasks))
	for _, fn := range tasks {
		go func(run func() error) {
			defer wg.Done()
			recordErr(run())
		}(fn)
	}
	wg.Wait()
	if firstErr != nil {
		return firstErr
	}
	if onProgress != nil && total > 0 {
		onProgress(total, total)
	}
	return nil
}

// Verify runs at build time, using the installer's own decoder and ZIP CRC checks.
func (p *Payload) Verify() error {
	buf := make([]byte, ioBufferBytes)
	for _, name := range []string{"BetterHRBUST.exe", "Terminal.exe"} {
		f := p.entry(name)
		if f == nil || f.UncompressedSize64 == 0 {
			return errors.New("安装包缺少文件：" + name)
		}
		r, err := f.Open()
		if err != nil {
			return err
		}
		_, err = io.CopyBuffer(io.Discard, r, buf)
		r.Close()
		if err != nil {
			return err
		}
	}
	return nil
}
