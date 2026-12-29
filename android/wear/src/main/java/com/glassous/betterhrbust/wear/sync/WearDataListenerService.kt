package com.glassous.betterhrbust.wear.sync

import android.util.Log
import com.glassous.betterhrbust.wear.contract.WatchDataPaths
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * 接收手机端通过 Wearable Data Layer 推送的课表/考试快照并落盘。
 */
class WearDataListenerService : WearableListenerService() {
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        dataEvents.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WatchDataPaths.SNAPSHOT_PATH
            ) {
                val payload = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap
                    .getString(WatchDataPaths.SNAPSHOT_PAYLOAD_KEY)
                if (!payload.isNullOrBlank()) {
                    val saved = WatchSnapshotStore.saveJson(applicationContext, payload)
                    Log.d(TAG, "Received watch snapshot: saved=${saved != null}, today=${saved?.today?.size}")
                }
            }
        }
    }

    companion object {
        private const val TAG = "WearDataListener"
    }
}
