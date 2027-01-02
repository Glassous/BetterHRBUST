package com.glassous.betterhrbust.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

enum class Landscape(val label: String, val seed: Int? = null) {
    AUTO("自动"), COAST("海滨", 0xff058daa.toInt()), MOUNTAIN("群山", 0xff5474ae.toInt()),
    FOREST("森林", 0xff27856a.toInt()), CITY("城市", 0xff9c5973.toInt()),
    STARS("星空", 0xff6956c5.toInt()), AURORA("北境极光", 0xff218a82.toInt()),
    MEADOW("金色原野", 0xffa97936.toInt()), CUSTOM("自定义封面");

    companion object {
        fun resolve(saved: String?, hasCover: Boolean): Landscape {
            val value = entries.find { it.name == saved } ?: if (hasCover) CUSTOM else AUTO
            return if (value == CUSTOM && !hasCover) AUTO else value
        }
    }
}

data class AppPreferences(
    val username: String = "",
    val studentId: String = "",
    val year: String = "",
    val term: String = "2",
    val semesterTeachingWeeks: Int = 20,
    val calendarWeekCountKnown: Boolean = false,
    val currentWeek: Int = 1,
    val currentWeekReferenceDate: String = "",
    val selectedWeek: Int = 1,
    /** 课表视图形态的持久化标识（`TimetableViewMode.name`：WEEK / DAY） */
    val timetableViewMode: String = "WEEK",
    /** 课表节次粒度的持久化标识（`SectionMode.name`：COMBINE / BASE） */
    val timetableSectionMode: String = "COMBINE",
    /** 课表是否只显示所选周次实际开设的课程（隐藏「非本周」课程） */
    val timetableOnlyCurrentWeek: Boolean = false,
    /** 课表周视图在周末无课时是否智能隐藏周六周日（扩大课程块宽度） */
    val timetableHideEmptyWeekend: Boolean = true,
    /** 教学进程页「我的班级」（教学进程表里的班级名，空串表示未指定） */
    val teachingProcessClass: String = "",
    /** 「我的班级」所在校区（用于确认来源，空串表示未记录） */
    val teachingProcessCampus: String = "",
    val darkTheme: Boolean? = null,
    val offlineMode: Boolean = false,
    /** 上次成功登录时间（毫秒时间戳），用于会话失效提示的"一周节流"判定 */
    val lastLoginAt: Long = 0L,
    /** 上次会话失效提示时间（毫秒时间戳） */
    val lastPromptAt: Long = 0L,
    /** 上次全量同步日期（yyyy-MM-dd），用于"每天首次打开自动同步"判定 */
    val lastFullSyncDate: String = "",
    /**
     * 上一轮会话是否已判定失效。
     * 持久化以保证冷启动后登录页仍能提示"登录状态已失效"；
     * 而"是否弹出提示"不做持久化——用户看过一次后，下次启动不再重复弹出。
     */
    val sessionExpired: Boolean = false,
    /** 真实姓名（供概览页在档案缓存缺失时兜底展示，避免回退为占位文案） */
    val realName: String = "",
    /** 上次版本更新检测时间（毫秒时间戳） */
    val lastUpdateCheckAt: Long = 0L,
    /** 用户已忽略的更新版本号（自动检测时不弹窗提醒，手动检测后清除） */
    val ignoredUpdateVersion: String = "",
    /** 导航坞折叠态（用户手动在坞内展开 / 折叠后持久化，冷启动沿用） */
    val navigationDockCollapsed: Boolean = false,
    /** 节能模式（默认关闭；开启后禁用液态玻璃与半透明效果，全部回退为完全不透明材质） */
    val powerSavingMode: Boolean = false,
    val fontScale: Float = 1f,
    val radiusScale: Float = 1f,
    val interfacePalette: InterfacePalette = InterfacePalette.DEFAULT,
    val landscape: Landscape = Landscape.AUTO,
    val landscapeMonet: Boolean = false,
    val avatarFile: String? = null,
    /** 助手头像类型：STATIC / ANIMATED */
    val avatarKind: String = "STATIC",
    /** 助手头像是否含透明通道 */
    val avatarTransparent: Boolean = false,
    /** 助手头像是否显示正圆形边框（不透明图强制为 true，透明图默认 false） */
    val avatarBorder: Boolean = true,
    /** 动图助手头像裁切参数（zoom,x,y） */
    val avatarCrop: String? = null,
    /** 自定义 AI 助手名称（空串表示默认 BetterHRBUST） */
    val assistantName: String = "",
    val coverFile: String? = null,
    val coverSeed: Int? = null,
    val monetEnabled: Boolean = false,
    /** 封面类型：STATIC / ANIMATED / VIDEO（缺省为旧版静态图） */
    val coverKind: String = "STATIC",
    /** 动图 / 视频封面播放方式：ONCE / LOOP */
    val coverPlayback: String = "LOOP",
    /** 动图 / 视频封面持久化的裁切参数（scale,originX,originY,frameW,frameH） */
    val coverCrop: String? = null,
    /** 桌面小部件全局样式：DEFAULT / MONET / COVER */
    val widgetStyleMode: String = "DEFAULT",
    /** 概览页自定义卡片顺序（逗号分隔的卡片 key；空串表示默认顺序） */
    val dashboardCardOrder: String = "",
    /** 概览页已移除的组件 key 列表（逗号分隔；支持卡片与顶部概览文字/课表预告） */
    val dashboardHiddenItems: String = "",
    /** 概览页顶部视觉区额外高度变化（dp，0 表示默认预设高度，负值为收缩、正值为增高） */
    val dashboardHeaderExtraHeightDp: Float = 0f,
    /** 上课提示：课前 20 分钟提醒课程与教室，默认开启；全设备生效，小米呈现为超级岛，其余为实况 / 普通通知 */
    val classIslandReminder: Boolean = true,
    /** 「记住密码」保存的凭证（`学号\n混淆后的密码`），为空表示未保存 */
    val savedCredential: String = "",
    /** 空教室查询的默认教学楼（与教学区绑定，空串表示未设置） */
    val classroomDefaultAreaId: String = "",
    val classroomDefaultBuildingId: String = "",
    val classroomDefaultBuildingName: String = "",
    /** null: 未开启；0..N: 尚未完成时的页号；-1: 已完成。 */
    val firstRunGuideStep: Int? = null,
    val firstRunSyncAccepted: Boolean = false,
    val firstRunSyncReport: String = "",
    /** 教务接入根地址：空串表示校园网直连，支持校外 aTrust WebProxy 与自定义地址。 */
    val academicBaseUrl: String = "",
    /** 应用界面语言偏好："system"（跟随系统，默认）/ "zh-CN" / "en"。 */
    val appLanguage: String = "system",
) {
    /** 当前接入模式标识：`"direct"` / `"atrust"` / `"custom"`。 */
    val connectionMode: String
        get() = when {
            academicBaseUrl.isBlank() ||
                com.glassous.betterhrbust.core.network.AcademicHttpClient.isOfficialBase(academicBaseUrl) -> "direct"
            com.glassous.betterhrbust.core.network.AcademicHttpClient.isATrustBase(academicBaseUrl) -> "atrust"
            else -> "custom"
        }

    val currentSemesterId: String?
        get() = com.glassous.betterhrbust.core.util.SchoolCalendar.normalizeSemesterId(year, term)

    fun currentSemesterScope(): com.glassous.betterhrbust.core.util.SemesterScope? =
        com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor(year, term)

    fun teachingWeekOn(date: java.time.LocalDate): Int? {
        val scope = currentSemesterScope()
        if (scope != null) return scope.teachingWeekOn(date)
        if (year.isNotBlank()) {
            if (currentSemesterId == null) return null
            if (com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(date) != null) return null
        } else if (com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(date) != null) {
            return com.glassous.betterhrbust.core.util.SchoolCalendar.weekOn(date)
        }
        return com.glassous.betterhrbust.core.util.TeachingWeek.resolve(currentWeek, currentWeekReferenceDate, date, semesterTeachingWeeks)
    }

    val currentTeachingWeek: Int
        get() {
            val date = java.time.LocalDate.now()
            val scope = currentSemesterScope()
            if (scope != null) {
                return scope.teachingWeekOn(date) ?: scope.teachingWeeks
            }
            val semester = if (year.isBlank()) com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(date) else null
            return teachingWeekOn(date) ?: semester?.weeks ?: currentWeek.takeIf { it in 1..semesterTeachingWeeks } ?: 1
        }

}

