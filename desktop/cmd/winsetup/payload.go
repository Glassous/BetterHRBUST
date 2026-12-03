//go:build windows

package main

import (
	"archive/zip"
	"encoding/binary"
	"errors"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"
)

const (
	payloadMagic  = "BHRBZIP1"
	payloadSuffix = 24 // magic(8) + offset(8) + size(8)
)

// payload 是追加在安装程序自身末尾的 zip 负载，内含三个程序与卸载器。
type payload struct {
	file *os.File
	zip  *zip.Reader
}

func openPayload() (*payload, error) {
	exe, err := os.Executable()
	if err != nil {
		return nil, err
	}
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
	trailer := make([]byte, payloadSuffix)
	if _, err := f.ReadAt(trailer, st.Size()-payloadSuffix); err != nil {
		f.Close()
		return nil, err
	}
	if string(trailer[:8]) != payloadMagic {
		f.Close()
		return nil, errors.New("安装包不完整：未找到内置负载")
	}
	offset := int64(binary.LittleEndian.Uint64(trailer[8:16]))
	size := int64(binary.LittleEndian.Uint64(trailer[16:24]))
	if offset <= 0 || size <= 0 || offset+size > st.Size() {
		f.Close()
		return nil, errors.New("安装包已损坏：内置负载长度异常")
	}
	zr, err := zip.NewReader(io.NewSectionReader(f, offset, size), size)
	if err != nil {
		f.Close()
		return nil, err
	}
	return &payload{file: f, zip: zr}, nil
}

// Close 释放安装包文件句柄。
func (p *payload) Close() {
	if p != nil && p.file != nil {
		_ = p.file.Close()
	}
}

// totalSize 返回负载解压后的总字节数，用于展示磁盘占用。
func (p *payload) totalSize() int64 {
	if p == nil {
		return 0
	}
	var total int64
	for _, f := range p.zip.File {
		total += int64(f.UncompressedSize64)
	}
	return total
}

// entry 按文件名（忽略 zip 内的目录前缀）查找负载条目。
func (p *payload) entry(name string) *zip.File {
	if p == nil {
		return nil
	}
	for _, f := range p.zip.File {
		if strings.EqualFold(filepath.Base(f.Name), name) {
			return f
		}
	}
	return nil
}

// extract 将指定条目写入目录 dir。
func (p *payload) extract(name, dir string) error {
	f := p.entry(name)
	if f == nil {
		return errors.New("安装包缺少文件：" + name)
	}
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	rc, err := f.Open()
	if err != nil {
		return err
	}
	defer rc.Close()

	dst := filepath.Join(dir, name)
	tmp := dst + ".new"
	out, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return err
	}
	if _, err := io.Copy(out, rc); err != nil {
		out.Close()
		_ = os.Remove(tmp)
		return err
	}
	if err := out.Close(); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	// 覆盖被占用的旧文件时，先删除再改名，避免出现「拒绝访问」；
	// 杀毒软件短暂扫描可能锁定文件，因此重试几次。
	var renameErr error
	for attempt := 0; attempt < 8; attempt++ {
		_ = os.Remove(dst)
		if renameErr = os.Rename(tmp, dst); renameErr == nil {
			return nil
		}
		time.Sleep(200 * time.Millisecond)
	}
	_ = os.Remove(tmp)
	return renameErr
}
