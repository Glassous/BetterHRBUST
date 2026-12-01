/**
 * 双引擎语音输入控制器（对齐 Android `AiVoiceInput.kt`）：
 * - 当启用 DeepSeek 官方接口且已配置 API Key 时，使用 Web Audio API 录制 16kHz 16-bit 单声道 PCM WAV
 *   并通过桌面代理 `/__app/ai/asr` 或直连 `https://api.deepseek.com/v1/tools/asr` 转写；
 * - 否则回退到浏览器原生 Web Speech API (`SpeechRecognition` / `webkitSpeechRecognition`)。
 */

import { isDesktopApp } from '@/utils/platform.js';
import { isDeepSeekOfficial } from './config.js';

const TARGET_SAMPLE_RATE = 16000;
const MAX_RECORD_SECONDS = 120;

function resampleFloat32(samples, fromRate, toRate) {
  if (fromRate === toRate) return samples;
  const ratio = fromRate / toRate;
  const outLength = Math.max(1, Math.round(samples.length / ratio));
  const out = new Float32Array(outLength);
  for (let i = 0; i < outLength; i += 1) {
    const pos = i * ratio;
    const idx = Math.floor(pos);
    const frac = pos - idx;
    const s0 = samples[idx] || 0;
    const s1 = samples[Math.min(idx + 1, samples.length - 1)] || 0;
    out[i] = s0 + (s1 - s0) * frac;
  }
  return out;
}

function encodeWav16kPcm(chunks, sourceSampleRate) {
  let totalLen = 0;
  for (const c of chunks) totalLen += c.length;
  const merged = new Float32Array(totalLen);
  let offset = 0;
  for (const c of chunks) {
    merged.set(c, offset);
    offset += c.length;
  }

  const resampled = resampleFloat32(merged, sourceSampleRate, TARGET_SAMPLE_RATE);
  const dataBytes = resampled.length * 2;
  const buffer = new ArrayBuffer(44 + dataBytes);
  const view = new DataView(buffer);

  const writeStr = (pos, str) => {
    for (let i = 0; i < str.length; i += 1) {
      view.setUint8(pos + i, str.charCodeAt(i));
    }
  };

  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + dataBytes, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true); // PCM chunk size
  view.setUint16(20, 1, true); // PCM format
  view.setUint16(22, 1, true); // mono
  view.setUint32(24, TARGET_SAMPLE_RATE, true);
  view.setUint32(28, TARGET_SAMPLE_RATE * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, dataBytes, true);

  let p = 44;
  for (let i = 0; i < resampled.length; i += 1) {
    const clamped = Math.max(-1, Math.min(1, resampled[i]));
    view.setInt16(p, clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff, true);
    p += 2;
  }

  return new Blob([buffer], { type: 'audio/wav' });
}

async function transcribeWithDeepSeekAsr(wavBlob, view, signal) {
  const form = new FormData();
  form.append('file', wavBlob, 'voice.wav');

  const desktop = isDesktopApp && view?.mode === 'desktop';
  const url = desktop ? '/__app/ai/asr' : 'https://api.deepseek.com/v1/tools/asr';
  const headers = {};
  if (!desktop) {
    if (!view?.apiKey) throw new Error('缺少 DeepSeek API Key');
    headers.Authorization = `Bearer ${view.apiKey}`;
  }

  const res = await fetch(url, {
    method: 'POST',
    headers,
    body: form,
    signal
  });
  if (!res.ok) {
    const text = await res.text().catch(() => '');
    throw new Error(`语音转写失败（HTTP ${res.status}）${text ? `: ${text.slice(0, 120)}` : ''}`);
  }
  const data = await res.json();
  const text = String(data?.text || data?.data?.text || '').trim();
  if (!text) throw new Error('未识别到有效语音内容');
  return text;
}

