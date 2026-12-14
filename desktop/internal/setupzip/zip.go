// Package setupzip adds streaming XZ support to the installer's private ZIP.
// The public portable ZIP stays Deflate-compatible with Windows Explorer.
package setupzip

import (
	"archive/zip"
	"io"

	"github.com/ulikunitz/xz"
)

const MethodXZ = 95

func NewReader(r io.ReaderAt, size int64) (*zip.Reader, error) {
	z, err := zip.NewReader(r, size)
	if err != nil {
		return nil, err
	}
	z.RegisterDecompressor(MethodXZ, func(r io.Reader) io.ReadCloser {
		// Delay parsing until Read so a bad stream is returned as an error.
		return io.NopCloser(&decoder{src: r})
	})
	return z, nil
}

type decoder struct {
	src    io.Reader
	stream *xz.Reader
}

func (d *decoder) Read(p []byte) (int, error) {
	if d.stream == nil {
		r, err := xz.NewReader(d.src)
		if err != nil {
			return 0, err
		}
		d.stream = r
	}
	return d.stream.Read(p)
}
