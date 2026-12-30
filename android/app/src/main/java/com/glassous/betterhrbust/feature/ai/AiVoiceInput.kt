package com.glassous.betterhrbust.feature.ai

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.sqrt

enum class VoiceEngine {
    DEEPSEEK_ASR,
    NATIVE_SPEECH
}

enum class VoiceFinishAction {
    INSERT,
    SEND
}

/**
 * 双引擎语音输入控制器：
 * - 当启用 DeepSeek 官方接口且已配置 API Key 时，使用自研 16kHz 16-bit PCM WAV 录音引擎
 *   直连 `POST https://api.deepseek.com/v1/tools/asr` 完成转写；
 * - 当使用其他兼容接口或未配置密钥时，自动回退至 Android 原生语音识别（4 级渐进降级）。
 */
@Stable
class VoiceInputController(
    val isListening: Boolean,
    val isTranscribing: Boolean,
    val activeEngine: VoiceEngine,
    val pendingAction: VoiceFinishAction,
    val elapsedSeconds: Int,
    val amplitude: Float,
    val partialText: String,
    val toggleListening: () -> Unit,
    val insertListening: () -> Unit,
    val sendListening: () -> Unit,
    val cancelListening: () -> Unit,
    val stopListening: () -> Unit
)

@Composable
fun rememberVoiceInputController(
    useDeepSeekAsr: Boolean,
    readApiKey: () -> String,
    onFinalText: (String, VoiceFinishAction) -> Unit,
    onError: (String) -> Unit,
    onUnavailableFallback: (String) -> Unit
): VoiceInputController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val asrClientLazy = remember { lazy { DeepSeekAsrClient() } }

    val latestUseDeepSeek by rememberUpdatedState(useDeepSeekAsr)
    val latestReadApiKey by rememberUpdatedState(readApiKey)
    val latestOnFinal by rememberUpdatedState(onFinalText)
    val latestOnError by rememberUpdatedState(onError)
    val latestOnUnavailable by rememberUpdatedState(onUnavailableFallback)

    var isListening by remember { mutableStateOf(false) }
    var isTranscribing by remember { mutableStateOf(false) }
    var activeEngine by remember {
        mutableStateOf(if (useDeepSeekAsr) VoiceEngine.DEEPSEEK_ASR else VoiceEngine.NATIVE_SPEECH)
    }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var amplitude by remember { mutableFloatStateOf(0f) }
    var partialText by remember { mutableStateOf("") }

    // 原生语音识别状态
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    // DeepSeek WAV 录音状态
    var recordJob by remember { mutableStateOf<Job?>(null) }
    var transcribeJob by remember { mutableStateOf<Job?>(null) }
    var activeWavFile by remember { mutableStateOf<File?>(null) }
    var finishRequested by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf(VoiceFinishAction.INSERT) }

    fun cleanupTempWav(file: File?) {
        if (file != null && file.exists()) {
            runCatching { file.delete() }
        }
    }

    fun destroyNativeRecognizer() {
        val current = recognizer
        recognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
        }
        isListening = false
        partialText = ""
        amplitude = 0f
        elapsedSeconds = 0
    }

    fun cancelAll() {
        finishRequested = false
        pendingAction = VoiceFinishAction.INSERT
        recordJob?.cancel()
        recordJob = null
        transcribeJob?.cancel()
        transcribeJob = null
        cleanupTempWav(activeWavFile)
        activeWavFile = null
        destroyNativeRecognizer()
        isTranscribing = false
    }

    val speechActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        partialText = ""
        amplitude = 0f
        elapsedSeconds = 0
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                latestOnFinal(spoken, VoiceFinishAction.INSERT)
            }
        }
    }

    fun buildSpeechIntent(ctx: Context): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出你的问题或调课/加课需求")
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
    }

    fun launchFallbackSpeechActivity() {
        val intent = buildSpeechIntent(context)
        val launched = runCatching {
            speechActivityLauncher.launch(intent)
        }.isSuccess
        if (!launched) {
            latestOnUnavailable(
                "当前系统未安装独立语音识别服务（国产 ROM 常见），已为你调起输入框，可直接点键盘上的麦克风语音输入"
            )
        }
    }

    fun createAvailableRecognizer(ctx: Context): SpeechRecognizer? {
        if (SpeechRecognizer.isRecognitionAvailable(ctx)) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(ctx) }.getOrNull()?.let { return it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        ) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull()?.let { return it }
        }
        return null
    }

    fun startNativeListening() {
        activeEngine = VoiceEngine.NATIVE_SPEECH
        pendingAction = VoiceFinishAction.INSERT
        val sr = createAvailableRecognizer(context)
        if (sr == null) {
            launchFallbackSpeechActivity()
            return
        }
        destroyNativeRecognizer()
        recognizer = sr
        isListening = true
        partialText = ""
        amplitude = 0.1f
        elapsedSeconds = 0

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                amplitude = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isListening = false
                amplitude = 0f
            }

            override fun onError(error: Int) {
                val spokenFallback = partialText.trim()
                val action = pendingAction
                destroyNativeRecognizer()
                pendingAction = VoiceFinishAction.INSERT
                if (spokenFallback.isNotEmpty()) {
                    latestOnFinal(spokenFallback, action)
                    return
                }
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        latestOnError("没有听清语音内容，请再试一次")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        latestOnError("请先授予麦克风权限以使用语音输入")
                    SpeechRecognizer.ERROR_AUDIO ->
                        latestOnError("麦克风采集失败，请检查设备录音权限")
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        latestOnError("语音服务正忙，请稍后重试")
                    else -> launchFallbackSpeechActivity()
                }
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { partialText.trim() }
                val action = pendingAction
                destroyNativeRecognizer()
                pendingAction = VoiceFinishAction.INSERT
                if (spoken.isNotEmpty()) {
                    latestOnFinal(spoken, action)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    partialText = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        runCatching {
            sr.startListening(buildSpeechIntent(context))
        }.onFailure {
            destroyNativeRecognizer()
            launchFallbackSpeechActivity()
        }
    }

    fun submitWavToDeepSeek(wavFile: File, action: VoiceFinishAction) {
        if (!latestUseDeepSeek) {
            cleanupTempWav(wavFile)
            pendingAction = VoiceFinishAction.INSERT
            latestOnError("AI 接口或密钥已修改，请重新开始录音")
            return
        }
        val apiKey = latestReadApiKey().trim()
        if (apiKey.isBlank()) {
            cleanupTempWav(wavFile)
            pendingAction = VoiceFinishAction.INSERT
            latestOnError("尚未配置 DeepSeek API Key，请先在设置中填写")
            return
        }
        isTranscribing = true
        transcribeJob?.cancel()
        transcribeJob = scope.launch {
            try {
                val text = asrClientLazy.value.transcribe(apiKey, wavFile)
                if (text.isNotBlank()) {
                    latestOnFinal(text, action)
                } else {
                    latestOnError("未识别到有效语音内容，请再试一次")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                latestOnError(e.message ?: "DeepSeek 语音识别失败，请重试")
            } finally {
                isTranscribing = false
                pendingAction = VoiceFinishAction.INSERT
                cleanupTempWav(wavFile)
                if (activeWavFile == wavFile) activeWavFile = null
                transcribeJob = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startDeepSeekRecording() {
        cancelAll()
        activeEngine = VoiceEngine.DEEPSEEK_ASR
        val wavFile = File(context.cacheDir, "ds_asr_${System.currentTimeMillis()}.wav")
        activeWavFile = wavFile
        finishRequested = false
        isListening = true
        isTranscribing = false
        elapsedSeconds = 0
        amplitude = 0.08f
        partialText = ""

        recordJob = scope.launch {
            var totalPcmBytes = 0
            var completedSuccessfully = false
            try {
                withContext(Dispatchers.IO) {
                    val sampleRate = DeepSeekWavEncoder.SAMPLE_RATE
                    val minBuf = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(4096)

                    val recorder = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        recorder.release()
                        error("麦克风初始化失败，请检查录音权限或占用情况")
                    }

                    val shortBuffer = ShortArray(minBuf / 2)
                    val byteBuffer = ByteArray(shortBuffer.size * 2)
                    val startMs = System.currentTimeMillis()

                    FileOutputStream(wavFile).use { fos ->
                        fos.write(DeepSeekWavEncoder.buildWavHeader(0))
                        recorder.startRecording()
                        try {
                            while (isActive && !finishRequested) {
                                val readCount = recorder.read(shortBuffer, 0, shortBuffer.size)
                                if (readCount > 0) {
                                    var sumSq = 0.0
                                    for (i in 0 until readCount) {
                                        val s = shortBuffer[i].toInt()
                                        sumSq += s.toDouble() * s.toDouble()
                                        byteBuffer[i * 2] = (s and 0xFF).toByte()
                                        byteBuffer[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                                    }
                                    fos.write(byteBuffer, 0, readCount * 2)
                                    totalPcmBytes += readCount * 2

                                    val rms = sqrt(sumSq / readCount) / 32768.0
                                    val normalizedAmp = (rms * 4.2).toFloat().coerceIn(0.08f, 1f)
                                    val sec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                                    withContext(Dispatchers.Main) {
                                        amplitude = normalizedAmp
                                        elapsedSeconds = sec
                                    }
                                    if (sec >= DeepSeekWavEncoder.MAX_RECORD_SECONDS) {
                                        finishRequested = true
                                    }
                                } else if (readCount < 0) {
                                    break
                                }
                            }
                        } finally {
                            runCatching { recorder.stop() }
                            runCatching { recorder.release() }
                        }
                    }

                    if (totalPcmBytes > 0) {
                        DeepSeekWavEncoder.patchWavHeaderSizes(wavFile, totalPcmBytes)
                    }
                }
                completedSuccessfully = finishRequested && totalPcmBytes > 1600
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                isListening = false
                amplitude = 0f
                elapsedSeconds = 0
                cleanupTempWav(wavFile)
                activeWavFile = null
                latestOnError(e.message ?: "录音失败，请检查麦克风权限")
                return@launch
            } finally {
                isListening = false
                amplitude = 0f
                elapsedSeconds = 0
                recordJob = null
            }

            if (completedSuccessfully) {
                submitWavToDeepSeek(wavFile, pendingAction)
            } else {
                cleanupTempWav(wavFile)
                if (activeWavFile == wavFile) activeWavFile = null
                if (finishRequested) {
                    latestOnError("录音时间过短，请再试一次")
                }
            }
        }
    }

    fun startPreferredEngine() {
        if (latestUseDeepSeek) {
            startDeepSeekRecording()
        } else {
            startNativeListening()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startPreferredEngine()
        } else {
            latestOnUnavailable("未授予麦克风权限，也可直接点键盘上的输入法语音按钮输入")
        }
    }

    DisposableEffect(Unit) {
        onDispose { cancelAll() }
    }

    fun finishListening(action: VoiceFinishAction) {
        if (isTranscribing || !isListening) return
        pendingAction = action
        if (activeEngine == VoiceEngine.DEEPSEEK_ASR) {
            finishRequested = true
        } else {
            val captured = partialText.trim()
            runCatching { recognizer?.stopListening() }
            destroyNativeRecognizer()
            pendingAction = VoiceFinishAction.INSERT
            if (captured.isNotEmpty()) {
                latestOnFinal(captured, action)
            }
        }
    }

    val toggle: () -> Unit = {
        if (isTranscribing) {
            // 转写中忽略重复点击，等待结果或点取消
        } else if (isListening) {
            finishListening(VoiceFinishAction.INSERT)
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startPreferredEngine()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    return VoiceInputController(
        isListening = isListening,
        isTranscribing = isTranscribing,
        activeEngine = activeEngine,
        pendingAction = pendingAction,
        elapsedSeconds = elapsedSeconds,
        amplitude = amplitude,
        partialText = partialText,
        toggleListening = toggle,
        insertListening = { finishListening(VoiceFinishAction.INSERT) },
        sendListening = { finishListening(VoiceFinishAction.SEND) },
        cancelListening = { cancelAll() },
        stopListening = { cancelAll() }
    )
}

internal object DeepSeekWavEncoder {
    const val SAMPLE_RATE = 16000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    /** 官方 ASR 单次上限 120 秒；16kHz 单声道 16-bit 每秒约 32KB，120 秒约 3.8MB，远低于 8MiB 限制。 */
    const val MAX_RECORD_SECONDS = 120

    fun buildWavHeader(
        pcmDataSize: Int,
        sampleRate: Int = SAMPLE_RATE,
        channels: Int = CHANNELS,
        bitsPerSample: Int = BITS_PER_SAMPLE
    ): ByteArray {
        val totalDataLen = pcmDataSize + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val header = ByteArray(44)

        // RIFF chunk descriptor
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, totalDataLen)
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()

        // fmt sub-chunk
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16) // Subchunk1Size for PCM
        writeShortLE(header, 20, 1.toShort()) // AudioFormat = 1 (PCM)
        writeShortLE(header, 22, channels.toShort())
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, byteRate)
        writeShortLE(header, 32, blockAlign)
        writeShortLE(header, 34, bitsPerSample.toShort())

        // data sub-chunk
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, pcmDataSize)
        return header
    }

    fun patchWavHeaderSizes(file: File, pcmDataSize: Int) {
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(buildWavHeader(pcmDataSize))
        }
    }

    private fun writeIntLE(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value shr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value shr 16) and 0xFF).toByte()
        dst[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(dst: ByteArray, offset: Int, value: Short) {
        val v = value.toInt()
        dst[offset] = (v and 0xFF).toByte()
        dst[offset + 1] = ((v shr 8) and 0xFF).toByte()
    }
}
