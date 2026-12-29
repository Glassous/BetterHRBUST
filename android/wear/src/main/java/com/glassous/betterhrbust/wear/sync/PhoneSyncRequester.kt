package com.glassous.betterhrbust.wear.sync

import android.content.Context
import android.util.Log
import com.glassous.betterhrbust.wear.contract.WatchDataPaths
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/**
 * 手表端主动向手机端请求刷新快照，并顺便拉取 DataClient 中已有的最新缓存项。
 */
object PhoneSyncRequester {
    private const val TAG = "PhoneSyncRequester"

    sealed class Result {
        data object Sent : Result()
        data object NoPhoneConnected : Result()
        data class Error(val message: String) : Result()
    }

    suspend fun pullCachedSnapshot(context: Context): Boolean = runCatching {
        val items = Wearable.getDataClient(context.applicationContext).dataItems.await()
        try {
            var updated = false
            for (item in items) {
                if (item.uri.path == WatchDataPaths.SNAPSHOT_PATH) {
                    val payload = DataMapItem.fromDataItem(item)
                        .dataMap
                        .getString(WatchDataPaths.SNAPSHOT_PAYLOAD_KEY)
                    if (!payload.isNullOrBlank() &&
                        WatchSnapshotStore.saveJson(context.applicationContext, payload) != null
                    ) {
                        updated = true
                    }
                }
            }
            updated
        } finally {
            items.release()
        }
    }.getOrDefault(false)

    suspend fun requestSyncFromPhone(context: Context): Result = try {
        val appContext = context.applicationContext
        pullCachedSnapshot(appContext)
        val nodes = Wearable.getNodeClient(appContext).connectedNodes.await()
        if (nodes.isEmpty()) {
            Result.NoPhoneConnected
        } else {
            val messageClient = Wearable.getMessageClient(appContext)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, WatchDataPaths.REQUEST_SYNC_PATH, ByteArray(0)).await()
            }
            Result.Sent
        }
    } catch (e: Exception) {
        Log.w(TAG, "requestSyncFromPhone failed: ${e.message}")
        Result.Error(e.message ?: "同步失败")
    }
}
