package com.glassous.betterhrbust.feature.ai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Android 原生语音输入控制器（4 级渐进降级，适配原生 Android / 三星 / 澎湃 OS 等国产 ROM）：
 * 1. 优先使用系统 [SpeechRecognizer] 实时边说边出字；
 * 2. 若无云端服务但系统支持端侧离线识别（Android 12+），自动启用 `createOnDeviceSpeechRecognizer`；
 * 3. 若后台识别服务不可用或报错，直接尝试拉起系统 [RecognizerIntent.ACTION_RECOGNIZE_SPEECH] 语音弹窗；
 * 4. 若国产 ROM 未安装任何系统语音服务，触发 [onUnavailableFallback]：
 *    自动聚焦输入框弹起键盘（方便直点输入法自带语音键）并在输入栏上方展示清晰引导卡片，绝不出现“按不下去/无反应”。
 */
@Stable
class VoiceInputController(
    val isListening: Boolean,
    val partialText: String,
    val toggleListening: () -> Unit,
    val stopListening: () -> Unit
)

@Composable
fun rememberVoiceInputController(
    onFinalText: (String) -> Unit,
    onError: (String) -> Unit,
    onUnavailableFallback: (String) -> Unit
): VoiceInputController {
    val context = LocalContext.current
    val latestOnFinal by rememberUpdatedState(onFinalText)
    val latestOnError by rememberUpdatedState(onError)
    val latestOnUnavailable by rememberUpdatedState(onUnavailableFallback)

    var isListening by remember { mutableStateOf(false) }
    var partialText by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun destroyRecognizer() {
        val current = recognizer
        recognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
        }
        isListening = false
        partialText = ""
    }

    val speechActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        partialText = ""
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                latestOnFinal(spoken)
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

    fun startDirectListening() {
        val sr = createAvailableRecognizer(context)
        if (sr == null) {
            launchFallbackSpeechActivity()
            return
        }
        destroyRecognizer()
        recognizer = sr
        isListening = true
        partialText = ""

        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isListening = false
            }

            override fun onError(error: Int) {
                val spokenFallback = partialText.trim()
                destroyRecognizer()
                if (spokenFallback.isNotEmpty()) {
                    latestOnFinal(spokenFallback)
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
                destroyRecognizer()
                if (spoken.isNotEmpty()) {
                    latestOnFinal(spoken)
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
            destroyRecognizer()
            launchFallbackSpeechActivity()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDirectListening()
        } else {
            latestOnUnavailable("未授予麦克风权限，也可直接点键盘上的输入法语音按钮输入")
        }
    }

    DisposableEffect(Unit) {
        onDispose { destroyRecognizer() }
    }

    // 每次重组保持最新回调引用，避免 remember(context) 持有过期 launcher/闭包
    val toggle: () -> Unit = {
        if (isListening) {
            val captured = partialText.trim()
            runCatching { recognizer?.stopListening() }
            destroyRecognizer()
            if (captured.isNotEmpty()) {
                latestOnFinal(captured)
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startDirectListening()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val stop: () -> Unit = { destroyRecognizer() }

    return VoiceInputController(
        isListening = isListening,
        partialText = partialText,
        toggleListening = toggle,
        stopListening = stop
    )
}
