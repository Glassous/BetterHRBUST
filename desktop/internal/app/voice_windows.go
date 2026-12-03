//go:build windows

package app

import (
	"bytes"
	"encoding/binary"
	"errors"
	"fmt"
	"math"
	"sync"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	winmm                   = windows.NewLazySystemDLL("winmm.dll")
	procWaveInGetNumDevs    = winmm.NewProc("waveInGetNumDevs")
	procWaveInOpen          = winmm.NewProc("waveInOpen")
	procWaveInPrepareHeader = winmm.NewProc("waveInPrepareHeader")
	procWaveInUnprepareHdr  = winmm.NewProc("waveInUnprepareHeader")
	procWaveInAddBuffer     = winmm.NewProc("waveInAddBuffer")
	procWaveInStart         = winmm.NewProc("waveInStart")
	procWaveInStop          = winmm.NewProc("waveInStop")
	procWaveInReset         = winmm.NewProc("waveInReset")
	procWaveInClose         = winmm.NewProc("waveInClose")
)

const (
	waveMapper     = ^uintptr(0) // WAVE_MAPPER = (UINT)-1
	waveFormatPCM  = 1
	callbackEvent  = 0x00050000
	whdrDone       = 0x00000001
	voiceSampleHz  = 16000
	voiceChannels  = 1
	voiceBits      = 16
	voiceMaxSecs   = 120
	voiceMaxBytes  = 7 * 1024 * 1024
	voiceBufCount  = 4
	voiceBufBytes  = 3200 // 100ms @ 16kHz 16-bit mono
)

type waveFormatEx struct {
	wFormatTag      uint16
	nChannels       uint16
	nSamplesPerSec  uint32
	nAvgBytesPerSec uint32
	nBlockAlign     uint16
	wBitsPerSample  uint16
	cbSize          uint16
}

type waveHdr struct {
	lpData          uintptr
	dwBufferLength  uint32
	dwBytesRecorded uint32
	dwUser          uintptr
	dwFlags         uint32
	dwLoops         uint32
	lpNext          uintptr
	reserved        uintptr
}

type voiceRecorder struct {
	mu          sync.Mutex
	hWaveIn     uintptr
	event       windows.Handle
	headers     [voiceBufCount]waveHdr
	buffers     [voiceBufCount][]byte
	pcm         bytes.Buffer
	stopped     bool
	stopCh      chan struct{}
	doneCh      chan struct{}
	onProgress  func(elapsedSec int, amplitude float32)
	onAutoLimit func()
}

func startVoiceRecorder(onProgress func(elapsedSec int, amplitude float32), onAutoLimit func()) (*voiceRecorder, error) {
	numDevs, _, _ := procWaveInGetNumDevs.Call()
	if numDevs == 0 {
		return nil, errors.New("未检测到可用的麦克风设备")
	}

	ev, err := windows.CreateEvent(nil, 0, 0, nil)
	if err != nil {
		return nil, fmt.Errorf("创建录音事件失败: %w", err)
	}

	wfx := waveFormatEx{
		wFormatTag:      waveFormatPCM,
		nChannels:       voiceChannels,
		nSamplesPerSec:  voiceSampleHz,
		nAvgBytesPerSec: voiceSampleHz * voiceChannels * (voiceBits / 8),
		nBlockAlign:     voiceChannels * (voiceBits / 8),
		wBitsPerSample:  voiceBits,
		cbSize:          0,
	}

	var hWaveIn uintptr
	r, _, _ := procWaveInOpen.Call(
		uintptr(unsafe.Pointer(&hWaveIn)),
		waveMapper,
		uintptr(unsafe.Pointer(&wfx)),
		uintptr(ev),
		0,
		callbackEvent,
	)
	if r != 0 {
		_ = windows.CloseHandle(ev)
		return nil, fmt.Errorf("打开麦克风失败 (错误码 %d)", r)
	}

	rec := &voiceRecorder{
		hWaveIn:     hWaveIn,
		event:       ev,
		stopCh:      make(chan struct{}),
		doneCh:      make(chan struct{}),
		onProgress:  onProgress,
		onAutoLimit: onAutoLimit,
	}

	for i := 0; i < voiceBufCount; i++ {
		rec.buffers[i] = make([]byte, voiceBufBytes)
		rec.headers[i] = waveHdr{
			lpData:         uintptr(unsafe.Pointer(&rec.buffers[i][0])),
			dwBufferLength: voiceBufBytes,
		}
		if r, _, _ := procWaveInPrepareHeader.Call(hWaveIn, uintptr(unsafe.Pointer(&rec.headers[i])), unsafe.Sizeof(rec.headers[i])); r != 0 {
			rec.cleanup()
			return nil, fmt.Errorf("准备录音缓冲区失败 (%d)", r)
		}
		if r, _, _ := procWaveInAddBuffer.Call(hWaveIn, uintptr(unsafe.Pointer(&rec.headers[i])), unsafe.Sizeof(rec.headers[i])); r != 0 {
			rec.cleanup()
			return nil, fmt.Errorf("投递录音缓冲区失败 (%d)", r)
		}
	}

	if r, _, _ := procWaveInStart.Call(hWaveIn); r != 0 {
		rec.cleanup()
		return nil, fmt.Errorf("启动录音失败 (%d)", r)
	}

	go rec.loop()
	return rec, nil
}

