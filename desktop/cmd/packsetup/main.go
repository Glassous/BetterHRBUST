// Command packsetup appends a ZIP with one shared terminal binary to the Windows installer.
package main

import (
	"archive/zip"
	"bytes"
	"encoding/binary"
	"hash/crc32"
	"io"
	"log"
	"os"
	"os/exec"

	"github.com/ulikunitz/xz"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
)

func main() {
	if len(os.Args) != 6 {
		log.Fatal("usage: packsetup output.exe setup.exe desktop.exe terminal.exe uninstall.exe")
	}
	if err := pack(os.Args[1], os.Args[2], os.Args[3:]); err != nil {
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

func pack(path, base string, files []string) (err error) {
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
	for i, name := range []string{"BetterHRBUST.exe", "Terminal.exe", "Uninstall.exe"} {
		f, err := os.Open(files[i])
		if err != nil {
			return err
		}
		err = add(z, name, f)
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
	trailer := binary.LittleEndian.AppendUint64([]byte("BHRBZIP1"), uint64(offset))
	trailer = binary.LittleEndian.AppendUint64(trailer, uint64(end-offset))
	_, err = out.Write(trailer)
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
	if path, err := exec.LookPath("xz"); err == nil {
		cmd := exec.Command(path, "-6e", "-T1", "-c")
		cmd.Stdin = src
		cmd.Stdout = &buf
		cmd.Stderr = os.Stderr
		if err := cmd.Run(); err != nil {
			return err
		}
	} else {
		w, err := xz.NewWriter(&buf)
		if err != nil {
			return err
		}
		if _, err := io.Copy(w, src); err != nil {
			return err
		}
		if err := w.Close(); err != nil {
			return err
		}
	}
	w, err := z.CreateRaw(&zip.FileHeader{
		Name: name, Method: setupzip.MethodXZ, ReaderVersion: 63, CreatorVersion: 63,
		CRC32: crc.Sum32(), UncompressedSize64: uint64(info.Size()), CompressedSize64: uint64(buf.Len()),
	})
	if err != nil {
		return err
	}
	_, err = buf.WriteTo(w)
	return err
}
