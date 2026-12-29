package com.glassous.betterhrbust.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.glassous.betterhrbust.wear.complication.FollowupClassComplicationService
import com.glassous.betterhrbust.wear.complication.NextClassComplicationService
import com.glassous.betterhrbust.wear.complication.NextExamComplicationService
import com.glassous.betterhrbust.wear.contract.WatchSnapshot
import com.glassous.betterhrbust.wear.notify.WearClassReminderManager
import com.glassous.betterhrbust.wear.tile.NextClassTileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 手表端轻量离线快照存储：仅保存一份 JSON 文件，不引入 Room。
 */
object WatchSnapshotStore {
    private const val FILE_NAME = "watch_snapshot.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _snapshotFlow = MutableStateFlow<WatchSnapshot?>(null)
    val snapshotFlow: StateFlow<WatchSnapshot?> = _snapshotFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): WatchSnapshot? {
        if (loaded) return _snapshotFlow.value
        synchronized(this) {
            if (loaded) return _snapshotFlow.value
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            val parsed = if (file.exists()) {
                runCatching { json.decodeFromString<WatchSnapshot>(file.readText()) }.getOrNull()
            } else {
                null
            }
            _snapshotFlow.value = parsed
            loaded = true
            return parsed
        }
    }

    fun saveJson(context: Context, payloadJson: String): WatchSnapshot? {
        val parsed = runCatching { json.decodeFromString<WatchSnapshot>(payloadJson) }.getOrNull() ?: return null
        save(context, parsed)
        return parsed
    }

    fun save(context: Context, snapshot: WatchSnapshot) {
        val appContext = context.applicationContext
        synchronized(this) {
            val file = File(appContext.filesDir, FILE_NAME)
            val tmp = File(appContext.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(snapshot))
            if (!tmp.renameTo(file)) {
                file.writeText(json.encodeToString(snapshot))
                tmp.delete()
            }
            _snapshotFlow.value = snapshot
            loaded = true
        }
        requestSurfacesUpdate(appContext)
        runCatching { WearClassReminderManager.scheduleForSnapshot(appContext, snapshot) }
    }

    fun clear(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            File(appContext.filesDir, FILE_NAME).delete()
            _snapshotFlow.value = null
            loaded = true
        }
        requestSurfacesUpdate(appContext)
        runCatching { WearClassReminderManager.cancelAll(appContext) }
    }

    fun requestSurfacesUpdate(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            TileService.getUpdater(appContext).requestUpdate(NextClassTileService::class.java)
        }
        listOf(
            NextClassComplicationService::class.java,
            FollowupClassComplicationService::class.java,
            NextExamComplicationService::class.java
        ).forEach { serviceClass ->
            runCatching {
                ComplicationDataSourceUpdateRequester.create(
                    appContext,
                    ComponentName(appContext, serviceClass)
                ).requestUpdateAll()
            }
        }
    }
}
