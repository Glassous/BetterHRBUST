package com.glassous.betterhrbust.feature.profile

import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.i18n.AppLocale
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.data.repository.AccountSwitchedException
import com.glassous.betterhrbust.data.repository.MaxStudentPhotoBytes
import com.glassous.betterhrbust.data.repository.Resource
import com.glassous.betterhrbust.data.repository.StudentProfileIdentity
import com.glassous.betterhrbust.data.repository.studentPhotoSampleSize
import com.glassous.betterhrbust.data.sync.AcademicSyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

internal fun AppPreferences?.studentProfileIdentity(): StudentProfileIdentity? =
    this?.takeIf { it.username.isNotBlank() && it.studentId.isNotBlank() }
        ?.let { StudentProfileIdentity(it.username, it.studentId, it.lastLoginAt) }

internal data class StudentProfileUi(
    val profile: PersonalInfo?,
    val avatar: ImageBitmap?,
    val profileLoading: Boolean,
    val photoLoading: Boolean,
    val profileError: String,
    val photoError: String,
    val canLoadPhoto: Boolean,
    val reload: () -> Unit,
    val retryPhoto: () -> Unit
)

/** Both the full profile and Mine header share the same owner-scoped private data flow. */
@Composable
internal fun rememberStudentProfileUi(prefs: AppPreferences?): StudentProfileUi {
    val app = remember { BetterHrbustApp.instance }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val repository = remember { app.academicRepository }
    val prefsManager = remember { app.preferencesManager }
    val owner = prefs.studentProfileIdentity()
    val isSyncing by app.syncManager.isSyncing.collectAsState()
    val expired by app.authRepository.isSessionExpired.collectAsState()
    val syncReport by app.syncManager.report.collectAsState()
    val canLoadPhoto = owner != null && prefs?.offlineMode != true &&
        prefs?.sessionExpired != true && !expired

    var profile by remember(owner) { mutableStateOf<PersonalInfo?>(null) }
    var profileLoading by remember(owner) { mutableStateOf(owner != null) }
    var profileError by remember(owner) { mutableStateOf("") }
    var reload by remember(owner) { mutableIntStateOf(0) }

    suspend fun ownerStillCurrent(): Boolean =
        owner != null && prefsManager.preferencesFlow.firstOrNull().studentProfileIdentity() == owner

    LaunchedEffect(owner, prefs?.lastFullSyncDate, reload) {
        if (owner == null) return@LaunchedEffect
        profileLoading = true
        try {
            repository.getPersonalInfo(owner.username, cacheOnly = true).collect { result ->
                if (!ownerStillCurrent()) return@collect
                when (result) {
                    is Resource.Success -> {
                        if (owner.owns(result.data)) {
                            profile = result.data
                            profileError = ""
                        }
                    }
                    is Resource.Error -> profileError = result.message
                    Resource.Loading -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
        } finally {
            profileLoading = false
        }
    }
    var wasSyncing by remember(owner) { mutableStateOf(false) }
    LaunchedEffect(isSyncing, owner) {
        if (wasSyncing && !isSyncing) reload++
        wasSyncing = isSyncing
    }
    val issue = syncReport?.takeIf { it.loginAt == owner?.loginAt }
        ?.failures?.get(AcademicSyncManager.Item.PROFILE)?.reason.orEmpty().ifBlank { profileError }

    var avatar by remember(owner, profile?.photoUrl) { mutableStateOf<ImageBitmap?>(null) }
    var photoLoading by remember(owner, profile?.photoUrl) { mutableStateOf(false) }
    var photoError by remember(owner, profile?.photoUrl) { mutableStateOf("") }
    var photoRevision by remember(owner) { mutableIntStateOf(0) }

    LaunchedEffect(owner, profile?.studentNumber, profile?.photoUrl, photoRevision, canLoadPhoto) {
        val source = profile ?: return@LaunchedEffect
        val snapshot = prefs ?: return@LaunchedEffect
        if (owner == null || !canLoadPhoto || !owner.owns(source) || !ownerStillCurrent()) return@LaunchedEffect
        val actual = prefsManager.preferencesFlow.firstOrNull()
        if (actual?.offlineMode == true || actual?.sessionExpired == true) return@LaunchedEffect
        photoLoading = true
        photoError = ""
        try {
            repository.getStudentPhoto(source, expectedLogin = snapshot).collect { result ->
                when (result) {
                    is Resource.Success -> {
                        val decoded = withContext(Dispatchers.Default) { decodeStudentPhoto(result.data) }
                        if (ownerStillCurrent()) {
                            if (decoded != null) avatar = decoded
                            else photoError = AppLocale.tr(appContext, "证件照格式无效", "Invalid photo format")
                        }
                    }
                    is Resource.Error -> if (ownerStillCurrent()) photoError = result.message
                    Resource.Loading -> Unit
                }
            }
        } catch (_: AccountSwitchedException) {
        } finally {
            photoLoading = false
        }
    }
    return StudentProfileUi(profile, avatar, profileLoading, photoLoading, issue, photoError,
        canLoadPhoto, reload = { reload++ }, retryPhoto = { photoRevision++ })
}

private fun decodeStudentPhoto(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty() || bytes.size > MaxStudentPhotoBytes) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = studentPhotoSampleSize(bounds.outWidth, bounds.outHeight) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (bitmap.width > 512 || bitmap.height > 512) {
            bitmap.recycle()
            null
        } else bitmap.asImageBitmap()
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}
