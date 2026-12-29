package com.glassous.betterhrbust.wear

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.glassous.betterhrbust.wear.data.WatchSnapshotStore
import com.glassous.betterhrbust.wear.notify.WearClassReminderManager
import com.glassous.betterhrbust.wear.sync.PhoneSyncRequester
import com.glassous.betterhrbust.wear.ui.BetterHrbustWearTheme
import com.glassous.betterhrbust.wear.ui.WearHomeScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class WearMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearClassReminderManager.ensureChannel(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !WearClassReminderManager.hasNotificationPermission(applicationContext)
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_POST_NOTIFICATIONS)
        }
        WatchSnapshotStore.load(applicationContext)

        setContent {
            BetterHrbustWearTheme {
                val snapshot by WatchSnapshotStore.snapshotFlow.collectAsState()
                var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                var isSyncing by remember { mutableStateOf(false) }
                var syncStatus by remember { mutableStateOf<String?>(null) }
                val scope = rememberCoroutineScope()

                // 仅在界面可见时按 30 秒推进本地倒计时与进度条；
                // 启动时若 DataClient 暂无缓存快照，自动向手机请求一次重推（确保手机未更新数据时旧缓存也能同步过来）
                LaunchedEffect(Unit) {
                    val pulled = PhoneSyncRequester.pullCachedSnapshot(applicationContext)
                    if (!pulled && WatchSnapshotStore.snapshotFlow.value == null) {
                        PhoneSyncRequester.requestSyncFromPhone(applicationContext)
                    }
                    while (true) {
                        nowEpochMs = System.currentTimeMillis()
                        delay(30_000L)
                    }
                }

                WearHomeScreen(
                    snapshot = snapshot,
                    nowEpochMs = nowEpochMs,
                    syncStatusText = syncStatus,
                    isSyncing = isSyncing,
                    onRequestSync = {
                        if (isSyncing) return@WearHomeScreen
                        isSyncing = true
                        syncStatus = null
                        scope.launch {
                            syncStatus = when (val result = PhoneSyncRequester.requestSyncFromPhone(applicationContext)) {
                                PhoneSyncRequester.Result.Sent -> "已向手机发送刷新请求"
                                PhoneSyncRequester.Result.NoPhoneConnected -> "未检测到已连接手机"
                                is PhoneSyncRequester.Result.Error -> result.message
                            }
                            nowEpochMs = System.currentTimeMillis()
                            isSyncing = false
                        }
                    }
                )
            }
        }
    }

    companion object {
        private const val REQUEST_POST_NOTIFICATIONS = 1001
    }
}
