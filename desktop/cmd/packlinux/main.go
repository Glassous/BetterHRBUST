// Command packlinux 为 Linux 原生发布构建整合后的便携安装压缩包（含桌面端、CLI、TUI 与 install.sh）
// 以及独立可选的 betterhrbust-cli / betterhrbust-tui DEB 和 RPM 安装包（纯 Go，无外部打包工具依赖）。
package main

import (
	"archive/tar"
	"bytes"
	"compress/gzip"
	"crypto/md5"
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"slices"
	"strings"
	"time"

	"github.com/ulikunitz/xz"
	"go.digitalxero.dev/rpm"
)

const (
	maintainer  = "Glassous <glassous@noreply.github.com>"
	licenseName = "LicenseRef-MITNC-1.1"
)

var (
	debArchMap = map[string]string{"amd64": "amd64", "arm64": "arm64"}
	rpmArchMap = map[string]string{"amd64": "x86_64", "arm64": "aarch64"}
	rpmVerRe   = regexp.MustCompile(`[^A-Za-z0-9._+~^]+`)
)

// Options 描述一次 Linux 打包的参数。
type Options struct {
	StageDir      string
	CLIPath       string
	TUIPath       string
	InstallScript string
	Version       string
	Arch          string
	OutDir        string
}

func main() {
	var opts Options
	flag.StringVar(&opts.StageDir, "stage", "", "mygo 构建输出目录（含 betterhrbust / .desktop / .png）")
	flag.StringVar(&opts.CLIPath, "cli", "", "BetterHRBUSTCLI 可执行文件路径")
	flag.StringVar(&opts.TUIPath, "tui", "", "BetterHRBUSTTUI 可执行文件路径")
	flag.StringVar(&opts.InstallScript, "install-script", "", "install.sh 路径")
	flag.StringVar(&opts.Version, "version", "2.4.0", "发布版本号")
	flag.StringVar(&opts.Arch, "arch", "amd64", "目标架构（amd64/arm64）")
	flag.StringVar(&opts.OutDir, "out", "", "输出目录")
	flag.Parse()

	if err := Run(opts); err != nil {
		fmt.Fprintf(os.Stderr, "packlinux 失败：%v\n", err)
		os.Exit(1)
	}
}

// Run 执行 Linux 便携压缩包与 CLI/TUI DEB/RPM 构建。
func Run(opts Options) error {
	debArch, ok := debArchMap[opts.Arch]
	if !ok {
		return fmt.Errorf("不支持的架构：%s", opts.Arch)
	}
	rpmArch := rpmArchMap[opts.Arch]

	if opts.StageDir == "" || opts.CLIPath == "" || opts.TUIPath == "" || opts.InstallScript == "" || opts.OutDir == "" {
		return fmt.Errorf("参数不完整：必须提供 -stage, -cli, -tui, -install-script, -out")
	}
	if err := os.MkdirAll(opts.OutDir, 0o755); err != nil {
		return fmt.Errorf("创建输出目录失败：%w", err)
	}

	desktopBin, err := os.ReadFile(filepath.Join(opts.StageDir, "betterhrbust"))
	if err != nil {
		return fmt.Errorf("读取桌面二进制失败：%w", err)
	}
	desktopEntry, err := os.ReadFile(filepath.Join(opts.StageDir, "betterhrbust.desktop"))
	if err != nil {
		return fmt.Errorf("读取 .desktop 文件失败：%w", err)
	}
	iconPNG, err := os.ReadFile(filepath.Join(opts.StageDir, "betterhrbust.png"))
	if err != nil {
		return fmt.Errorf("读取图标 betterhrbust.png 失败：%w", err)
	}
	cliBin, err := os.ReadFile(opts.CLIPath)
	if err != nil {
		return fmt.Errorf("读取 CLI 二进制失败：%w", err)
	}
	tuiBin, err := os.ReadFile(opts.TUIPath)
	if err != nil {
		return fmt.Errorf("读取 TUI 二进制失败：%w", err)
	}
	installSH, err := os.ReadFile(opts.InstallScript)
	if err != nil {
		return fmt.Errorf("读取 install.sh 失败：%w", err)
	}

	tarballPath := filepath.Join(opts.OutDir, fmt.Sprintf("BetterHRBUST-%s-linux-%s.tar.gz", opts.Version, opts.Arch))
	if err := writeTarball(tarballPath, map[string]filePayload{
		"betterhrbust":         {data: desktopBin, mode: 0o755},
		"betterhrbust.desktop": {data: desktopEntry, mode: 0o644},
		"betterhrbust.png":     {data: iconPNG, mode: 0o644},
		"BetterHRBUSTCLI":      {data: cliBin, mode: 0o755},
		"BetterHRBUSTTUI":      {data: tuiBin, mode: 0o755},
		"install.sh":           {data: installSH, mode: 0o755},
	}); err != nil {
		return fmt.Errorf("构建 tar.gz 失败：%w", err)
	}

	cliSpec := binPackageSpec{
		pkgName:     "betterhrbust-cli",
		binName:     "BetterHRBUSTCLI",
		aliasName:   "betterhrbust-cli",
		summary:     "BetterHRBUST command-line tool (query & sync HRBUST academic data)",
		description: "Standalone CLI for querying and syncing Harbin University of Science and Technology academic cache.",
		debReplaces: "better-hrbust (<< 2.0.0~)",
		binary:      cliBin,
		version:     opts.Version,
		goarch:      opts.Arch,
		debArch:     debArch,
		rpmArch:     rpmArch,
	}
	tuiSpec := binPackageSpec{
		pkgName:     "betterhrbust-tui",
		binName:     "BetterHRBUSTTUI",
		aliasName:   "betterhrbust-tui",
		summary:     "BetterHRBUST terminal user interface and unified CLI",
		description: "Interactive Bubble Tea terminal user interface and CLI for HRBUST academic services.",
		binary:      tuiBin,
		version:     opts.Version,
		goarch:      opts.Arch,
		debArch:     debArch,
		rpmArch:     rpmArch,
	}

	for _, pair := range []struct {
		spec   binPackageSpec
		debOut string
		rpmOut string
	}{
		{
			spec:   cliSpec,
			debOut: filepath.Join(opts.OutDir, fmt.Sprintf("BetterHRBUST-cli-%s-linux-%s.deb", opts.Version, debArch)),
			rpmOut: filepath.Join(opts.OutDir, fmt.Sprintf("BetterHRBUST-cli-%s-linux-%s.rpm", opts.Version, rpmArch)),
		},
		{
			spec:   tuiSpec,
			debOut: filepath.Join(opts.OutDir, fmt.Sprintf("BetterHRBUST-tui-%s-linux-%s.deb", opts.Version, debArch)),
			rpmOut: filepath.Join(opts.OutDir, fmt.Sprintf("BetterHRBUST-tui-%s-linux-%s.rpm", opts.Version, rpmArch)),
		},
	} {
		if err := writeBinaryDeb(pair.debOut, pair.spec); err != nil {
			return fmt.Errorf("生成 %s 失败：%w", pair.debOut, err)
		}
		if err := writeBinaryRPM(pair.rpmOut, pair.spec); err != nil {
			return fmt.Errorf("生成 %s 失败：%w", pair.rpmOut, err)
		}
	}
	return nil
}

