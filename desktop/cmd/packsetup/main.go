// Command packsetup appends a Zstandard-compressed ZIP with one shared terminal binary to the Windows installer.
package main

import (
	"archive/zip"
	"bytes"
	"hash/crc32"
	"io"
	"log"
	"os"
	"os/exec"

	"github.com/klauspost/compress/zstd"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
)

func main() {
	if len(os.Args) != 5 {
		log.Fatal("usage: packsetup output.exe setup.exe desktop.exe terminal.exe")
	}
	if err := pack(os.Args[1], os.Args[2], os.Args[3], os.Args[4]); err != nil {
		log.Fatal(err)
	}
	p, err := setupzip.Open(os.Args[1])
	if err != nil {
		log.Fatal(err)
	}
	defer p.Close()
	if err := p.Verify(); err != nil {
		log.Fatal(err)
	}
}

func pack(path, base string, desktop, terminal string) (err error) {
	out, err := os.Create(path)
	if err != nil {
		return err
	}
	defer func() {
		if e := out.Close(); err == nil {
			err = e
		}
	}()
	raw, err := os.Open(base)
	if err != nil {
		return err
	}
	defer raw.Close()
	offset, err := io.Copy(out, raw)
	if err != nil {
		return err
	}
	z := zip.NewWriter(out)
	for _, item := range []struct{ name, path string }{{"BetterHRBUST.exe", desktop}, {"Terminal.exe", terminal}} {
		f, err := os.Open(item.path)
		if err != nil {
			return err
		}
		err = add(z, item.name, f)
		f.Close()
		if err != nil {
			z.Close()
			return err
		}
	}
	if err = z.Close(); err != nil {
		return err
	}
	end, err := out.Seek(0, io.SeekCurrent)
	if err != nil {
		return err
	}
	_, err = out.Write(setupzip.InstallerTrailer(offset, end-offset))
	return err
}

// CreateRaw needs the compressed size up front. Buffer one compressed entry
// at a time, never the complete installer or uncompressed payload.
func add(z *zip.Writer, name string, f *os.File) error {
	var buf bytes.Buffer
	crc := crc32.NewIEEE()
	info, err := f.Stat()
	if err != nil {
		return err
	}
	src := io.TeeReader(f, crc)
	if path, err := exec.LookPath("zstd"); err == nil {
		cmd := exec.Command(path, "-19", "-T0", "-c")
		cmd.Stdin = src
		cmd.Stdout = &buf
		cmd.Stderr = os.Stderr
		if err := cmd.Run(); err != nil {
			return err
		}
	} else {
		w, err := zstd.NewWriter(&buf, zstd.WithEncoderLevel(zstd.SpeedBestCompression))
		if err != nil {
			return err
		}
		if _, err := io.Copy(w, src); err != nil {
			_ = w.Close()
			return err
		}
		if err := w.Close(); err != nil {
			return err
		}
	}
	w, err := z.CreateRaw(&zip.FileHeader{
		Name: name, Method: setupzip.MethodZstd, ReaderVersion: 63, CreatorVersion: 63,
		CRC32: crc.Sum32(), UncompressedSize64: uint64(info.Size()), CompressedSize64: uint64(buf.Len()),
	})
	if err != nil {
		return err
	}
	_, err = buf.WriteTo(w)
	return err
}