export function createVoiceRecorder({ getView, onState, onResult, onError }) {
  let stream = null;
  let audioCtx = null;
  let processor = null;
  let sourceNode = null;
  let chunks = [];
  let timer = null;
  let recognition = null;
  let pendingAction = 'insert';
  let cancelled = false;
  let asrAbortController = null;
  let nativeFinalTranscript = '';
  let nativeInterimTranscript = '';
  let state = {
    listening: false,
    transcribing: false,
    engine: 'deepseek_asr',
    seconds: 0,
    partial: '',
    action: 'insert'
  };

  function emitState(patch) {
    state = { ...state, ...patch };
    onState?.({ ...state });
  }

  function cleanupAudio() {
    if (timer) {
      clearInterval(timer);
      timer = null;
    }
    if (processor) {
      try { processor.disconnect(); } catch {}
      processor = null;
    }
    if (sourceNode) {
      try { sourceNode.disconnect(); } catch {}
      sourceNode = null;
    }
    if (audioCtx) {
      try { audioCtx.close(); } catch {}
      audioCtx = null;
    }
    if (stream) {
      stream.getTracks().forEach(t => t.stop());
      stream = null;
    }
  }

  function startNativeSpeech() {
    const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRec) {
      onError?.('当前浏览器不支持原生语音识别，请配置 DeepSeek API Key 后使用 DeepSeek 语音识别');
      return;
    }
    cancelled = false;
    pendingAction = 'insert';
    nativeFinalTranscript = '';
    nativeInterimTranscript = '';

    recognition = new SpeechRec();
    recognition.lang = 'zh-CN';
    recognition.interimResults = true;
    recognition.continuous = true;

    emitState({ listening: true, transcribing: false, engine: 'native_speech', seconds: 0, partial: '', action: 'insert' });
    timer = setInterval(() => {
      emitState({ seconds: state.seconds + 1 });
    }, 1000);

    recognition.onresult = event => {
      let interim = '';
      let finalChunk = '';
      for (let i = event.resultIndex; i < event.results.length; i += 1) {
        const transcript = event.results[i][0]?.transcript || '';
        if (event.results[i].isFinal) finalChunk += transcript;
        else interim += transcript;
      }
      if (finalChunk) nativeFinalTranscript += finalChunk;
      nativeInterimTranscript = interim;
      const preview = `${nativeFinalTranscript}${nativeInterimTranscript}`.trim();
      emitState({ partial: preview });
    };
    recognition.onerror = event => {
      if (cancelled) return;
      if (event.error === 'aborted' && state.transcribing) return;
      onError?.(`语音识别失败：${event.error || '未知错误'}`);
    };
    recognition.onend = () => {
      if (timer) {
        clearInterval(timer);
        timer = null;
      }
      recognition = null;
      const text = `${nativeFinalTranscript}${nativeInterimTranscript}`.trim();
      const action = pendingAction;
      nativeFinalTranscript = '';
      nativeInterimTranscript = '';
      emitState({ listening: false, transcribing: false, partial: '', seconds: 0, action: 'insert' });
      if (!cancelled && text) {
        onResult?.(text, action);
      }
    };
    recognition.start();
  }

  async function startDeepSeekAsr() {
    if (!navigator.mediaDevices?.getUserMedia) {
      onError?.('当前环境不支持麦克风录音');
      return;
    }
    cancelled = false;
    pendingAction = 'insert';
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      audioCtx = new AudioCtx();
      const sampleRate = audioCtx.sampleRate;
      sourceNode = audioCtx.createMediaStreamSource(stream);
      processor = audioCtx.createScriptProcessor(4096, 1, 1);
      chunks = [];

      processor.onaudioprocess = event => {
        if (!state.listening) return;
        const input = event.inputBuffer.getChannelData(0);
        chunks.push(new Float32Array(input));
      };

      sourceNode.connect(processor);
      processor.connect(audioCtx.destination);

      emitState({ listening: true, transcribing: false, engine: 'deepseek_asr', seconds: 0, partial: '', action: 'insert' });
      timer = setInterval(() => {
        const nextSec = state.seconds + 1;
        emitState({ seconds: nextSec });
        if (nextSec >= MAX_RECORD_SECONDS) {
          stopAndTranscribe('insert', sampleRate);
        }
      }, 1000);
    } catch (err) {
      cleanupAudio();
      emitState({ listening: false, transcribing: false, seconds: 0, action: 'insert' });
      onError?.(err?.message || '无法访问麦克风，请检查浏览器权限');
    }
  }

  async function stopAndTranscribe(action = 'insert', overrideSampleRate) {
    if (!state.listening) return;
    pendingAction = action;
    if (recognition) {
      emitState({ listening: false, transcribing: true, action });
      recognition.stop();
      return;
    }
    const sampleRate = overrideSampleRate || audioCtx?.sampleRate || 44100;
    const recordedChunks = chunks;
    chunks = [];
    cleanupAudio();
    emitState({ listening: false, transcribing: true, seconds: 0, action });

    asrAbortController = new AbortController();
    try {
      if (!recordedChunks.length) throw new Error('录音时间过短');
      const wavBlob = encodeWav16kPcm(recordedChunks, sampleRate);
      const text = await transcribeWithDeepSeekAsr(wavBlob, getView?.(), asrAbortController.signal);
      if (!cancelled) {
        onResult?.(text, action);
      }
    } catch (err) {
      if (!cancelled && err?.name !== 'AbortError') {
        onError?.(err?.message || '语音转写失败');
      }
    } finally {
      asrAbortController = null;
      emitState({ listening: false, transcribing: false, seconds: 0, partial: '', action: 'insert' });
    }
  }

  function cancel() {
    cancelled = true;
    chunks = [];
    nativeFinalTranscript = '';
    nativeInterimTranscript = '';
    if (asrAbortController) {
      asrAbortController.abort();
      asrAbortController = null;
    }
    if (recognition) {
      try { recognition.abort(); } catch {}
      recognition = null;
    }
    cleanupAudio();
    emitState({ listening: false, transcribing: false, seconds: 0, partial: '', action: 'insert' });
  }

  function toggle() {
    if (state.transcribing) return;
    if (state.listening) {
      stopAndTranscribe('insert');
      return;
    }
    const view = getView?.();
    const useDeepSeek = !!view?.hasKey && isDeepSeekOfficial(view?.config?.base_url);
    if (useDeepSeek) {
      startDeepSeekAsr();
    } else {
      startNativeSpeech();
    }
  }

  return {
    toggle,
    insert: () => stopAndTranscribe('insert'),
    send: () => stopAndTranscribe('send'),
    stop: () => stopAndTranscribe('insert'),
    cancel
  };
}
