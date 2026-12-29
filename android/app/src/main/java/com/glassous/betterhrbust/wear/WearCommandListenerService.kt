package com.glassous.betterhrbust.wear

import android.util.Log
import com.glassous.betterhrbust.wear.contract.WatchDataPaths
import com.glassous.betterhrbust.widget.TimetableWidgetUpdater
import com.glassous.betterhrbust.widget.WidgetDataSource
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 接收 Wear OS 手表端发来的「立即刷新快照」请求，仅读取本地离线缓存并强制回推一次。
 */
class WearCommandListenerService : WearableListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WatchDataPaths.REQUEST_SYNC_PATH) {
            super.onMessageReceived(messageEvent)
            return
        }
        Log.d(TAG, "Received sync request from watch node=${messageEvent.sourceNodeId}")
        serviceScope.launch {
            val snapshot = runCatching { WidgetDataSource.load(applicationContext) }.getOrNull()
            WearSnapshotPublisher.publishAsync(applicationContext, snapshot, force = true)
            runCatching { TimetableWidgetUpdater.refreshAll(applicationContext) }
        }
    }

    companion object {
        private const val TAG = "WearCommandListener"
    }
}