class UserPreferencesManager internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context, store: DataStore<Preferences> = context.dataStore) : this(store)

    companion object {
        private val KEY_USERNAME = stringPreferencesKey("username")
        private val KEY_STUDENT_ID = stringPreferencesKey("student_id")
        private val KEY_YEAR = stringPreferencesKey("year")
        private val KEY_TERM = stringPreferencesKey("term")
        private val KEY_WEEK_REFERENCE_DATE = stringPreferencesKey("week_reference_date")
        private val KEY_SEMESTER_WEEKS = intPreferencesKey("semester_teaching_weeks")
        private val KEY_CURRENT_WEEK = intPreferencesKey("current_week")
        private val KEY_SELECTED_WEEK = intPreferencesKey("selected_week")
        private val KEY_TIMETABLE_VIEW_MODE = stringPreferencesKey("timetable_view_mode")
        private val KEY_TIMETABLE_SECTION_MODE = stringPreferencesKey("timetable_section_mode")
        private val KEY_TIMETABLE_ONLY_CURRENT_WEEK = booleanPreferencesKey("timetable_only_current_week")
        private val KEY_TIMETABLE_HIDE_EMPTY_WEEKEND = booleanPreferencesKey("timetable_hide_empty_weekend")
        private val KEY_TEACHING_PROCESS_CLASS = stringPreferencesKey("teaching_process_class")
        private val KEY_TEACHING_PROCESS_CAMPUS = stringPreferencesKey("teaching_process_campus")
        private val KEY_DARK_THEME = stringPreferencesKey("dark_theme") // "system", "dark", "light"
        private val KEY_OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        private val KEY_LAST_LOGIN_AT = longPreferencesKey("last_login_at")
        private val KEY_LAST_PROMPT_AT = longPreferencesKey("last_prompt_at")
        private val KEY_LAST_FULL_SYNC_DATE = stringPreferencesKey("last_full_sync_date")
        private val KEY_SESSION_EXPIRED = booleanPreferencesKey("session_expired")
        private val KEY_REAL_NAME = stringPreferencesKey("real_name")
        // 历史版本曾以该键明文持久化教务密码，保留常量仅用于启动时清除旧设备上的残留值；
        // 新的「记住密码」改用 KEY_SAVED_CREDENTIAL（只存混淆后的密文）
        private val KEY_SAVED_PASSWORD = stringPreferencesKey("saved_password")
        private val KEY_LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")
        private val KEY_IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")
        private val KEY_NAVIGATION_DOCK_COLLAPSED = booleanPreferencesKey("navigation_dock_collapsed")
        private val KEY_FONT_SCALE = floatPreferencesKey("font_scale")
        private val KEY_RADIUS_SCALE = floatPreferencesKey("radius_scale")
        private val KEY_INTERFACE_PALETTE = stringPreferencesKey("interface_palette")
        private val KEY_LANDSCAPE = stringPreferencesKey("landscape")
        private val KEY_LANDSCAPE_MONET = booleanPreferencesKey("landscape_monet")
        private val KEY_AVATAR = stringPreferencesKey("assistant_avatar")
        private val KEY_AVATAR_KIND = stringPreferencesKey("assistant_avatar_kind")
        private val KEY_AVATAR_TRANSPARENT = booleanPreferencesKey("assistant_avatar_transparent")
        private val KEY_AVATAR_BORDER = booleanPreferencesKey("assistant_avatar_border")
        private val KEY_AVATAR_CROP = stringPreferencesKey("assistant_avatar_crop")
        private val KEY_ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        private val KEY_COVER = stringPreferencesKey("dashboard_cover")
        private val KEY_SEED = intPreferencesKey("dashboard_cover_seed")
        private val KEY_MONET = booleanPreferencesKey("dashboard_monet")
        private val KEY_COVER_KIND = stringPreferencesKey("dashboard_cover_kind")
        private val KEY_COVER_PLAYBACK = stringPreferencesKey("dashboard_cover_playback")
        private val KEY_COVER_CROP = stringPreferencesKey("dashboard_cover_crop")
        private val KEY_WIDGET_STYLE_MODE = stringPreferencesKey("widget_style_mode")
        private val KEY_DASHBOARD_CARD_ORDER = stringPreferencesKey("dashboard_card_order")
        private val KEY_DASHBOARD_HIDDEN_ITEMS = stringPreferencesKey("dashboard_hidden_items")
        private val KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP = floatPreferencesKey("dashboard_header_extra_height_dp")
        private val KEY_POWER_SAVING_MODE = booleanPreferencesKey("power_saving_mode")
        private val KEY_CLASS_ISLAND_REMINDER = booleanPreferencesKey("class_island_reminder")
        /**
         * 「记住密码」保存的凭证（`学号\n混淆后的密码`）。
         * DataStore 位于应用私有目录，且不参与系统云备份与换机迁移
         * （见 res/xml/backup_rules.xml 与 res/xml/data_extraction_rules.xml）。
         */
        private val KEY_SAVED_CREDENTIAL = stringPreferencesKey("saved_credential")
        private val KEY_CLASSROOM_DEFAULT_AREA = stringPreferencesKey("classroom_default_area")
        private val KEY_CLASSROOM_DEFAULT_BUILDING = stringPreferencesKey("classroom_default_building")
        private val KEY_CLASSROOM_DEFAULT_BUILDING_NAME = stringPreferencesKey("classroom_default_building_name")
        private val KEY_FIRST_RUN_SYNC_REPORT = stringPreferencesKey("first_run_sync_report")
        private val KEY_FIRST_RUN_SYNC_ACCEPTED = booleanPreferencesKey("first_run_sync_accepted")
        private val KEY_FIRST_RUN_GUIDE_STEP = intPreferencesKey("first_run_guide_step")
        private val KEY_ACADEMIC_BASE_URL = stringPreferencesKey("academic_base_url")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")

        /**
         * 解析已保存凭证中属于 [username] 的密码。
         * 学号不匹配、格式损坏或未保存时返回 null，避免把 A 的密码填到 B 的账号上。
         */
        fun resolveSavedPassword(username: String, value: String): String? {
            val name = username.trim()
            if (name.isEmpty() || value.isEmpty()) return null
            val separator = value.indexOf('\n')
            if (separator <= 0) return null
            if (value.substring(0, separator).trim() != name) return null
            return CredentialObfuscator.deobfuscate(value.substring(separator + 1))
        }
    }

    @Volatile
    var latest: AppPreferences? = null
        private set

    val preferencesFlow: Flow<AppPreferences> = store.data.map { prefs ->
        val darkThemeStr = prefs[KEY_DARK_THEME] ?: "system"
        val darkThemeBool = when (darkThemeStr) {
            "dark" -> true
            "light" -> false
            else -> null
        }
        val yearStr = prefs[KEY_YEAR] ?: ""
        val termStr = prefs[KEY_TERM] ?: "2"
        val activeScope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor(yearStr, termStr)
        val fallbackSemester = if (yearStr.isBlank()) {
            com.glassous.betterhrbust.core.util.SchoolCalendar.semesterOn(java.time.LocalDate.now())
        } else null
        AppPreferences(
            username = prefs[KEY_USERNAME] ?: "",
            studentId = prefs[KEY_STUDENT_ID] ?: "",
            year = yearStr,
            term = termStr,
            semesterTeachingWeeks = activeScope?.teachingWeeks ?: fallbackSemester?.weeks ?: prefs[KEY_SEMESTER_WEEKS] ?: 20,
            calendarWeekCountKnown = activeScope != null || fallbackSemester != null || prefs.contains(KEY_SEMESTER_WEEKS),
            currentWeek = prefs[KEY_CURRENT_WEEK] ?: 1,
            currentWeekReferenceDate = prefs[KEY_WEEK_REFERENCE_DATE] ?: "",
            selectedWeek = prefs[KEY_SELECTED_WEEK] ?: 1,
            timetableViewMode = prefs[KEY_TIMETABLE_VIEW_MODE] ?: "WEEK",
            timetableSectionMode = prefs[KEY_TIMETABLE_SECTION_MODE] ?: "COMBINE",
            timetableOnlyCurrentWeek = prefs[KEY_TIMETABLE_ONLY_CURRENT_WEEK] ?: false,
            timetableHideEmptyWeekend = prefs[KEY_TIMETABLE_HIDE_EMPTY_WEEKEND] ?: true,
            teachingProcessClass = prefs[KEY_TEACHING_PROCESS_CLASS] ?: "",
            teachingProcessCampus = prefs[KEY_TEACHING_PROCESS_CAMPUS] ?: "",
            darkTheme = darkThemeBool,
            offlineMode = prefs[KEY_OFFLINE_MODE] ?: false,
            lastLoginAt = prefs[KEY_LAST_LOGIN_AT] ?: 0L,
            lastPromptAt = prefs[KEY_LAST_PROMPT_AT] ?: 0L,
            lastFullSyncDate = prefs[KEY_LAST_FULL_SYNC_DATE] ?: "",
            sessionExpired = prefs[KEY_SESSION_EXPIRED] ?: false,
            realName = prefs[KEY_REAL_NAME] ?: "",
            lastUpdateCheckAt = prefs[KEY_LAST_UPDATE_CHECK_AT] ?: 0L,
            ignoredUpdateVersion = prefs[KEY_IGNORED_UPDATE_VERSION] ?: "",
            navigationDockCollapsed = prefs[KEY_NAVIGATION_DOCK_COLLAPSED] ?: false,
            fontScale = prefs[KEY_FONT_SCALE]?.takeIf { it in .75f..1.5f } ?: 1f,
            interfacePalette = InterfacePalette.resolve(prefs[KEY_INTERFACE_PALETTE]),
            radiusScale = prefs[KEY_RADIUS_SCALE]?.takeIf { it in 0f..2f } ?: 1f,
            landscape = Landscape.resolve(prefs[KEY_LANDSCAPE], prefs[KEY_COVER] != null),
            landscapeMonet = prefs[KEY_LANDSCAPE_MONET] ?: false,
            avatarFile = prefs[KEY_AVATAR],
            avatarKind = prefs[KEY_AVATAR_KIND] ?: "STATIC",
            avatarTransparent = prefs[KEY_AVATAR_TRANSPARENT] ?: false,
            avatarBorder = prefs[KEY_AVATAR_BORDER] ?: !(prefs[KEY_AVATAR_TRANSPARENT] ?: false),
            avatarCrop = prefs[KEY_AVATAR_CROP],
            assistantName = prefs[KEY_ASSISTANT_NAME].orEmpty(),
            coverFile = prefs[KEY_COVER],
            coverSeed = prefs[KEY_SEED],
            monetEnabled = prefs[KEY_MONET] ?: false,
            coverKind = prefs[KEY_COVER_KIND] ?: "STATIC",
            coverPlayback = prefs[KEY_COVER_PLAYBACK] ?: "LOOP",
            coverCrop = prefs[KEY_COVER_CROP],
            widgetStyleMode = prefs[KEY_WIDGET_STYLE_MODE] ?: "DEFAULT",
            dashboardCardOrder = prefs[KEY_DASHBOARD_CARD_ORDER] ?: "",
            dashboardHiddenItems = prefs[KEY_DASHBOARD_HIDDEN_ITEMS] ?: "",
            dashboardHeaderExtraHeightDp = (prefs[KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP] ?: 0f)
                .takeIf { it.isFinite() } ?: 0f,
            powerSavingMode = prefs[KEY_POWER_SAVING_MODE] ?: false,
            classIslandReminder = prefs[KEY_CLASS_ISLAND_REMINDER] ?: true,
            savedCredential = prefs[KEY_SAVED_CREDENTIAL] ?: "",
            classroomDefaultAreaId = prefs[KEY_CLASSROOM_DEFAULT_AREA] ?: "",
            classroomDefaultBuildingId = prefs[KEY_CLASSROOM_DEFAULT_BUILDING] ?: "",
            classroomDefaultBuildingName = prefs[KEY_CLASSROOM_DEFAULT_BUILDING_NAME] ?: "",
            firstRunGuideStep = prefs[KEY_FIRST_RUN_GUIDE_STEP],
            firstRunSyncAccepted = prefs[KEY_FIRST_RUN_SYNC_ACCEPTED] ?: false,
            firstRunSyncReport = prefs[KEY_FIRST_RUN_SYNC_REPORT].orEmpty(),
            academicBaseUrl = prefs[KEY_ACADEMIC_BASE_URL].orEmpty(),
            appLanguage = prefs[KEY_APP_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "system"
        ).also { latest = it }
    }

    /** 记录真实姓名（用于概览页展示） */
    suspend fun setRealName(name: String, expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null && (prefs[KEY_USERNAME] != expected.username ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt)) return@edit
            if (name.isBlank()) prefs.remove(KEY_REAL_NAME) else prefs[KEY_REAL_NAME] = name
        }
    }

    /**
     * 清除历史版本残留的明文密码键（升级迁移）。
     * 该键存的是明文密码，旧安装上的值需在启动时主动删除，避免明文凭证留在
     * DataStore 文件中；「记住密码」在 [saveAuthIfCurrent] 中随账号一起提交。
     */
    suspend fun purgeLegacySavedPassword() {
        store.edit { prefs -> prefs.remove(KEY_SAVED_PASSWORD) }
    }

    /** 取消勾选只能清除当前表单读到的记录，不能误删后续登录保存的新记录。 */
    suspend fun clearSavedCredential(expected: AppPreferences) {
        store.edit { prefs ->
            if (prefs[KEY_USERNAME] == expected.username &&
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) == expected.lastLoginAt &&
                prefs[KEY_SAVED_CREDENTIAL] == expected.savedCredential) {
                prefs.remove(KEY_SAVED_CREDENTIAL)
            }
        }
    }

    /**
     * 持久化会话失效状态。
     *
     * 只持久化「是否失效」，「是否弹提示」仅在本次运行期间有效：
     * 用户看过一次提示（或点了忽略）后，再次启动应用不再重复弹出，
     * 而是继续按一周节流来决定下一次提示时机。
     */
    suspend fun setSessionState(expired: Boolean, expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null && (prefs[KEY_USERNAME] != expected.username ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt)) return@edit
            if (expired) prefs[KEY_SESSION_EXPIRED] = true else prefs.remove(KEY_SESSION_EXPIRED)
        }
    }

    /** 仅更新当前账号当前页，避免重复点击或切换账号时写入过期进度。 */
    suspend fun updateFirstRunGuideStep(studentId: String, expectedStep: Int, nextStep: Int) {
        store.edit { prefs ->
            if (prefs[KEY_STUDENT_ID] == studentId && prefs[KEY_FIRST_RUN_GUIDE_STEP] == expectedStep) {
                prefs[KEY_FIRST_RUN_GUIDE_STEP] = nextStep
            }
        }
    }

    suspend fun saveFirstRunSyncReport(snapshot: AppPreferences, report: String) {
        store.edit { prefs ->
            if (prefs[KEY_STUDENT_ID] == snapshot.studentId &&
                prefs[KEY_LAST_LOGIN_AT] == snapshot.lastLoginAt
            ) prefs[KEY_FIRST_RUN_SYNC_REPORT] = report
        }
    }

    suspend fun acceptFirstRunSync(studentId: String, loginAt: Long) {
        store.edit { prefs ->
            if (prefs[KEY_STUDENT_ID] == studentId && prefs[KEY_LAST_LOGIN_AT] == loginAt) {
                prefs[KEY_FIRST_RUN_SYNC_ACCEPTED] = true
            }
        }
    }

    suspend fun saveAuth(username: String, studentId: String, year: String, term: String, realName: String = "") {
        saveAuthIfCurrent(username, studentId, year, term, realName) { true }
    }

    /** Check the login attempt again inside the actual DataStore transaction. */
    internal suspend fun saveAuthIfCurrent(
        username: String, studentId: String, year: String, term: String, realName: String = "",
        passwordToRemember: String? = null,
        isCurrent: () -> Boolean
    ): Boolean {
        var committed = false
        store.edit { prefs ->
            if (!isCurrent()) return@edit
            if (prefs[KEY_STUDENT_ID].isNullOrEmpty() && prefs[KEY_FIRST_RUN_GUIDE_STEP] == null) {
                prefs[KEY_FIRST_RUN_GUIDE_STEP] = 0
            }
            if (prefs[KEY_USERNAME] != username) {
                prefs.remove(KEY_FIRST_RUN_SYNC_ACCEPTED)
                prefs.remove(KEY_LAST_FULL_SYNC_DATE)
                prefs.remove(KEY_WEEK_REFERENCE_DATE)
                prefs.remove(KEY_CURRENT_WEEK)
                prefs.remove(KEY_SELECTED_WEEK)
            }
            val previousUsername = prefs[KEY_USERNAME].orEmpty()
            val previousStudentId = prefs[KEY_STUDENT_ID].orEmpty()
            if ((previousUsername.isNotBlank() && previousUsername != username) ||
                (previousStudentId.isNotBlank() && previousStudentId != studentId)) {
                prefs.remove(KEY_TEACHING_PROCESS_CLASS)
                prefs.remove(KEY_TEACHING_PROCESS_CAMPUS)
            }
            // 学年或学期变化同样需要重置周次缓存（shared 校历学期切换）
            if (prefs[KEY_USERNAME] != username || prefs[KEY_YEAR] != year || prefs[KEY_TERM] != term) {
                prefs.remove(KEY_WEEK_REFERENCE_DATE)
                prefs.remove(KEY_CURRENT_WEEK)
                prefs.remove(KEY_SELECTED_WEEK)
                prefs.remove(KEY_SEMESTER_WEEKS)
            }
            // 无论是否换账号，都清掉历史版本可能残留的明文密码键（H-2，不恢复 savedPassword 存储）
            prefs.remove(KEY_SAVED_PASSWORD)
            // 身份一经发布，登录页就可能被卸载。记住或忘记密码必须在同一次提交中生效。
            if (username.isBlank() || passwordToRemember.isNullOrEmpty()) {
                prefs.remove(KEY_SAVED_CREDENTIAL)
            } else {
                prefs[KEY_SAVED_CREDENTIAL] = "${username.trim()}\n${CredentialObfuscator.obfuscate(passwordToRemember)}"
            }
            prefs.remove(KEY_LAST_FULL_SYNC_DATE)
            prefs[KEY_REAL_NAME] = realName
            prefs.remove(KEY_FIRST_RUN_SYNC_REPORT)
            prefs[KEY_LAST_LOGIN_AT] = System.currentTimeMillis()
            prefs.remove(KEY_LAST_PROMPT_AT)
            prefs.remove(KEY_SESSION_EXPIRED)
            prefs[KEY_USERNAME] = username
            prefs[KEY_STUDENT_ID] = studentId
            prefs[KEY_YEAR] = year
            prefs[KEY_TERM] = term
            committed = true
        }
        return committed
    }

    /** 更新教务已确认的学期，并让周次在新学期重新计算。 */
    suspend fun updateSemester(year: String, term: String, expected: AppPreferences) {
        store.edit { prefs ->
            if (prefs[KEY_USERNAME] != expected.username || prefs[KEY_STUDENT_ID] != expected.studentId ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt) return@edit
            if (prefs[KEY_YEAR] == year && prefs[KEY_TERM] == term) return@edit
            prefs[KEY_YEAR] = year
            prefs[KEY_TERM] = term
            prefs.remove(KEY_LAST_FULL_SYNC_DATE)
            prefs.remove(KEY_WEEK_REFERENCE_DATE)
            prefs.remove(KEY_CURRENT_WEEK)
            prefs.remove(KEY_SELECTED_WEEK)
            prefs.remove(KEY_SEMESTER_WEEKS)
        }
    }

    /** 记录上一次成功登录时间 */
    suspend fun setLastLoginAt(timestamp: Long) {
        store.edit { prefs ->
            prefs[KEY_LAST_LOGIN_AT] = timestamp
        }
    }

    /** 记录上一次会话失效提示时间 */
    suspend fun setLastPromptAt(timestamp: Long, expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null && (prefs[KEY_USERNAME] != expected.username ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt)) return@edit
            if (timestamp <= 0L) prefs.remove(KEY_LAST_PROMPT_AT) else prefs[KEY_LAST_PROMPT_AT] = timestamp
        }
    }

    /** 记录上一次全量同步日期（yyyy-MM-dd） */
    suspend fun setLastFullSyncDate(date: String, expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null && (prefs[KEY_USERNAME] != expected.username ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt)) return@edit
            prefs[KEY_LAST_FULL_SYNC_DATE] = date
        }
    }

    /** 记录上一次版本更新检测时间（毫秒时间戳） */
    suspend fun setLastUpdateCheckAt(timestamp: Long) {
        store.edit { prefs ->
            if (timestamp <= 0L) prefs.remove(KEY_LAST_UPDATE_CHECK_AT)
            else prefs[KEY_LAST_UPDATE_CHECK_AT] = timestamp
        }
    }

    /** 记录或清除已忽略的更新版本号 */
    suspend fun setIgnoredUpdateVersion(version: String) {
        val trimmed = version.trim()
        store.edit { prefs ->
            if (trimmed.isEmpty()) prefs.remove(KEY_IGNORED_UPDATE_VERSION)
            else prefs[KEY_IGNORED_UPDATE_VERSION] = trimmed
        }
    }

    /** 记忆导航坞折叠态（用户手动在坞内展开 / 折叠后调用，冷启动沿用） */
    suspend fun setNavigationDockCollapsed(collapsed: Boolean) {
        store.edit { prefs ->
            prefs[KEY_NAVIGATION_DOCK_COLLAPSED] = collapsed
        }
    }

    /** 切换节能模式（开启后禁用液态玻璃并回退为完全不透明材质） */
    suspend fun setPowerSavingMode(enabled: Boolean) {
        store.edit { prefs ->
            prefs[KEY_POWER_SAVING_MODE] = enabled
        }
    }

    /** 上课提示开关；关闭后调度器会立即取消已下发通知 */
    suspend fun setClassIslandReminder(enabled: Boolean) {
        store.edit { prefs ->
            prefs[KEY_CLASS_ISLAND_REMINDER] = enabled
        }
    }

    suspend fun setSelectedWeek(week: Int) {
        store.edit { prefs ->
            prefs[KEY_SELECTED_WEEK] = week
        }
    }

    /** 记忆课表视图形态（周 / 日），下次进入课表页时沿用 */
    suspend fun setTimetableViewMode(mode: String) {
        store.edit { prefs ->
            prefs[KEY_TIMETABLE_VIEW_MODE] = mode
        }
    }

    /** 记忆课表节次粒度（大节 / 小节），下次进入课表页时沿用 */
    suspend fun setTimetableSectionMode(mode: String) {
        store.edit { prefs ->
            prefs[KEY_TIMETABLE_SECTION_MODE] = mode
        }
    }

    /** 记忆课表「仅看本周课程」开关，下次进入课表页时沿用 */
    suspend fun setTimetableOnlyCurrentWeek(enabled: Boolean) {
        store.edit { prefs ->
            prefs[KEY_TIMETABLE_ONLY_CURRENT_WEEK] = enabled
        }
    }

    /** 记忆课表「智能隐藏无课周末」开关，下次进入课表页时沿用 */
    suspend fun setTimetableHideEmptyWeekend(enabled: Boolean) {
        store.edit { prefs ->
            prefs[KEY_TIMETABLE_HIDE_EMPTY_WEEKEND] = enabled
        }
    }

    /** 记忆教学进程页选定的班级（班级名 + 校区），跨学期按名字重新定位 */
    suspend fun setTeachingProcessClass(name: String, campus: String, expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null &&
                (prefs[KEY_USERNAME].orEmpty() != expected.username ||
                    prefs[KEY_STUDENT_ID].orEmpty() != expected.studentId ||
                    (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt)) return@edit
            if (name.isBlank()) {
                prefs.remove(KEY_TEACHING_PROCESS_CLASS)
                prefs.remove(KEY_TEACHING_PROCESS_CAMPUS)
            } else {
                prefs[KEY_TEACHING_PROCESS_CLASS] = name
                prefs[KEY_TEACHING_PROCESS_CAMPUS] = campus
            }
        }
    }

    /**
     * 记忆空教室查询的默认教学楼（与教学区绑定）。
     * 属于界面偏好而非教务数据，退出登录 / 换号时不清除。
     */
    suspend fun setClassroomDefaultBuilding(
        areaId: String,
        buildingId: String,
        buildingName: String,
        expected: AppPreferences? = null
    ) {
        if (areaId.isBlank() || buildingId.isBlank()) return
        store.edit { prefs ->
            if (expected != null && prefs[KEY_USERNAME] != expected.username) return@edit
            prefs[KEY_CLASSROOM_DEFAULT_AREA] = areaId
            prefs[KEY_CLASSROOM_DEFAULT_BUILDING] = buildingId
            prefs[KEY_CLASSROOM_DEFAULT_BUILDING_NAME] = buildingName
        }
    }

    /** 取消默认教学楼 */
    suspend fun clearClassroomDefaultBuilding(expected: AppPreferences? = null) {
        store.edit { prefs ->
            if (expected != null && prefs[KEY_USERNAME] != expected.username) return@edit
            prefs.remove(KEY_CLASSROOM_DEFAULT_AREA)
            prefs.remove(KEY_CLASSROOM_DEFAULT_BUILDING)
            prefs.remove(KEY_CLASSROOM_DEFAULT_BUILDING_NAME)
        }
    }

    suspend fun setCurrentWeek(week: Int, expected: AppPreferences? = null, teachingWeeks: Int? = null): Boolean {
        var applied = false
        store.edit { prefs ->
            if (expected != null && (prefs[KEY_USERNAME] != expected.username ||
                prefs[KEY_STUDENT_ID] != expected.studentId ||
                (prefs[KEY_LAST_LOGIN_AT] ?: 0L) != expected.lastLoginAt ||
                prefs[KEY_YEAR].orEmpty() != expected.year ||
                prefs[KEY_TERM].orEmpty() != expected.term)) return@edit
            val confirmedWeeks = teachingWeeks?.takeIf { it in 1..26 }
            val limit = confirmedWeeks ?: prefs[KEY_SEMESTER_WEEKS] ?: 20
            if (week !in 1..limit) return@edit
            if (confirmedWeeks != null) prefs[KEY_SEMESTER_WEEKS] = confirmedWeeks
            prefs[KEY_CURRENT_WEEK] = week
            prefs[KEY_WEEK_REFERENCE_DATE] = java.time.LocalDate.now(
                java.time.ZoneId.of("Asia/Shanghai")
            ).toString()
            applied = true
        }
        return applied
    }

    suspend fun setDarkTheme(mode: String) { // "system", "dark", "light"
        store.edit { prefs ->
            prefs[KEY_DARK_THEME] = mode
        }
    }

    suspend fun setOfflineMode(enabled: Boolean) {
        store.edit { prefs ->
            prefs[KEY_OFFLINE_MODE] = enabled
        }
    }

    suspend fun setAppearanceScale(font: Boolean, scale: Float) {
        require(scale in (if (font) .75f..1.5f else 0f..2f))
        store.edit { it[if (font) KEY_FONT_SCALE else KEY_RADIUS_SCALE] = scale }
    }

    suspend fun setInterfacePalette(palette: InterfacePalette) {
        store.edit { prefs ->
            if (palette == InterfacePalette.DEFAULT) prefs.remove(KEY_INTERFACE_PALETTE)
            else prefs[KEY_INTERFACE_PALETTE] = palette.key
        }
    }

    suspend fun setLandscape(landscape: Landscape) {
        store.edit { it[KEY_LANDSCAPE] = landscape.name }
    }

    suspend fun setLandscapeMonet(enabled: Boolean) {
        store.edit { it[KEY_LANDSCAPE_MONET] = enabled }
    }

    suspend fun replaceAvatar(
        file: String?,
        kind: String = "STATIC",
        transparent: Boolean = false,
        border: Boolean = !transparent,
        crop: String? = null,
        resetAll: Boolean = false
    ): String? {
        var previous: String? = null
        store.edit {
            previous = it[KEY_AVATAR]
            if (file == null) {
                it.remove(KEY_AVATAR)
                it.remove(KEY_AVATAR_KIND)
                it.remove(KEY_AVATAR_TRANSPARENT)
                it.remove(KEY_AVATAR_BORDER)
                it.remove(KEY_AVATAR_CROP)
            } else {
                it[KEY_AVATAR] = file
                if (kind == "STATIC") it.remove(KEY_AVATAR_KIND) else it[KEY_AVATAR_KIND] = kind
                it[KEY_AVATAR_TRANSPARENT] = transparent
                // 不透明图片始终带正圆形边框；透明图片可由用户决定是否保留边框
                it[KEY_AVATAR_BORDER] = if (!transparent) true else border
                if (crop.isNullOrBlank()) it.remove(KEY_AVATAR_CROP) else it[KEY_AVATAR_CROP] = crop
            }
            if (resetAll) {
                it.remove(KEY_FONT_SCALE)
                it.remove(KEY_RADIUS_SCALE)
                it.remove(KEY_INTERFACE_PALETTE)
                it.remove(KEY_POWER_SAVING_MODE)
                it.remove(KEY_LANDSCAPE_MONET)
                it.remove(KEY_ASSISTANT_NAME)
                it[KEY_LANDSCAPE] = Landscape.AUTO.name
            }
        }
        return previous
    }

    suspend fun setAvatarBorder(enabled: Boolean) {
        store.edit { prefs ->
            if (prefs[KEY_AVATAR] == null) return@edit
            val isTransparent = prefs[KEY_AVATAR_TRANSPARENT] ?: false
            prefs[KEY_AVATAR_BORDER] = if (!isTransparent) true else enabled
        }
    }

    suspend fun setAssistantName(raw: String) {
        val normalized = raw.trim().take(24)
        store.edit { prefs ->
            if (normalized.isEmpty() || normalized == "BetterHRBUST") {
                prefs.remove(KEY_ASSISTANT_NAME)
            } else {
                prefs[KEY_ASSISTANT_NAME] = normalized
            }
        }
    }

    suspend fun replaceCover(
        file: String,
        seed: Int,
        monet: Boolean,
        kind: String = "STATIC",
        playback: String = "LOOP",
        crop: String? = null
    ): String? {
        var previous: String? = null
        store.edit {
            previous = it[KEY_COVER]
            it[KEY_COVER] = file
            it[KEY_LANDSCAPE] = Landscape.CUSTOM.name
            it[KEY_SEED] = seed
            it[KEY_MONET] = monet
            if (kind == "STATIC") it.remove(KEY_COVER_KIND) else it[KEY_COVER_KIND] = kind
            if (playback == "LOOP") it.remove(KEY_COVER_PLAYBACK) else it[KEY_COVER_PLAYBACK] = playback
            if (crop == null) it.remove(KEY_COVER_CROP) else it[KEY_COVER_CROP] = crop
        }
        return previous
    }

    suspend fun setMonetEnabled(enabled: Boolean) {
        store.edit { if (it[KEY_COVER] != null) it[KEY_MONET] = enabled }
    }

    /** 保存桌面小部件全局样式（DEFAULT / MONET / COVER） */
    suspend fun setWidgetStyleMode(mode: String) {
        val normalized = mode.trim().uppercase()
        store.edit { prefs ->
            if (normalized.isEmpty() || normalized == "DEFAULT") prefs.remove(KEY_WIDGET_STYLE_MODE)
            else prefs[KEY_WIDGET_STYLE_MODE] = normalized
        }
    }

    /** 保存概览页自定义布局（卡片顺序 + 顶部视觉区额外高度 + 已移除组件） */
    suspend fun saveDashboardCustomization(
        cardOrder: String,
        headerExtraHeightDp: Float,
        hiddenItems: String = ""
    ) {
        store.edit { prefs ->
            if (cardOrder.isBlank()) prefs.remove(KEY_DASHBOARD_CARD_ORDER)
            else prefs[KEY_DASHBOARD_CARD_ORDER] = cardOrder
            if (hiddenItems.isBlank()) prefs.remove(KEY_DASHBOARD_HIDDEN_ITEMS)
            else prefs[KEY_DASHBOARD_HIDDEN_ITEMS] = hiddenItems
            if (!headerExtraHeightDp.isFinite() || kotlin.math.abs(headerExtraHeightDp) < 0.25f) {
                prefs.remove(KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP)
            } else {
                prefs[KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP] = headerExtraHeightDp
            }
        }
    }

    /** 单独保存概览页顶部视觉区额外高度（供封面预览保存时同步持久化） */
    suspend fun setDashboardHeaderExtraHeightDp(extraHeightDp: Float) {
        store.edit { prefs ->
            if (!extraHeightDp.isFinite() || kotlin.math.abs(extraHeightDp) < 0.25f) {
                prefs.remove(KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP)
            } else {
                prefs[KEY_DASHBOARD_HEADER_EXTRA_HEIGHT_DP] = extraHeightDp
            }
        }
    }

    suspend fun clearCover(file: String) {
        store.edit {
            // An earlier failed decode must never clear a newer selection.
            if (it[KEY_COVER] == file) {
                it.remove(KEY_COVER)
                it.remove(KEY_SEED)
                it.remove(KEY_MONET)
                it.remove(KEY_COVER_KIND)
                it.remove(KEY_COVER_PLAYBACK)
                it.remove(KEY_COVER_CROP)
            }
        }
    }

    /**
     * 保存教务接入根地址（空串或官方默认地址均归一化清除，回退为校园网直连）。
     * 属于网络接入偏好，退出教务登录时不清除。
     */
    suspend fun setAcademicBaseUrl(raw: String) {
        val trimmed = raw.trim()
        store.edit { prefs ->
            if (trimmed.isEmpty() ||
                com.glassous.betterhrbust.core.network.AcademicHttpClient.isOfficialBase(trimmed)
            ) {
                prefs.remove(KEY_ACADEMIC_BASE_URL)
            } else {
                prefs[KEY_ACADEMIC_BASE_URL] =
                    com.glassous.betterhrbust.core.network.AcademicHttpClient.normalizeBaseUrl(trimmed)
            }
        }
    }

    /** 保存应用语言偏好："system"（跟随系统）/ "zh-CN" / "en"。 */
    suspend fun setAppLanguage(code: String) {
        val normalized = code.trim().ifBlank { "system" }
        store.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = normalized
        }
    }

    /**
     * 退出登录时清理会话数据。
     * 保留「账号」以便下次登录免输入学号；勾选过「记住密码」时凭证同样保留，
     * 便于重新登录自动填入（取消勾选时由 [clearSavedCredential] 立即清除）。
     */
    suspend fun clearSession() {
        store.edit { prefs ->
            prefs.remove(KEY_SEMESTER_WEEKS)
            prefs.remove(KEY_WEEK_REFERENCE_DATE)
            prefs.remove(KEY_CURRENT_WEEK)
            prefs.remove(KEY_SELECTED_WEEK)
            prefs.remove(KEY_STUDENT_ID)
            prefs.remove(KEY_YEAR)
            prefs.remove(KEY_TERM)
            prefs.remove(KEY_LAST_LOGIN_AT)
            prefs.remove(KEY_LAST_PROMPT_AT)
            prefs.remove(KEY_LAST_FULL_SYNC_DATE)
            prefs.remove(KEY_SESSION_EXPIRED)
            prefs.remove(KEY_REAL_NAME)
        }
    }
}
