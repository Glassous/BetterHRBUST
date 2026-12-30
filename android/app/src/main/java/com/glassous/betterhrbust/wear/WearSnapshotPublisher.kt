package com.glassous.betterhrbust.wear

import android.content.Context
import android.util.Log
import com.glassous.betterhrbust.wear.contract.WatchDataPaths
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.widget.WidgetSnapshot
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicReference

/**
 * 通过 Wearable Data Layer 将最新课表/考试快照推送至已配对的 Wear OS 手表。
 *
 * 所有异常均静默降级：手机未安装 GMS Wearable 或未配对手表时不影响手机端主流程。
 */
object WearSnapshotPublisher {
    private const val TAG = "WearSnapshotPublisher"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { encodeDefaults = true }
    private val lastPublishedFingerprint = AtomicReference<String?>(null)

    fun publishAsync(context: Context, snapshot: WidgetSnapshot?, force: Boolean = false) {
        val appContext = context.applicationContext
        val resolvedLocale = com.glassous.betterhrbust.core.i18n.AppLocale.resolveCurrentLocale(appContext)
        val english = resolvedLocale == com.glassous.betterhrbust.core.i18n.AppLocale.EN
        val watchSnapshot = snapshot?.let {
            WatchSnapshotMapper.fromWidgetSnapshot(it, locale = resolvedLocale)
        } ?: WatchSnapshot(
            schemaVersion = 1,
            updatedAtEpochMs = System.currentTimeMillis(),
            message = if (english) "Open the phone app to sign in and sync" else "打开手机应用登录并同步",
            locale = resolvedLocale
        )
        scope.launch {
            publish(appContext, watchSnapshot, force = force)
        }
    }

    suspend fun publish(context: Context, watchSnapshot: WatchSnapshot, force: Boolean = false) {
        val fingerprintPayload = watchSnapshot.copy(updatedAtEpochMs = 0L)
        val fingerprint = json.encodeToString(fingerprintPayload)
        if (!force && lastPublishedFingerprint.get() == fingerprint) {
            return
        }
        val payloadJson = json.encodeToString(watchSnapshot)
        try {
            val request = PutDataMapRequest.create(WatchDataPaths.SNAPSHOT_PATH).apply {
                dataMap.putString(WatchDataPaths.SNAPSHOT_PAYLOAD_KEY, payloadJson)
                dataMap.putLong(WatchDataPaths.SNAPSHOT_UPDATED_AT_KEY, watchSnapshot.updatedAtEpochMs)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context.applicationContext).putDataItem(request).await()
            lastPublishedFingerprint.set(fingerprint)
            Log.d(TAG, "Published watch snapshot: week=${watchSnapshot.teachingWeek}, today=${watchSnapshot.today.size}, exams=${watchSnapshot.upcomingExams.size}")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "Failed to publish watch snapshot: ${e.message}")
        }
    }
}