type filePayload struct {
	data []byte
	mode int64
}

func writeTarball(outPath string, entries map[string]filePayload) error {
	var buf bytes.Buffer
	gz, err := gzip.NewWriterLevel(&buf, gzip.BestCompression)
	if err != nil {
		return err
	}
	tw := tar.NewWriter(gz)
	names := make([]string, 0, len(entries))
	for name := range entries {
		names = append(names, name)
	}
	slices.Sort(names)

	now := time.Now()
	for _, name := range names {
		item := entries[name]
		// The sorted CLI entry precedes the TUI. Keep independent builds intact.
		if name == "BetterHRBUSTTUI" && bytes.Equal(item.data, entries["BetterHRBUSTCLI"].data) {
			if err := tw.WriteHeader(&tar.Header{Typeflag: tar.TypeLink, Name: name, Linkname: "BetterHRBUSTCLI", Mode: item.mode, ModTime: now}); err != nil {
				return err
			}
			continue
		}
		if err := tw.WriteHeader(&tar.Header{
			Typeflag: tar.TypeReg,
			Name:     name,
			Mode:     item.mode,
			Size:     int64(len(item.data)),
			ModTime:  now,
		}); err != nil {
			return err
		}
		if _, err := tw.Write(item.data); err != nil {
			return err
		}
	}
	if err := tw.Close(); err != nil {
		return err
	}
	if err := gz.Close(); err != nil {
		return err
	}
	return os.WriteFile(outPath, buf.Bytes(), 0o644)
}

type binPackageSpec struct {
	pkgName     string
	binName     string
	aliasName   string
	summary     string
	description string
	debReplaces string
	binary      []byte
	version     string
	goarch      string
	debArch     string
	rpmArch     string
}