func (r *voiceRecorder) loop() {
	defer close(r.doneCh)
	startedAt := time.Now()
	limitTriggered := false

	for {
		select {
		case <-r.stopCh:
			return
		default:
		}

		_, _ = windows.WaitForSingleObject(r.event, 120)

		r.mu.Lock()
		if r.stopped {
			r.mu.Unlock()
			return
		}
		for i := 0; i < voiceBufCount; i++ {
			hdr := &r.headers[i]
			if hdr.dwFlags&whdrDone == 0 {
				continue
			}
			n := int(hdr.dwBytesRecorded)
			if n > 0 && n <= len(r.buffers[i]) {
				chunk := r.buffers[i][:n]
				if r.pcm.Len()+len(chunk) <= voiceMaxBytes {
					r.pcm.Write(chunk)
				}
				amp := pcmRMSAmplitude(chunk)
				elapsed := int(time.Since(startedAt).Seconds())
				if r.onProgress != nil {
					r.onProgress(elapsed, amp)
				}
			}
			hdr.dwBytesRecorded = 0
			_, _, _ = procWaveInAddBuffer.Call(r.hWaveIn, uintptr(unsafe.Pointer(hdr)), unsafe.Sizeof(*hdr))
		}
		totalLen := r.pcm.Len()
		r.mu.Unlock()

		if !limitTriggered && (time.Since(startedAt) >= voiceMaxSecs*time.Second || totalLen >= voiceMaxBytes) {
			limitTriggered = true
			if r.onAutoLimit != nil {
				r.onAutoLimit()
			}
			return
		}
	}
}

func (r *voiceRecorder) StopAndEncodeWAV() ([]byte, error) {
	if r == nil {
		return nil, errors.New("录音未启动")
	}
	r.mu.Lock()
	if !r.stopped {
		r.stopped = true
		close(r.stopCh)
	}
	h := r.hWaveIn
	r.mu.Unlock()

	if h != 0 {
		_, _, _ = procWaveInStop.Call(h)
		_, _, _ = procWaveInReset.Call(h)
	}
	if r.event != 0 {
		_ = windows.SetEvent(r.event)
	}
	<-r.doneCh

	r.mu.Lock()
	for i := 0; i < voiceBufCount; i++ {
		hdr := &r.headers[i]
		if hdr.dwFlags&whdrDone != 0 && hdr.dwBytesRecorded > 0 && int(hdr.dwBytesRecorded) <= len(r.buffers[i]) {
			if r.pcm.Len()+int(hdr.dwBytesRecorded) <= voiceMaxBytes {
				r.pcm.Write(r.buffers[i][:hdr.dwBytesRecorded])
			}
		}
	}
	pcmBytes := append([]byte(nil), r.pcm.Bytes()...)
	r.mu.Unlock()

	r.cleanup()

	if len(pcmBytes) < 1600 {
		return nil, errors.New("未采集到有效语音，请重试")
	}
	return encodeWAV16kMono(pcmBytes), nil
}

func (r *voiceRecorder) Cancel() {
	if r == nil {
		return
	}
	r.mu.Lock()
	if !r.stopped {
		r.stopped = true
		close(r.stopCh)
	}
	h := r.hWaveIn
	r.mu.Unlock()

	if h != 0 {
		_, _, _ = procWaveInStop.Call(h)
		_, _, _ = procWaveInReset.Call(h)
	}
	if r.event != 0 {
		_ = windows.SetEvent(r.event)
	}
	<-r.doneCh
	r.cleanup()
}

func (r *voiceRecorder) cleanup() {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.hWaveIn != 0 {
		for i := 0; i < voiceBufCount; i++ {
			if r.headers[i].lpData != 0 {
				_, _, _ = procWaveInUnprepareHdr.Call(r.hWaveIn, uintptr(unsafe.Pointer(&r.headers[i])), unsafe.Sizeof(r.headers[i]))
			}
		}
		_, _, _ = procWaveInClose.Call(r.hWaveIn)
		r.hWaveIn = 0
	}
	if r.event != 0 {
		_ = windows.CloseHandle(r.event)
		r.event = 0
	}
}

func pcmRMSAmplitude(pcm []byte) float32 {
	if len(pcm) < 2 {
		return 0
	}
	var sum float64
	samples := len(pcm) / 2
	for i := 0; i < samples; i++ {
		s := int16(binary.LittleEndian.Uint16(pcm[i*2 : i*2+2]))
		f := float64(s) / 32768.0
		sum += f * f
	}
	rms := math.Sqrt(sum / float64(samples))
	// 适度放大以匹配口语响度视觉反馈
	norm := float32(math.Min(1.0, rms*4.2))
	return norm
}

func encodeWAV16kMono(pcm []byte) []byte {
	var buf bytes.Buffer
	buf.Grow(44 + len(pcm))
	dataLen := uint32(len(pcm))
	byteRate := uint32(voiceSampleHz * voiceChannels * (voiceBits / 8))
	blockAlign := uint16(voiceChannels * (voiceBits / 8))

	buf.WriteString("RIFF")
	_ = binary.Write(&buf, binary.LittleEndian, uint32(36+dataLen))
	buf.WriteString("WAVE")
	buf.WriteString("fmt ")
	_ = binary.Write(&buf, binary.LittleEndian, uint32(16))
	_ = binary.Write(&buf, binary.LittleEndian, uint16(waveFormatPCM))
	_ = binary.Write(&buf, binary.LittleEndian, uint16(voiceChannels))
	_ = binary.Write(&buf, binary.LittleEndian, uint32(voiceSampleHz))
	_ = binary.Write(&buf, binary.LittleEndian, byteRate)
	_ = binary.Write(&buf, binary.LittleEndian, blockAlign)
	_ = binary.Write(&buf, binary.LittleEndian, uint16(voiceBits))
	buf.WriteString("data")
	_ = binary.Write(&buf, binary.LittleEndian, dataLen)
	buf.Write(pcm)
	return buf.Bytes()
}

// 保持 syscall 引用不被裁剪
var _ = syscall.Errno(0)
