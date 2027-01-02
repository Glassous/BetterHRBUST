package com.glassous.betterhrbust.feature.auth

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.datastore.UserPreferencesManager
import com.glassous.betterhrbust.core.i18n.L
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal class AcademicLoginFields(
    val username: String,
    val password: String,
    val rememberPassword: Boolean,
    val changeUsername: (String) -> Unit,
    val changePassword: (String) -> Unit,
    val changeRemember: (Boolean) -> Unit
)

/** 登录页、重新登录页和快捷登录共用相同的回填规则。 */
@Composable
internal fun rememberAcademicLoginFields(
    prefs: AppPreferences?,
    manager: UserPreferencesManager
): AcademicLoginFields {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val forgetFailed = L("无法清除已保存的密码，请重试", "Could not remove the saved password. Try again.")
    var editedUsername by rememberSaveable { mutableStateOf<String?>(null) }
    var rememberChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // 明文只留在当前表单内，不进 savedInstanceState。null 代表还没编辑，空串代表用户主动清空。
    var editedPassword by remember { mutableStateOf<String?>(null) }
    val username = editedUsername ?: prefs?.username.orEmpty()
    val saved = remember(username, prefs?.savedCredential) {
        UserPreferencesManager.resolveSavedPassword(username, prefs?.savedCredential.orEmpty())
    }
    val password = editedPassword ?: saved.takeUnless { rememberChoice == false }.orEmpty()

    return AcademicLoginFields(
        username = username,
        password = password,
        rememberPassword = rememberChoice ?: (saved != null),
        changeUsername = { next ->
            if (next.trim() != username.trim()) {
                // 先勾选再逐字输入学号时保留选择，切离已回填的账号时重置。
                if (saved != null || next.isBlank() || !editedPassword.isNullOrEmpty()) rememberChoice = null
                editedPassword = null
            }
            editedUsername = next
        },
        changePassword = {
            editedUsername = username
            editedPassword = it
        },
        changeRemember = { checked ->
            if (username.isNotBlank()) editedUsername = username
            rememberChoice = checked
            if (!checked && saved != null && prefs != null) {
                // 取消保存不应清空用户正在提交的表单。
                editedPassword = password
                // 即使用户马上关闭登录弹窗，也完成已经确认的清除操作。
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        withContext(NonCancellable) { manager.clearSavedCredential(prefs) }
                    } catch (_: IOException) {
                        if (editedUsername == username && rememberChoice == false) rememberChoice = null
                        Toast.makeText(context, forgetFailed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    )
}