func writeBinaryDeb(outPath string, spec binPackageSpec) error {
	data := newDebTar(true)
	for _, dir := range []string{"usr", "usr/bin"} {
		data.dir(dir)
	}
	binTarget := "usr/bin/" + spec.binName
	aliasTarget := "usr/bin/" + spec.aliasName
	data.file(binTarget, spec.binary, 0o755)
	data.link(aliasTarget, spec.binName)

	var md5sums bytes.Buffer
	fmt.Fprintf(&md5sums, "%x  %s\n", md5.Sum(spec.binary), binTarget)

	installedKB := (len(spec.binary) + 1023) / 1024
	replacesLine := ""
	if spec.debReplaces != "" {
		replacesLine = fmt.Sprintf("Replaces: %s\n", spec.debReplaces)
	}
	controlText := fmt.Sprintf(
		"Package: %s\nVersion: %s\nArchitecture: %s\nMaintainer: %s\nInstalled-Size: %d\nRecommends: betterhrbust\n%sSection: utils\nPriority: optional\nDescription: %s\n %s\n",
		spec.pkgName, debVersion(spec.version), spec.debArch, maintainer, installedKB, replacesLine, spec.summary, spec.description,
	)
	ctl := newDebTar(false)
	ctl.file("control", []byte(controlText), 0o644)
	ctl.file("md5sums", md5sums.Bytes(), 0o644)

	ctlBytes, err := ctl.bytes()
	if err != nil {
		return err
	}
	dataBytes, err := data.bytes()
	if err != nil {
		return err
	}

	var deb bytes.Buffer
	deb.WriteString("!<arch>\n")
	nowUnix := time.Now().Unix()
	for _, m := range []struct {
		name string
		data []byte
	}{
		{"debian-binary", []byte("2.0\n")},
		{"control.tar.gz", ctlBytes},
		{"data.tar.xz", dataBytes},
	} {
		fmt.Fprintf(&deb, "%-16s%-12d%-6d%-6d%-8s%-10d`\n", m.name, nowUnix, 0, 0, "100644", len(m.data))
		deb.Write(m.data)
		if len(m.data)%2 == 1 {
			deb.WriteByte('\n')
		}
	}
	return os.WriteFile(outPath, deb.Bytes(), 0o644)
}

func writeBinaryRPM(outPath string, spec binPackageSpec) error {
	builder := rpm.NewPackage().WithCompressor(rpm.XzCompressor())
	builder.WithName(spec.pkgName).
		WithArch(spec.rpmArch).
		WithVersion(rpmVersion(spec.version)).
		WithPackager(maintainer).
		WithSummary(spec.summary).
		WithDescription(spec.description).
		WithRelease("1").
		WithLicense(licenseName)

	builder.WithFile("/usr/bin/"+spec.binName, spec.binary).WithMode(0o755)
	builder.File("/usr/bin/" + spec.aliasName).WithSymlink(spec.binName).WithMode(0o777)

	pkg, err := builder.Build()
	if err != nil {
		return err
	}
	out, err := os.Create(outPath)
	if err != nil {
		return err
	}
	_, writeErr := pkg.WriteTo(out)
	closeErr := out.Close()
	if writeErr != nil {
		return writeErr
	}
	return closeErr
}

func debVersion(v string) string {
	v = strings.TrimPrefix(v, "v")
	if i := strings.IndexByte(v, '-'); i >= 0 {
		v = v[:i] + "~" + strings.ReplaceAll(v[i+1:], "-", ".")
	}
	v = strings.ReplaceAll(v, "+", "~")
	if v == "" {
		return "0"
	}
	return v
}

func rpmVersion(v string) string {
	v = strings.TrimPrefix(v, "v")
	v, build, _ := strings.Cut(v, "+")
	v, pre, _ := strings.Cut(v, "-")
	if pre != "" {
		v += "~" + pre
	}
	if build != "" {
		v += "+" + build
	}
	if v = rpmVerRe.ReplaceAllString(v, "_"); v == "" {
		return "0"
	}
	return v
}

type debTar struct {
	buf    bytes.Buffer
	stream io.WriteCloser
	tw     *tar.Writer
	dirs   []string
	err    error
}

func newDebTar(useXZ bool) *debTar {
	t := &debTar{}
	if useXZ {
		t.stream, t.err = xz.NewWriter(&t.buf)
	} else {
		t.stream, t.err = gzip.NewWriterLevel(&t.buf, gzip.BestCompression)
	}
	t.tw = tar.NewWriter(t.stream)
	return t
}

func (t *debTar) write(hdr *tar.Header, data []byte) {
	if t.err != nil {
		return
	}
	hdr.Name = "./" + hdr.Name
	hdr.ModTime = time.Now()
	hdr.Uname, hdr.Gname = "root", "root"
	if t.err = t.tw.WriteHeader(hdr); t.err == nil && data != nil {
		_, t.err = t.tw.Write(data)
	}
}

func (t *debTar) dir(name string) {
	if slices.Contains(t.dirs, name) {
		return
	}
	t.dirs = append(t.dirs, name)
	t.write(&tar.Header{Typeflag: tar.TypeDir, Name: name + "/", Mode: 0o755}, nil)
}

func (t *debTar) file(name string, data []byte, mode int64) {
	t.write(&tar.Header{Typeflag: tar.TypeReg, Name: name, Mode: mode, Size: int64(len(data))}, data)
}

func (t *debTar) link(name, target string) {
	t.write(&tar.Header{Typeflag: tar.TypeSymlink, Name: name, Linkname: target, Mode: 0o777}, nil)
}

func (t *debTar) bytes() ([]byte, error) {
	if t.err != nil {
		return nil, t.err
	}
	if err := t.tw.Close(); err != nil {
		return nil, err
	}
	if err := t.stream.Close(); err != nil {
		return nil, err
	}
	return t.buf.Bytes(), nil
}
