// Package model 定义桌面端写入本地缓存的领域模型与宽松反序列化。
//
// 数据来源与图形界面、命令行完全一致：`storage.json` 是一个
// `map[string]string`，其中每个值本身又是前端 `JSON.stringify` 后的字符串。
// 结构体字段名与前端缓存逐字对应（camelCase），本包不做任何业务计算。
//
// 解析策略与旧 Rust 命令行不同，且是有意为之：旧实现反序列化整张列表时，
// 任一条记录字段类型异常就会清空整张表；这里改为逐条解析，坏记录只丢自己。
// 一条脏数据不该让成绩页整页空白。
package model

// 存储键（与前端 `web/src/composables/useAcademicData.js` 的 CACHE_KEYS 一致）。
const (
	KeySessionFlag    = "better_hrbust_has_session"
	KeySessionExpired = "better_hrbust_session_expired"
	KeyLastLogin      = "better_hrbust_last_login_at"
	KeyProfile        = "better_hrbust_cached_profile"
	KeySavedNumber    = "saved_student_number"
	// KeySavedCredential 保存的账号密码（XOR + Base64 混淆）。
	// 终端界面**只判断存在性**，永不读取、输出或转发其内容。
	KeySavedCredential      = "better_hrbust_saved_credential"
	KeySyncMeta             = "better_hrbust_cache_sync_meta"
	KeyScores               = "better_hrbust_cache_scores"
	KeyScoreYears           = "better_hrbust_cache_score_years"
	KeyPlan                 = "better_hrbust_cache_program_plan"
	KeyTimetableCombine     = "better_hrbust_cache_timetable"
	KeyTimetableBase        = "better_hrbust_cache_timetable_base"
	KeyTimetableReschedules = "better_hrbust_cache_timetable_reschedules"
	KeyTimetableCustom      = "better_hrbust_cache_timetable_custom"
	KeyTimetableCancelled   = "better_hrbust_cache_timetable_cancelled"
	KeyExams                = "better_hrbust_cache_exams"
	KeyNotices              = "better_hrbust_cache_notices"
	KeyAcademicTerm         = "better_hrbust_cache_academic_term_scope"
	KeyLegacyOverrideOwner  = "better_hrbust_cache_override_legacy_owner"
	KeyNoticeWeeks          = "better_hrbust_cache_notices_weeks"
	KeyCurrentCourses       = "better_hrbust_cache_current_courses"
	// KeyClassroomOptions 空教室的可选校区/教学楼，前端会写；终端只做只读展示。
	KeyClassroomOptions = "better_hrbust_cache_classroom_options"

	// KeyAcademicBase 自定义教务在线地址（不属于同步数据缓存键，不列入 AllKeys）。
	KeyAcademicBase = "better_hrbust_academic_base"
	// KeyTheme 图形界面与 Web 共享主题模式（light / dark，system 默认删键；不列入 AllKeys）。
	KeyTheme = "better_hrbust_theme"
	// KeyClassroomDefaultBuilding 空教室默认教学楼键值（不列入 AllKeys）。
	KeyClassroomDefaultBuilding = "better_hrbust_classroom_default_building"
	// KeyTimetableHideEmptyWeekend 课表周视图「智能隐藏无课周末」开关（与 Web 同键，默认开启；不列入 AllKeys）。
	KeyTimetableHideEmptyWeekend = "better_hrbust_timetable_hide_empty_weekend"

	// KeyProcessClass 教学进程「我的班级」选择（与 Web 同键同格式 {"name","campus"}；不列入 AllKeys）。
	KeyProcessClass = "better_hrbust_process_class"
	// KeyUpdateCheckedAt 最近一次更新检查时间戳（毫秒字符串，与 Web 同键；不列入 AllKeys）。
	KeyUpdateCheckedAt = "better_hrbust_update_checked_at"
)

// 桌面端现拉数据离线缓存键（桌面私有，值为本端 JSON 信封；不列入 AllKeys，
// 切换教务基址或清理离线缓存时整组删除）。
const (
	KeyCacheClassroomOptions   = "cache_classroom_options"
	KeyCacheClassroomBuildings = "cache_classroom_buildings"
	KeyCacheClassroomSchedule  = "cache_classroom_schedule"
	KeyCacheEvaluationTasks    = "cache_evaluation_tasks"
	KeyCacheSkillTests         = "cache_skill_tests"
	KeyCacheCourseSearch       = "cache_course_search"
	KeyCachePortal             = "cache_portal"
	KeyCacheElectiveSnapshot   = "cache_elective_snapshot"
)

// DesktopCacheKeys 返回全部桌面现拉数据缓存键。
func DesktopCacheKeys() []string {
	return []string{
		KeyCacheClassroomOptions, KeyCacheClassroomBuildings, KeyCacheClassroomSchedule,
		KeyCacheEvaluationTasks, KeyCacheSkillTests, KeyCacheCourseSearch, KeyCachePortal,
		KeyCacheElectiveSnapshot,
	}
}

// IsSensitiveKey 判断键是否属于凭证类：诊断页只报告存在性与长度。
func IsSensitiveKey(key string) bool {
	return key == KeySavedCredential
}

// AllKeys 返回全部已知缓存键，供诊断页按固定顺序展示。
func AllKeys() []string {
	return []string{
		KeySessionFlag, KeySessionExpired, KeyLastLogin,
		KeyProfile, KeySavedNumber, KeySavedCredential,
		KeySyncMeta, KeyScores, KeyScoreYears, KeyPlan,
		KeyTimetableCombine, KeyTimetableBase, KeyExams,
		KeyNotices, KeyNoticeWeeks, KeyCurrentCourses, KeyClassroomOptions,
	}
}
