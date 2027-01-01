// Package setupzip adds streaming Zstandard support to the installer's private ZIP.
// The public portable ZIP stays Deflate-compatible with Windows Explorer.
package setupzip

import (
	"archive/zip"
	"bufio"
	"io"

	"github.com/klauspost/compress/zstd"
)

const (
	// MethodZstd is the PKWARE APPNOTE ZIP compression method ID for Zstandard.
	MethodZstd    = 93
	ioBufferBytes = 256 * 1024
)

func NewReader(r io.ReaderAt, size int64) (*zip.Reader, error) {
	z, err := zip.NewReader(r, size)
	if err != nil {
		return nil, err
	}
	z.RegisterDecompressor(MethodZstd, func(r io.Reader) io.ReadCloser {
		// Buffer SectionReader reads so the decoder never issues tiny ReadAt calls,
		// and delay stream parsing until Read so a corrupt stream surfaces as an error.
		return &decoder{src: bufio.NewReaderSize(r, ioBufferBytes)}
	})
	return z, nil
}

type decoder struct {
	src    io.Reader
	stream *zstd.Decoder
}

func (d *decoder) Read(p []byte) (int, error) {
	if d.stream == nil {
		r, err := zstd.NewReader(d.src, zstd.WithDecoderConcurrency(1))
		if err != nil {
			return 0, err
		}
		d.stream = r
	}
	return d.stream.Read(p)
}

func (d *decoder) Close() error {
	if d.stream != nil {
		d.stream.Close()
		d.stream = nil
	}
	return nil
}
