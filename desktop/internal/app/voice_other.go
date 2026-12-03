//go:build !windows

package app

import "errors"

type voiceRecorder struct{}

func startVoiceRecorder(onProgress func(elapsedSec int, amplitude float32), onAutoLimit func()) (*voiceRecorder, error) {
	return nil, errors.New("当前平台暂不支持语音输入")
}

func (r *voiceRecorder) StopAndEncodeWAV() ([]byte, error) {
	return nil, errors.New("当前平台暂不支持语音输入")
}

func (r *voiceRecorder) Cancel() {}
