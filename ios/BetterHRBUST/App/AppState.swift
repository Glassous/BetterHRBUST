import Combine
import Foundation
import SwiftUI
import UIKit

// Keep SwiftSoup documents isolated from SwiftUI. Only value models cross back.
private actor PageParser {
    func parse<T: Sendable>(_ work: @Sendable () -> T) -> T { work() }
}

// Keep route changes and streaming tokens out of AppState.objectWillChange.
// AppState owns both objects for the lifetime of the session.
@MainActor
final class ShellNavigation: ObservableObject {
    @Published var selectedTab: AppTab = .dashboard
    var lastNonAITab: AppTab = .dashboard
    @Published var showAIAssistant = false
    @Published var tabPaths: [AppTab: [SecondaryPage]] = [:]
    @Published var secondaryStack: [SecondaryPage] = []
}

@MainActor
final class AssistantConversation: ObservableObject {
    @Published var messages: [AIMessage] = []
}

@MainActor
final class AppState: ObservableObject {
    let navigation = ShellNavigation()
    let conversation = AssistantConversation()

    @Published var isLoggedIn = false {
        didSet { cachedStats = nil }
    }
    #if DEBUG
    @Published var isDemoMode = false
    /// Capture-only flag from `-screenshot`. Demo data stays on, the marketing banner stays off.
    @Published var screenshotMode = false
    #else
    let isDemoMode = false
    #endif
    static let sessionPromptInterval: TimeInterval = 7 * 24 * 60 * 60
    static let sessionBannerAutoDismissSeconds: TimeInterval = 6

    @Published var sessionExpired = false {
        didSet { PreferenceStore.set(sessionExpired, key: "session_expired") }
    }
    @Published var showSessionBanner = false {
        didSet {
            if showSessionBanner {
                scheduleSessionBannerAutoDismiss()
            } else {
                cancelSessionBannerAutoDismiss()
            }
        }
    }
    private var lastLoginAt: TimeInterval = 0 {
        didSet { PreferenceStore.defaults.set(lastLoginAt, forKey: "last_login_at") }
    }
    private var lastPromptAt: TimeInterval = 0 {
        didSet { PreferenceStore.defaults.set(lastPromptAt, forKey: "last_prompt_at") }
    }
    private var sessionPromptDecided = false
    private var pendingManualSessionPrompt = false
    private var sessionBannerDismissTask: Task<Void, Never>?
    @Published var showGuide = false
    @Published var guideStep = 0
    @Published var pendingOpenAI = false
    @Published var tabBarPlacement: TabBarPlacement? = nil
    @Published var isRegularWidth = false
    @Published var academicSegment = 0
    @Published var academicInitializedForStudent = ""
    @Published var webTarget: WebContainerTarget?
    @Published var pendingTimetableJump: TimetableJumpTarget?
    @Published var connectionMode: ConnectionMode = .direct
    @Published var customBaseUrl = ""
    @Published var appearance: AppearanceMode = .system
    @Published var languagePreference: AppLanguage = .system
    @Published var monetEnabled = true
    @Published var coverImage: UIImage?
    @Published var coverSeed: Color = AppTheme.brand
    @Published var landscapeTheme: LandscapeTheme = .auto
    @Published var dashboardCardOrder: [DashboardCardId] = DashboardCardId.defaultOrder
    @Published var dashboardHiddenItems: Set<String> = []
    @Published var dashboardHeaderExtraHeight: CGFloat = DashboardHeaderHeightDefaults.defaultExtra
    @Published var rememberPassword = false
    @Published var username = "" {
        didSet { cachedStats = nil }
    }
    @Published var realName = ""
    @Published var studentId = ""
    @Published var year = ""
    @Published var term = ""
    @Published var currentWeek = 1
    @Published var selectedWeek = 1
    @Published var selectedDay = TimetableLogic.todayDayOfWeek()
    @Published var isSyncing = false
    @Published var syncMessage = ""
    @Published var lastSyncAt: Date?
    @Published var syncBannerText = ""
    @Published var syncBannerIsError = false
    @Published var captchaImage: UIImage?
    @Published var captchaLoading = false
    @Published var captchaFailed = false
    #if DEBUG
    @Published var demoCaptchaCode = MockData.captcha
    #endif
    @Published var profile = PersonalInfo() {
        didSet { cachedStats = nil }
    }
    @Published var courses: [CurrentCourseItem] = []
    @Published var timetable = TimetableResult() {
        didSet { weekCache.removeAll() }
    }
    @Published private(set) var baseTimetable = TimetableResult()
    @Published private(set) var activeTermScope: TimetableAcademicScope?
    @Published private var timetableArchive: TimetableOverrideArchive? {
        didSet { weekCache.removeAll() }
    }
    private var timetableEpoch = 0
    private var timetableSyncEpoch: Int?
    @Published var scores: [ScoreItem] = [] {
        didSet { cachedStats = nil; cachedCredits = nil }
    }
    @Published private(set) var gradeForecastSource: GradeForecastSource?
    @Published private(set) var gradeForecastIdentity: GradeForecastIdentity?
    private var gradeForecastGeneration = 0
    @Published var exams: [ExamItem] = [] {
        didSet { weekCache.removeAll(); cachedUpcoming = nil }
    }
    @Published private(set) var examScheduleOwner = ""
    @Published private(set) var examScheduleCheckedAt: Date? = nil
    @Published private(set) var examHistoryComplete = false
    var processClassScope: String? {
        ConfirmedProcessClass.scope(signedIn: isLoggedIn, username: username,
                                    profileNumber: profile.studentNumber, demo: isDemoMode)
    }
    var confirmedProcessClass: ConfirmedProcessClass? { ConfirmedProcessClass.load(scope: processClassScope) }

    func setTeachingProcessClass(_ choice: ConfirmedProcessClass?, for scope: String?) {
        guard let scope, scope == processClassScope else { return }
        objectWillChange.send()
        ConfirmedProcessClass.save(choice, scope: scope)
    }
    private var examHistoryOwner = ""
    private var examHistoryGeneration = 0
    @Published var curriculum = CurriculumPlanResult() {
        didSet { cachedCredits = nil }
    }
    @Published var notices: [NoticeItem] = []
    var overrides: TimetableOverridesPayload {
        timetableArchive?.current(verifiedTimetableScope()) ?? TimetableOverridesPayload()
    }
    @Published var classroomRooms: [ClassroomRoom] = []
    @Published var classroomOptions = ClassroomQueryOptions()
    @Published var defaultAreaId = ""
    @Published var defaultBuildingId = ""
    @Published var defaultBuildingName = ""
    @Published var courseLibrary: [CourseSearchItem] = []
    @Published var evaluations: [EvaluationTask] = []
    @Published var portalNotices: [PortalListItem] = []
    @Published var portalNews: [PortalListItem] = []
    @Published var portalAchievements: [PortalListItem] = []
    @Published var portalInnovation: [PortalListItem] = []
    @Published var portalHot: [PortalListItem] = []
    @Published var portalFiles: [PortalListItem] = []
    @Published var portalDownloadGroups: [String: [PortalListItem]] = [:]
    @Published var portalUpdatedAt: Date?
    @Published var portalLoading = false
    @Published var portalError = ""
    @Published var resources: ResourceCatalog?
    @Published var teachingProcess: TeachingProcessFile?
    @Published var updateInfo: ReleaseInfo?
    @Published var lastError = ""
    @Published var hideWeekend = true
    @Published var onlyThisWeek = true {
        didSet { weekCache.removeAll() }
    }
    @Published var sectionMode: SectionMode = .combine
    @Published var timetableViewMode: TimetableViewMode = .week
    @Published var rescheduleMode = false
    @Published var aiApiKey = ""
    @Published var aiSettings = AISettings()
    @Published var aiSessions: [AIChatSession] = []
    @Published var activeAISessionId: String?

    let http = AcademicHttpClient()
    let atrust = ATrustClient()

    // Derived data is main-actor confined. Invalidate at the source, including
    // in-place mutations of published arrays, rather than on every view update.
    private var cachedStats: (english: Bool, value: ScoreStats)?
    private var cachedCredits: CreditsProgress?

    var stats: ScoreStats {
        let english = L10n.isEnglish
        if let cachedStats, cachedStats.english == english { return cachedStats.value }
        let account = username.trimmingCharacters(in: .whitespacesAndNewlines)
        let verified = isLoggedIn && !account.isEmpty && profile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines) == account
        let result = GpaCalculator.buildStats(scores, profile: verified ? profile : nil)
        cachedStats = (english, result)
        return result
    }
    var credits: CreditsProgress {
        if let cachedCredits { return cachedCredits }
        let result = GpaCalculator.computeCreditsProgress(scores: scores, groups: curriculum.groups, planTotalCredits: curriculum.totalRequiredCredits)
        cachedCredits = result
        return result
    }
    func refreshExamTimes(now: Date = Date()) {
        var refreshed = exams
        for index in refreshed.indices { AcademicParsers.refreshCountdown(&refreshed[index], now: now) }
        if refreshed != exams { exams = refreshed }
    }

    private var cachedUpcoming: (calendar: Calendar, value: [ExamItem])?
    var upcomingExams: [ExamItem] {
        let calendar = Calendar.current
        if let cachedUpcoming, cachedUpcoming.calendar == calendar { return cachedUpcoming.value }
        let keyed = exams.filter { !$0.isFinished }.map { exam in
            (exam: exam, date: AcademicParsers.parseExamDate(exam.time) ?? .distantFuture,
             start: AcademicParsers.examHours(exam.time)?.start ?? "99")
        }
        let result = keyed.sorted { a, b in
            a.date != b.date ? a.date < b.date : a.start < b.start
        }.map { $0.exam }
        cachedUpcoming = (calendar, result)
        return result
    }
    var finishedExams: [ExamItem] { exams.filter(\.isFinished) }
    private var referenceWeek: Int?
    private var referenceDate: Date?
    @Published private(set) var activeWeek: Int?
    @Published private(set) var teachingCalendar = TeachingCalendar(year: "", term: "", referenceWeek: nil, referenceDate: nil) {
        didSet { weekCache.removeAll() }
    }
    var semesterTotalWeeks: Int { teachingCalendar.total }

    func refreshWeek(reset: Bool = false) {
        let now = Date()
        refreshExamTimes(now: now)
        let follow = reset || selectedWeek == currentWeek
        let previous = currentWeek
        teachingCalendar = TeachingCalendar(year: year, term: term, referenceWeek: referenceWeek, referenceDate: referenceDate, now: now)
        activeWeek = teachingCalendar.week(on: now)
        currentWeek = activeWeek ?? teachingCalendar.semester?.teachingWeeks ?? min(semesterTotalWeeks, max(1, referenceWeek ?? 1))
        if reset || (follow && previous != currentWeek) || selectedWeek > semesterTotalWeeks {
            selectedWeek = currentWeek
            selectedDay = TimetableLogic.todayDayOfWeek(date: now)
        }
        reloadScopedOverrides()
    }

    func nextAgenda(now: Date) -> UpcomingPlan? {
        let lessons = activeWeek.flatMap {
            TimetableLogic.resolveUpcoming(cells: timetable.cells, overrides: overrides,
                                           currentWeek: $0, totalWeeks: semesterTotalWeeks, now: now)
        }
        let pending = upcomingExams
        guard let next = pending.first, let day = AcademicParsers.parseExamDate(next.time) else { return lessons }
        let lessonDate = lessons.flatMap { teachingCalendar.date(week: $0.targetWeek, day: $0.targetDay) }
        if let lessonDate, lessonDate < day { return lessons }
        let weekday = TimetableLogic.todayDayOfWeek(date: day)
        var entries = day == lessonDate ? (lessons?.entries ?? []) : []
        for exam in pending where AcademicParsers.parseExamDate(exam.time) == day {
            let times = AcademicParsers.examHours(exam.time)
            entries.append(TimetableCell(id: "exam-" + exam.id, courseId: exam.courseId, day: weekday,
                sectionIndex: 1, sectionLabel: "", courseName: exam.courseName, courseSeq: "",
                location: exam.location, teacher: "", weeks: "", hoursType: "",
                customStartTime: times?.start ?? "", customEndTime: times?.end ?? "",
                isExam: true, examProperty: exam.property, examTimeText: exam.time))
        }
        func start(_ cell: TimetableCell) -> Int {
            TimetableLogic.minutes(from: TimetableLogic.slotTimeRange(for: cell).start) ?? Int.max
        }
        entries.sort { start($0) < start($1) }
        let today = Calendar.current.isDate(day, inSameDayAs: now)
        let week = teachingCalendar.week(on: day)
        return UpcomingPlan(targetWeek: week ?? currentWeek, targetDay: weekday, isToday: today,
                            isTomorrow: next.countdownDays == 1, isSameWeek: week != nil && week == activeWeek,
                            entries: entries, headerPrefix: today ? L10n.t("今天", "Today") : L10n.shortDate(day),
                            pillLabel: L10n.isEnglish ? "\(entries.count) events" : "\(entries.count) 项安排")
    }

    var aiKeyConfigured: Bool {
        !aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    var showsDemoBanner: Bool {
        #if DEBUG
        isDemoMode && isLoggedIn && !screenshotMode
        #else
        false
        #endif
    }
    var effectiveLanguage: ResolvedLanguage {
        L10n.resolve(preference: languagePreference)
    }
    var effectiveSwiftLocale: Locale {
        effectiveLanguage.swiftLocale
    }

    func setLanguage(_ preference: AppLanguage) {
        L10n.current = L10n.resolve(preference: preference)
        languagePreference = preference
        PreferenceStore.set(preference.rawValue, key: "app_language")
    }

    init() {
        loadPreferences()
        if isLoggedIn {
            restoreCache()
            loadAISessions()
            if !isDemoMode {
                http.restoreSession(owner: username)
                sessionExpired = PreferenceStore.bool("session_expired")
                showSessionBanner = false
            }
        }
        restorePortal()
        resources = BundleJSON.load("resources")
        teachingProcess = BundleJSON.load("teaching-process")
        applyLaunchArguments()
        http.onSessionExpired = { [weak self] in
            Task { @MainActor in
                self?.handleSessionExpired()
            }
        }
        http.onVpnExpired = { [weak self] in
            Task { @MainActor in
                self?.atrust.markDisconnected()
                self?.lastError = L10n.t("校外 aTrust 会话已过期，请重新连接", "Off-Campus aTrust VPN session expired. Please reconnect.")
            }
        }
        http.atrustCookies = atrust.cookies
        http.setBaseUrl(resolvedBaseUrl())
    }

    /// 冷启动只检查已选择的通道。连接失败不能替用户切回校园网或注销统一认证。
    func verifyATrustOnStartup() async {
        #if DEBUG
        if isDemoMode { return }
        #endif
        guard connectionMode == .atrust else { return }
        _ = await atrust.checkOnline()
    }

    func applyLaunchArguments() {
        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if args.contains("-screenshot") {
            screenshotMode = true
        }
        if args.contains("-demo") || args.contains("-uiTesting") || args.contains("-screenshot") {
            enterDemo(skipGuide: args.contains("-skipGuide") || args.contains("-demo") || args.contains("-screenshot"))
        }
        if let idx = args.firstIndex(of: "-tab"), args.indices.contains(idx + 1), let tab = Int(args[idx + 1]), let value = AppTab(rawValue: tab) {
            if value == .ai {
                navigation.showAIAssistant = true
                navigation.selectedTab = .dashboard
            } else {
                navigation.selectedTab = value
                navigation.lastNonAITab = value
            }
        }
        if let idx = args.firstIndex(of: "-page"), args.indices.contains(idx + 1), let page = SecondaryPage(rawValue: args[idx + 1]) {
            if page == .aiAssistant {
                navigation.showAIAssistant = true
            } else {
                openSecondary(page)
            }
        }
        if args.contains("-login") {
            isLoggedIn = false
            isDemoMode = false
            showGuide = false
            captchaImage = UIImage(data: DemoCaptcha.image(code: MockData.captcha))
            demoCaptchaCode = MockData.captcha
        }
        if args.contains("-atrust") {
            connectionMode = .atrust
            examScheduleCheckedAt = nil
            examScheduleOwner = ""
            isLoggedIn = false
        }
        if args.contains("-guide") {
            showGuide = true
            guideStep = 0
        }
        #endif
    }

    func loadPreferences() {
        username = PreferenceStore.string("username")
        realName = PreferenceStore.string("real_name")
        studentId = PreferenceStore.string("student_id")
        customBaseUrl = PreferenceStore.string("academic_base_url")
        if AcademicHttpClient.isATrustBase(customBaseUrl) { connectionMode = .atrust }
        else if !customBaseUrl.isEmpty && !AcademicHttpClient.isOfficialBase(customBaseUrl) { connectionMode = .custom }
        appearance = AppearanceMode(rawValue: PreferenceStore.string("appearance")) ?? .system
        let rawLanguage = PreferenceStore.string("app_language")
        languagePreference = AppLanguage(rawValue: rawLanguage) ?? .system
        L10n.current = L10n.resolve(preference: languagePreference)
        monetEnabled = PreferenceStore.bool("monet", default: true)
        rememberPassword = PreferenceStore.bool("remember_password")
        hideWeekend = PreferenceStore.bool("hide_weekend", default: true)
        onlyThisWeek = PreferenceStore.bool("only_this_week", default: true)
        sectionMode = SectionMode(rawValue: PreferenceStore.string("section_mode")) ?? .combine
        timetableViewMode = TimetableViewMode(rawValue: PreferenceStore.string("timetable_view_mode")) ?? .week
        defaultAreaId = PreferenceStore.string("classroom_default_area")
        defaultBuildingId = PreferenceStore.string("classroom_default_building")
        defaultBuildingName = PreferenceStore.string("classroom_default_building_name")
        currentWeek = 1
        selectedWeek = currentWeek
        aiApiKey = KeychainStore.get("ai_api_key") ?? ""
        if let savedSettings = CacheStore.load(AISettings.self, name: "ai_settings.json") {
            aiSettings = savedSettings
        }
        if let data = PreferenceStore.defaults.data(forKey: "cover_image_data"), let img = UIImage(data: data) {
            coverImage = img
        }
        let savedLandscape = PreferenceStore.string("landscape_theme")
        landscapeTheme = LandscapeTheme.resolve(
            saved: savedLandscape.isEmpty ? nil : savedLandscape,
            hasCover: coverImage != nil
        )
        dashboardCardOrder = DashboardCardId.parseOrder(PreferenceStore.string("dashboard_card_order"))
        dashboardHiddenItems = DashboardHiddenItems.parse(PreferenceStore.string("dashboard_hidden_items"))
        dashboardHeaderExtraHeight = CGFloat(PreferenceStore.defaults.double(forKey: "dashboard_header_extra_height"))
        lastLoginAt = PreferenceStore.defaults.double(forKey: "last_login_at")
        lastPromptAt = PreferenceStore.defaults.double(forKey: "last_prompt_at")
        isLoggedIn = !username.isEmpty && !studentId.isEmpty && PreferenceStore.bool("logged_in")
        #if DEBUG
        isDemoMode = PreferenceStore.bool("demo_mode")
        #endif
        showGuide = isLoggedIn && !PreferenceStore.bool("guide_done")
        http.setBaseUrl(resolvedBaseUrl())
        #if DEBUG
        atrust.demoMode = isDemoMode
        #endif
    }

    func persistPreferences() {
        PreferenceStore.set(username, key: "username")
        PreferenceStore.set(realName, key: "real_name")
        PreferenceStore.set(studentId, key: "student_id")
        PreferenceStore.set(appearance.rawValue, key: "appearance")
        PreferenceStore.set(languagePreference.rawValue, key: "app_language")
        PreferenceStore.set(monetEnabled, key: "monet")
        PreferenceStore.set(rememberPassword, key: "remember_password")
        PreferenceStore.set(hideWeekend, key: "hide_weekend")
        PreferenceStore.set(onlyThisWeek, key: "only_this_week")
        PreferenceStore.set(sectionMode.rawValue, key: "section_mode")
        PreferenceStore.set(timetableViewMode.rawValue, key: "timetable_view_mode")
        PreferenceStore.set(defaultAreaId, key: "classroom_default_area")
        PreferenceStore.set(defaultBuildingId, key: "classroom_default_building")
        PreferenceStore.set(defaultBuildingName, key: "classroom_default_building_name")
        PreferenceStore.set(isLoggedIn, key: "logged_in")
        #if DEBUG
        PreferenceStore.set(isDemoMode, key: "demo_mode")
        #endif
        PreferenceStore.set(resolvedBaseUrl(), key: "academic_base_url")
        PreferenceStore.set(landscapeTheme.rawValue, key: "landscape_theme")
        PreferenceStore.set(DashboardCardId.serializeOrder(dashboardCardOrder), key: "dashboard_card_order")
        PreferenceStore.set(DashboardHiddenItems.serialize(dashboardHiddenItems), key: "dashboard_hidden_items")
        PreferenceStore.defaults.set(Double(dashboardHeaderExtraHeight), forKey: "dashboard_header_extra_height")
        PreferenceStore.defaults.set(lastLoginAt, forKey: "last_login_at")
        PreferenceStore.defaults.set(lastPromptAt, forKey: "last_prompt_at")
    }

    func setLandscapeTheme(_ theme: LandscapeTheme) {
        let resolved = (theme == .custom && coverImage == nil) ? .auto : theme
        landscapeTheme = resolved
        PreferenceStore.set(resolved.rawValue, key: "landscape_theme")
    }

    func saveDashboardCustomization(order: [DashboardCardId], hidden: Set<String>, headerExtraHeight: CGFloat) {
        dashboardCardOrder = order
        dashboardHiddenItems = hidden
        dashboardHeaderExtraHeight = headerExtraHeight
        PreferenceStore.set(DashboardCardId.serializeOrder(order), key: "dashboard_card_order")
        PreferenceStore.set(DashboardHiddenItems.serialize(hidden), key: "dashboard_hidden_items")
        PreferenceStore.defaults.set(Double(headerExtraHeight), forKey: "dashboard_header_extra_height")
    }

    func setCoverImage(_ image: UIImage?, seed: Color? = nil) {
        coverImage = image
        if let seed { coverSeed = seed }
        if let image, let jpeg = image.jpegData(compressionQuality: 0.78) {
            PreferenceStore.defaults.set(jpeg, forKey: "cover_image_data")
            landscapeTheme = .custom
            PreferenceStore.set(LandscapeTheme.custom.rawValue, key: "landscape_theme")
        } else {
            PreferenceStore.defaults.removeObject(forKey: "cover_image_data")
            coverSeed = AppTheme.brand
            if landscapeTheme == .custom {
                landscapeTheme = .auto
                PreferenceStore.set(LandscapeTheme.auto.rawValue, key: "landscape_theme")
            }
        }
    }

    func saveAISettings() {
        CacheStore.save(aiSettings, name: "ai_settings.json")
        if aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            KeychainStore.delete("ai_api_key")
        } else {
            KeychainStore.set(aiApiKey.trimmingCharacters(in: .whitespacesAndNewlines), account: "ai_api_key")
        }
    }

    private var aiSessionCacheName: String {
        "ai_sessions_" + academicPrefix + ".json"
    }

    func loadAISessions() {
        activeAISessionId = nil
        if let saved = CacheStore.load([AIChatSession].self, name: aiSessionCacheName) {
            aiSessions = saved
        } else if timetableRealm == "official", profile.studentNumber == username, !studentId.isEmpty,
                  studentId.allSatisfy({ $0.isNumber }) {
            aiSessions = CacheStore.load([AIChatSession].self, name: "ai_sessions_\(studentId).json") ?? []
            persistAISessions()
        } else {
            aiSessions = []
        }
    }

    func persistAISessions() {
        CacheStore.save(aiSessions, name: aiSessionCacheName)
    }

    func resolvedBaseUrl() -> String {
        switch connectionMode {
        case .direct: return AcademicHttpClient.officialBase
        case .atrust: return AcademicHttpClient.atrustBase
        case .custom: return AcademicHttpClient.normalizeBaseUrl(customBaseUrl)
        }
    }

    func applyConnectionMode(_ mode: ConnectionMode) {
        timetableEpoch += 1
        let priorForecastRealm = gradeForecastIdentity?.realm
            ?? CacheStore.load(GradeForecastIdentity.self, name: GradeForecastIdentity.activeFile)?.realm
            ?? gradeForecastRealm
        connectionMode = mode
        if priorForecastRealm != gradeForecastRealm {
            restorePortal()
            if isLoggedIn {
                restoreCache()
                loadAISessions()
            }
        }
        reloadScopedOverrides()
        http.setBaseUrl(resolvedBaseUrl())
        persistPreferences()
        gradeForecastGeneration += 1
        if priorForecastRealm == gradeForecastRealm { loadGradeForecastSource(owner: username) }
        else { invalidateGradeForecastIdentity() }
    }

    func applyCustomBaseUrl() -> String? {
        guard let normalized = AcademicHttpClient.normalizeBaseUrlOrNull(customBaseUrl) else {
            return L10n.t("请输入合法的 http(s) 教务地址", "Please enter a valid http(s) Academic Portal URL")
        }
        timetableEpoch += 1
        let priorForecastRealm = gradeForecastIdentity?.realm
            ?? CacheStore.load(GradeForecastIdentity.self, name: GradeForecastIdentity.activeFile)?.realm
            ?? gradeForecastRealm
        customBaseUrl = normalized
        if AcademicHttpClient.isOfficialBase(normalized) { connectionMode = .direct }
        else if AcademicHttpClient.isATrustBase(normalized) { connectionMode = .atrust }
        else { connectionMode = .custom }
        if priorForecastRealm != gradeForecastRealm {
            restorePortal()
            if isLoggedIn {
                restoreCache()
                loadAISessions()
            }
        }
        reloadScopedOverrides()
        http.setBaseUrl(normalized)
        persistPreferences()
        gradeForecastGeneration += 1
        if priorForecastRealm == gradeForecastRealm { loadGradeForecastSource(owner: username) }
        else { invalidateGradeForecastIdentity() }
        return nil
    }

    // Direct and aTrust are the same verified school realm; custom endpoints remain separate.
    var gradeForecastRealm: String {
        connectionMode == .custom ? "custom:" + resolvedBaseUrl() : "official"
    }

    // The active source is restored only from a previously verified internal student identity.
    private func invalidateGradeForecastIdentity() {
        gradeForecastIdentity = nil
        gradeForecastSource = nil
        CacheStore.save(Optional<GradeForecastIdentity>.none, name: GradeForecastIdentity.activeFile)
    }

    private func loadGradeForecastSource(owner: String) {
        guard isLoggedIn,
              GradeForecastSource.account(profile.studentNumber) == GradeForecastSource.account(owner),
              let identity = CacheStore.load(GradeForecastIdentity.self, name: GradeForecastIdentity.activeFile),
              identity.matches(owner: owner, realm: gradeForecastRealm, studentID: studentId) else {
            gradeForecastIdentity = nil
            gradeForecastSource = nil
            return
        }
        gradeForecastIdentity = identity
        gradeForecastSource = CacheStore.load(GradeForecastSource.self, name: identity.fileName)
            .flatMap { $0.belongs(to: identity) ? $0 : nil }
    }

    /// Called only after the authenticated current-course page returns its internal student ID.
    private func confirmGradeForecastIdentity(owner: String, realm: String, studentID: String, generation: Int) -> GradeForecastIdentity? {
        guard isLoggedIn, gradeForecastGeneration == generation, gradeForecastRealm == realm,
              GradeForecastSource.account(profile.studentNumber) == owner,
              let identity = GradeForecastIdentity(owner: owner, realm: realm, studentID: studentID),
              identity.matches(owner: username, realm: gradeForecastRealm, studentID: studentId) else { return nil }
        if gradeForecastIdentity != identity {
            gradeForecastIdentity = identity
            gradeForecastSource = CacheStore.load(GradeForecastSource.self, name: identity.fileName)
                .flatMap { $0.belongs(to: identity) ? $0 : nil }
        }
        CacheStore.save(identity, name: GradeForecastIdentity.activeFile)
        return identity
    }

    private func updateGradeForecastSource(identity: GradeForecastIdentity, generation: Int, courses: [CurrentCourseItem]? = nil,
                                           year: String = "", term: String = "", scores: [ScoreItem]? = nil) {
        guard isLoggedIn, gradeForecastGeneration == generation, gradeForecastIdentity == identity,
              identity.matches(owner: username, realm: gradeForecastRealm, studentID: studentId),
              GradeForecastSource.account(profile.studentNumber) == identity.owner else { return }
        let previous = gradeForecastSource.flatMap { $0.belongs(to: identity) ? $0 : nil }
            ?? CacheStore.load(GradeForecastSource.self, name: identity.fileName).flatMap { $0.belongs(to: identity) ? $0 : nil }
        var source = previous ?? GradeForecastSource(identity: identity)
        if let courses { source.updateCourses(courses, year: year, term: term) }
        if let scores { source.updateScores(scores) }
        gradeForecastSource = source
        CacheStore.save(source, name: identity.fileName)
    }

    func clearGradeForecastSource() {
        gradeForecastGeneration += 1
        invalidateGradeForecastIdentity()
        CacheStore.clearGradeForecastSources()
    }

    var academicPrefix: String {
        CacheStore.accountPrefix(realm: timetableRealm, account: username)
    }

    private struct TermData: Codable {
        var timetable: TimetableResult
        var base: TimetableResult
        var courses: [CurrentCourseItem]
        var referenceWeek: Int?
        var referenceDate: Date?
        var evaluations: [EvaluationTask]?
    }

    private var termFile: String {
        let id = SchoolCalendar.normalizeSemesterId(year: year, term: term) ?? "unknown"
        return academicPrefix + id + ".json"
    }

    private func restoreTerm() {
        let stored = CacheStore.load(TermData.self, name: termFile)
        timetable = stored?.timetable ?? TimetableResult()
        baseTimetable = stored?.base ?? TimetableResult()
        courses = stored?.courses ?? []
        evaluations = stored?.evaluations ?? []
        referenceWeek = stored?.referenceWeek
        referenceDate = stored?.referenceDate
        refreshWeek(reset: true)
        reloadScopedOverrides()
    }

    private func selectTerm(_ context: StudentContext) {
        if !context.studentId.isEmpty { studentId = context.studentId }
        guard context.verifiedTerm == true || year.isEmpty,
              let next = SchoolCalendar.normalizeSemesterId(year: context.year, term: context.term) else { return }
        let previous = SchoolCalendar.normalizeSemesterId(year: year, term: term)
        // A legacy unscoped grid remains usable until a replacement actually arrives.
        let keepLegacy = previous == nil && !timetable.cells.isEmpty && timetable.verifiedScope == nil
        year = context.year
        term = context.term
        if previous != next {
            if keepLegacy && CacheStore.load(TermData.self, name: termFile) == nil {
                referenceWeek = nil
                referenceDate = nil
                refreshWeek(reset: true)
            } else {
                restoreTerm()
            }
        }
    }

    func restoreCache() {
        guard isLoggedIn, !username.isEmpty else { return }
        let saved = CacheStore.load(PersonalInfo.self, name: academicPrefix + "profile.json")
        let legacyProfile = CacheStore.load(PersonalInfo.self, name: "profile.json")
        let migrate = saved == nil && timetableRealm == "official" &&
            legacyProfile?.studentNumber == username && !PreferenceStore.bool("migrated_" + academicPrefix)
        let prefix = migrate ? "" : academicPrefix
        let context = CacheStore.load(StudentContext.self, name: prefix + "context.json")
        year = context?.year ?? ""
        term = context?.term ?? ""
        if let id = context?.studentId, !id.isEmpty, studentId.isEmpty || studentId == username { studentId = id }
        profile = saved ?? (migrate ? legacyProfile : nil) ?? PersonalInfo()
        realName = profile.realName
        conversation.messages = []
        courseLibrary = []
        classroomRooms = []
        classroomOptions = ClassroomQueryOptions()
        lastSyncAt = CacheStore.load(Date.self, name: prefix + "last-sync.json")
        restoreTerm()
        if migrate {
            timetable = CacheStore.load(TimetableResult.self, name: "timetable.json") ?? timetable
            baseTimetable = CacheStore.load(TimetableResult.self, name: "timetable-base-v1.json") ?? baseTimetable
            courses = CacheStore.load([CurrentCourseItem].self, name: "courses.json") ?? []
            if let scope = timetable.verifiedScope {
                if scope.account == username && scope.realm == timetableRealm {
                    year = scope.year
                    term = scope.term
                } else {
                    timetable = TimetableResult()
                    baseTimetable = TimetableResult()
                }
            }
        }
        scores = CacheStore.load([ScoreItem].self, name: prefix + "scores.json") ?? []
        let account = username.trimmingCharacters(in: .whitespacesAndNewlines)
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        exams = []
        examHistoryOwner = ""
        examHistoryComplete = false
        if let history = CacheStore.load(ExamHistoryCache.self, name: prefix + "exam-history.json") {
            if history.belongs(to: account) {
                exams = history.records
                examHistoryComplete = history.complete
                examHistoryOwner = account
            }
        } else if migrate, profile.studentNumber == account,
                  let legacy = CacheStore.load([ExamItem].self, name: "exams.json") {
            // The older format cannot establish that every page was fetched.
            exams = legacy
            examHistoryComplete = false
            examHistoryOwner = account
        }
        let beforeFiltering = exams.count
        exams.removeAll { AcademicParsers.isExamPager([$0.courseName, $0.courseId, $0.time, $0.location, $0.property].joined()) }
        if exams.count != beforeFiltering {
            examHistoryComplete = false
            CacheStore.save(ExamHistoryCache(owner: account, records: exams, complete: false), name: academicPrefix + "exam-history.json")
        }
        curriculum = CacheStore.load(CurriculumPlanResult.self, name: prefix + "curriculum.json") ?? CurriculumPlanResult()
        notices = CacheStore.load([NoticeItem].self, name: prefix + "notices.json") ?? []
        refreshWeek(reset: true)
        if migrate {
            persistCache()
            if CacheStore.load(TermData.self, name: termFile) != nil {
                PreferenceStore.set(true, key: "migrated_" + academicPrefix)
            }
        }
        do {
            if let saved = try CacheStore.loadTimetableArchive() {
                timetableArchive = saved
            } else {
                var created = TimetableOverrideArchive()
                if !isDemoMode, timetableRealm == "official", !username.isEmpty, !studentId.isEmpty,
                   profile.studentNumber == username {
                    created.legacyOwner = TimetableAcademicScope.key([timetableRealm, username, studentId])
                    created.legacy = CacheStore.load(TimetableOverridesPayload.self, name: "overrides.json") ?? TimetableOverridesPayload()
                }
                try CacheStore.saveTimetableArchive(created)
                timetableArchive = created
            }
        } catch {
            timetableArchive = nil
        }
        if !account.isEmpty && !profile.studentNumber.isEmpty && account != profile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines) {
            timetable = TimetableResult()
            baseTimetable = TimetableResult()
            scores = []
            courses = []
            curriculum = CurriculumPlanResult()
        }
        reloadScopedOverrides()
        if let scope = activeTermScope, year != scope.year || term != scope.term {
            year = scope.year
            term = scope.term
            refreshWeek(reset: true)
        }
        loadGradeForecastSource(owner: username)
    }

    func clearExamHistory() {
        examHistoryGeneration += 1
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        exams = []
        examHistoryOwner = ""
        examHistoryComplete = false
    }

    private func persistTerm() {
        guard isLoggedIn, !username.isEmpty, profile.studentNumber == username else { return }
        let snapshot = TermData(timetable: timetable, base: baseTimetable, courses: courses,
                                referenceWeek: referenceWeek, referenceDate: referenceDate, evaluations: evaluations)
        CacheStore.save(snapshot, name: termFile)
        let prefix = academicPrefix
        CacheStore.save(StudentContext(studentId: studentId, year: year, term: term), name: prefix + "context.json")
    }

    func persistCache() {
        guard isLoggedIn, !username.isEmpty, profile.studentNumber == username else { return }
        persistTerm()
        let prefix = academicPrefix
        CacheStore.save(scores, name: prefix + "scores.json")
        if examHistoryOwner == username {
            CacheStore.save(ExamHistoryCache(owner: username, records: exams, complete: examHistoryComplete), name: prefix + "exam-history.json")
        }
        CacheStore.save(profile, name: prefix + "profile.json")
        CacheStore.save(curriculum, name: prefix + "curriculum.json")
        CacheStore.save(notices, name: prefix + "notices.json")
        if let lastSyncAt { CacheStore.save(lastSyncAt, name: prefix + "last-sync.json") }
    }

    #if DEBUG
    func enterDemo(skipGuide: Bool) {
        timetableEpoch += 1
        isDemoMode = true
        atrust.demoMode = true
        isLoggedIn = true
        sessionExpired = false
        showSessionBanner = false
        username = MockData.studentNumber
        studentId = "10001"
        realName = MockData.profile.realName
        profile = MockData.profile
        courses = MockData.courses
        timetable = MockData.timetable
        baseTimetable = MockData.timetable
        year = "46"
        term = "2"
        let demoContext = StudentContext(studentId: studentId, year: year, term: term, verifiedTerm: true)
        if let scope = TimetableAcademicScope.verify(realm: timetableRealm, account: username,
                profileAccount: profile.studentNumber, context: demoContext, calendar: SchoolCalendar.load(), now: Date()) {
            let pair = UUID().uuidString
            timetable.completeGrid = true
            timetable.verifiedScope = scope
            timetable.syncPairID = pair
            baseTimetable.completeGrid = true
            baseTimetable.verifiedScope = scope
            baseTimetable.syncPairID = pair
        }
        reloadScopedOverrides()
        scores = MockData.scores
        exams = MockData.exams
        examHistoryOwner = username
        examHistoryComplete = true
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        curriculum = MockData.curriculum
        notices = MockData.notices
        classroomOptions = MockData.classroomOptions
        classroomRooms = MockData.classrooms
        courseLibrary = MockData.courseLibrary
        evaluations = MockData.evaluations
        portalNotices = MockData.portalNotices
        portalNews = MockData.portalNews
        portalAchievements = MockData.portalAchievements
        portalInnovation = MockData.portalInnovation
        portalHot = MockData.portalHot
        portalFiles = MockData.portalFiles
        portalDownloadGroups = [
            "教学大纲模板": MockData.portalFiles.filter { $0.column == "教学大纲模板" },
            "学生证与缓考": MockData.portalFiles.filter { $0.column == "学生证与缓考" }
        ]
        portalUpdatedAt = Date()
        gradeForecastGeneration += 1
        invalidateGradeForecastIdentity()
        refreshWeek(reset: true)
        selectedWeek = currentWeek
        selectedDay = TimetableLogic.todayDayOfWeek()
        lastSyncAt = Date()
        if skipGuide { PreferenceStore.set(true, key: "guide_done") }
        showGuide = !skipGuide && !PreferenceStore.bool("guide_done")
        loadAISessions()
        persistPreferences()
        persistCache()
    }
    #endif

    func refreshCaptcha() async {
        lastError = ""
        captchaLoading = true
        if !isLoggedIn { http.forgetSession() }
        captchaFailed = false
        defer { captchaLoading = false }
        #if DEBUG
        if isDemoMode || ProcessInfo.processInfo.arguments.contains("-login") {
            demoCaptchaCode = MockData.captcha
            captchaImage = UIImage(data: DemoCaptcha.image(code: demoCaptchaCode))
            return
        }
        #endif
        if connectionMode == .atrust && !atrust.status.connected {
            lastError = L10n.t("请先连接校外 aTrust，再获取教务验证码。", "Connect Off-Campus aTrust VPN before fetching the captcha.")
            captchaImage = nil
            captchaFailed = true
            return
        }
        do {
            let data = try await http.downloadCaptcha()
            if let img = UIImage(data: data) {
                captchaImage = img
                captchaFailed = false
            } else {
                captchaImage = nil
                captchaFailed = true
                lastError = L10n.t("验证码图片无效，请重试。", "Invalid captcha image. Please try again.")
            }
        } catch {
            captchaFailed = true
            lastError = (error as? AcademicError)?.errorDescription ?? L10n.t("暂时无法取得教务验证码，请稍后重试。", "Unable to fetch the captcha right now. Please try again.")
        }
    }

    func login(username: String, password: String, captcha: String) async -> String? {
        if username.isEmpty || password.isEmpty { return L10n.t("请输入学号和密码", "Please enter your student ID and password") }
        if captcha.count != 4 { return L10n.t("请输入 4 位验证码", "Please enter the 4-digit captcha") }
        if captchaImage == nil { return L10n.t("请先获取验证码", "Please fetch the captcha first") }
        #if DEBUG
        if isDemoMode || (captcha == MockData.captcha && password == MockData.password) {
            enterDemo(skipGuide: false)
            if rememberPassword { KeychainStore.set(password, account: "saved_password") }
            return nil
        }
        #endif
        timetableEpoch += 1
        let requestEpoch = timetableEpoch
        do {
            let html = try await http.login(username: username, password: password, captcha: captcha)
            guard requestEpoch == timetableEpoch else { return L10n.t("登录已取消，请重新操作", "Sign-in was canceled. Please try again.") }
            if AcademicParsers.isLoginPage(html) {
                return AcademicParsers.parseLoginFailureReason(html)
            }
            let infoHtml = try await http.get("showPersonalInfo.do", preferred: .utf8)
            guard requestEpoch == timetableEpoch else { return L10n.t("登录已取消，请重新操作", "Sign-in was canceled. Please try again.") }
            let info = AcademicParsers.parsePersonalInfo(infoHtml)
            let trimmedNumber = info.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmedNumber.isEmpty {
                return L10n.t("教务个人资料页缺少账号字段，请重试登录", "Student ID missing from profile page. Please sign in again.")
            }
            if trimmedNumber != username.trimmingCharacters(in: .whitespacesAndNewlines) {
                await http.logout()
                return L10n.t("登录账号与学籍信息不一致", "Signed-in account does not match enrollment record.")
            }
            let contextHtml = try await http.get("student/currcourse/currcourse.jsdo", preferred: CharsetDecoder.gbk)
            guard requestEpoch == timetableEpoch else { return L10n.t("登录已取消，请重新操作", "Sign-in was canceled. Please try again.") }
            let context = AcademicParsers.parseStudentContext(contextHtml)
            examHistoryGeneration += 1
            self.username = trimmedNumber
            self.studentId = context.studentId.isEmpty ? trimmedNumber : context.studentId
            self.isLoggedIn = true
            #if DEBUG
            self.isDemoMode = false
            #endif
            restoreCache()
            self.profile = info
            self.realName = info.realName
            selectTerm(context)
            if !context.courses.isEmpty { self.courses = context.courses }
            http.persistSession(owner: trimmedNumber)
            let observed = TimetableAcademicScope.verify(realm: timetableRealm, account: self.username,
                profileAccount: info.studentNumber, context: context, calendar: SchoolCalendar.load(), now: Date())
            observeTimetableTerm(observed, context: context)
            // Same account signing in again: keep the cached term when the context page is temporarily unusable.
            if observed == nil, context.studentId.isEmpty, let kept = timetable.verifiedScope {
                self.studentId = kept.studentId
                self.year = kept.year
                self.term = kept.term
            }
            self.lastLoginAt = Date().timeIntervalSince1970
            self.resetSessionPromptState()
            self.academicInitializedForStudent = ""
            if rememberPassword {
                KeychainStore.set(password, account: "saved_password")
            } else {
                KeychainStore.delete("saved_password")
            }
            loadAISessions()
            persistCache()
            persistPreferences()
            gradeForecastGeneration += 1
            invalidateGradeForecastIdentity()
            if !AcademicParsers.isLoginPage(contextHtml),
               let identity = confirmGradeForecastIdentity(owner: trimmedNumber, realm: gradeForecastRealm,
                                                            studentID: context.studentId, generation: gradeForecastGeneration),
               !context.courses.isEmpty {
                updateGradeForecastSource(identity: identity, generation: gradeForecastGeneration,
                                          courses: context.courses, year: context.year, term: context.term)
            }
            await syncAll(manual: false)
            guard requestEpoch == timetableEpoch else { return L10n.t("登录已取消，请重新操作", "Sign-in was canceled. Please try again.") }
            showGuide = !PreferenceStore.bool("guide_done")
            return nil
        } catch {
            return (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    func logout() async {
        timetableEpoch += 1
        examHistoryGeneration += 1
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        let wasDemo = isDemoMode
        isLoggedIn = false
        timetable = TimetableResult()
        baseTimetable = TimetableResult()
        scores = []
        courses = []
        curriculum = CurriculumPlanResult()
        exams = []
        notices = []
        evaluations = []
        classroomRooms = []
        examHistoryOwner = ""
        examHistoryComplete = false
        reloadScopedOverrides()
        profile = PersonalInfo()
        realName = ""
        aiSessions = []
        conversation.messages = []
        courseLibrary = []
        classroomOptions = ClassroomQueryOptions()
        webTarget = nil
        lastSyncAt = nil
        lastLoginAt = 0
        lastPromptAt = 0
        resetSessionPromptState()
        http.forgetSession(clearCookies: false)
        #if DEBUG
        isDemoMode = false
        #endif
        navigation.selectedTab = .dashboard
        navigation.lastNonAITab = .dashboard
        navigation.showAIAssistant = false
        pendingOpenAI = false
        navigation.secondaryStack.removeAll()
        navigation.tabPaths.removeAll()
        gradeForecastGeneration += 1
        invalidateGradeForecastIdentity()
        PreferenceStore.set(false, key: "logged_in")
        #if DEBUG
        PreferenceStore.set(false, key: "demo_mode")
        #endif
        persistPreferences()
        if !wasDemo { await http.logout() }
    }

    func syncAll(manual: Bool) async {
        guard isLoggedIn else { return }
        let requestEpoch = timetableEpoch
        guard timetableSyncEpoch != requestEpoch else { return }
        timetableSyncEpoch = requestEpoch
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        isSyncing = true
        syncMessage = L10n.t("正在同步教务数据", "Syncing academic data")
        defer {
            if timetableSyncEpoch == requestEpoch {
                timetableSyncEpoch = nil
                isSyncing = false
                syncMessage = ""
            }
        }
        #if DEBUG
        if isDemoMode {
            exams = MockData.exams
            examHistoryOwner = username
            examHistoryComplete = true
            lastSyncAt = Date()
            if manual { showSyncBanner(L10n.t("同步完成（演示数据）", "Sync complete (demo data)"), isError: false) }
            persistCache()
            return
        }
        #endif
        if connectionMode == .atrust && !atrust.hasWebProxyToken() {
            let msg = L10n.t("校外 aTrust 未连接，请先连接 aTrust 后再同步", "Off-Campus aTrust VPN is disconnected. Connect aTrust before syncing.")
            lastError = msg
            if manual { showSyncBanner(msg, isError: true) }
            return
        }
        if manual {
            pendingManualSessionPrompt = true
        }
        gradeForecastGeneration += 1
        let forecastOwner = GradeForecastSource.account(username)
        let forecastGeneration = gradeForecastGeneration
        let forecastRealm = gradeForecastRealm
        var forecastIdentity: GradeForecastIdentity?
        do {
            // 1. 先核验教务会话与档案，会话失效或 VPN 过期时立即给出准确提示
            let syncingAccount = username.trimmingCharacters(in: .whitespacesAndNewlines)
            let examGeneration = examHistoryGeneration
            let profileHtml = try await http.get("showPersonalInfo.do", preferred: .utf8)
            guard requestEpoch == timetableEpoch, isLoggedIn, examGeneration == examHistoryGeneration else { return }
            let parsedProfile = AcademicParsers.parsePersonalInfo(profileHtml)
            let returnedAccount = parsedProfile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !returnedAccount.isEmpty else {
                throw AcademicError.message(L10n.t("教务资料暂时不可用，已保留离线数据", "Profile unavailable. Offline data retained."))
            }
            guard returnedAccount == syncingAccount else {
                throw AcademicError.sessionExpired
            }
            profile = parsedProfile
            CacheStore.save(profile, name: academicPrefix + "profile.json")
            realName = parsedProfile.realName

            // 2. 获取学生上下文（currcourse 不可用时回退学籍页与成绩页，避免拖垮课表同步）
            var warnings: [String] = []
            var observedTerm: TimetableAcademicScope?
            var observedContext: StudentContext?
            if let courseHtml = try? await http.get("student/currcourse/currcourse.jsdo", preferred: CharsetDecoder.gbk, sessionSensitive: false),
               !AcademicParsers.isLoginPage(courseHtml) {
                guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                let context = AcademicParsers.parseStudentContext(courseHtml)
                observedContext = context
                observedTerm = TimetableAcademicScope.verify(realm: timetableRealm, account: username,
                    profileAccount: parsedProfile.studentNumber, context: context, calendar: SchoolCalendar.load(), now: Date())
                selectTerm(context)
                if !forecastOwner.isEmpty && GradeForecastSource.account(parsedProfile.studentNumber) == forecastOwner {
                    if context.studentId.isEmpty {
                        // A successful page without an internal ID cannot corroborate an earlier session identity.
                        if gradeForecastGeneration == forecastGeneration { invalidateGradeForecastIdentity() }
                    } else {
                        forecastIdentity = confirmGradeForecastIdentity(owner: forecastOwner, realm: forecastRealm,
                                                                        studentID: context.studentId, generation: forecastGeneration)
                    }
                }
                if !context.courses.isEmpty {
                    courses = context.courses
                    if let identity = forecastIdentity {
                        updateGradeForecastSource(identity: identity, generation: forecastGeneration,
                                                  courses: context.courses, year: context.year, term: context.term)
                    }
                }
            }
            guard requestEpoch == timetableEpoch, isLoggedIn else { return }
            observeTimetableTerm(observedTerm, context: observedContext)
            refreshWeek()
            persistCache()
            // A temporarily unavailable context page should not drop an already verified term.
            let syncScope = observedTerm ?? (observedContext?.studentId.isEmpty ?? true ? verifiedTimetableScope() : nil)
            if studentId.isEmpty,
               let modifyHtml = try? await http.get("student/studentinfo/studentInfoModifyIndex.do", preferred: CharsetDecoder.gbk, sessionSensitive: false),
               let fallbackId = modifyHtml.firstMatch(#"name=["']stuUserId["'][^>]*value=["'](\d+)["']"#)
                   ?? modifyHtml.firstMatch(#"value=["'](\d+)["'][^>]*name=["']stuUserId["']"#) {
                guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                studentId = fallbackId
            }

            // 3. 成绩改用 GET（与桌面端一致），支持 aTrust /verify 透明续签
            let scoresUrl = "manager/score/studentOwnScore.do?year=&term=&prop=&groupName=&para=0&sortColumn="
            do {
                let scoresHtml = try await http.get(scoresUrl, preferred: .utf8)
                guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                let scoreResult = AcademicParsers.parseScores(scoresHtml)
                if !scoreResult.scores.isEmpty {
                    scores = scoreResult.scores
                    CacheStore.save(scores, name: academicPrefix + "scores.json")
                    if let identity = forecastIdentity {
                        updateGradeForecastSource(identity: identity, generation: forecastGeneration, scores: scoreResult.scores)
                    }
                }
                if year.isEmpty, let y = scoresHtml.firstMatch(#"<select[^>]*name=["']year["'][\s\S]*?<option[^>]*selected[^>]*value=["'](\d+)["']"#) {
                    year = y
                }
                if term.isEmpty, let t = scoresHtml.firstMatch(#"<select[^>]*name=["']term["'][\s\S]*?<option[^>]*selected[^>]*value=["']([12])["']"#) {
                    term = t
                }
            } catch let e as AcademicError {
                if case .sessionExpired = e { throw e }
                if case .vpnExpired = e { throw e }
                warnings.append(L10n.t("成绩", "Grades"))
            } catch {
                warnings.append(L10n.t("成绩", "Grades"))
            }

            if !studentId.isEmpty && !year.isEmpty && !term.isEmpty {
                do {
                    let path = "manager/coursearrange/showTimetable.do?id=\(studentId)&yearid=\(year)&termid=\(term)&timetableType=STUDENT&sectionType="
                    let timetableHtml = try await http.get(path + "COMBINE", preferred: CharsetDecoder.gbk)
                    guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                    var combine = AcademicParsers.parseTimetable(timetableHtml, expectedRows: 6)
                    var baseResult: TimetableResult?
                    do {
                        let baseHtml = try await http.get(path + "BASE", preferred: CharsetDecoder.gbk)
                        baseResult = AcademicParsers.parseTimetable(baseHtml, expectedRows: 12)
                    } catch let e as AcademicError {
                        if case .sessionExpired = e { throw e }
                        if case .vpnExpired = e { throw e }
                    } catch is CancellationError {
                        throw CancellationError()
                    } catch {}
                    guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                    defer { persistTerm() }
                    let keptScope = verifiedTimetableScope().flatMap { $0.year == year && $0.term == term ? $0 : nil }
                    if combine.cells.isEmpty && combine.unarranged.isEmpty && !timetable.cells.isEmpty {
                        warnings.append(L10n.t("课表为空，已保留上次记录", "Empty schedule, kept previous data"))
                    } else if var base = baseResult, TimetableAcademicScope.verifyTables(combine: combine, base: base) {
                        if let scope = syncScope, scope.studentId == studentId && scope.year == year && scope.term == term {
                            let pair = UUID().uuidString
                            combine.verifiedScope = scope
                            combine.syncPairID = pair
                            base.verifiedScope = scope
                            base.syncPairID = pair
                        }
                        timetable = combine
                        baseTimetable = base
                        reloadScopedOverrides()
                    } else if keptScope != nil {
                        // Keep the last verified pair of this term so local classes stay visible and editable.
                        warnings.append(L10n.t("课表", "Schedule"))
                    } else if combine.completeGrid == true
                                || (timetable.cells.isEmpty && !(combine.cells.isEmpty && combine.unarranged.isEmpty)) {
                        // Keep showing the fetched COMBINE timetable, but leave editing disabled until BASE verifies.
                        combine.verifiedScope = nil
                        timetable = combine
                        baseTimetable = TimetableResult()
                        reloadScopedOverrides()
                        warnings.append(L10n.t("课表校验", "Schedule verification"))
                    } else {
                        // Error pages parse to an empty grid and must not replace the cached timetable.
                        warnings.append(L10n.t("课表", "Schedule"))
                    }
                } catch let e as AcademicError {
                    if case .sessionExpired = e { throw e }
                    if case .vpnExpired = e { throw e }
                    warnings.append(L10n.t("课表", "Schedule"))
                } catch {
                    warnings.append(L10n.t("课表", "Schedule"))
                }
            } else {
                warnings.append(L10n.t("课表", "Schedule"))
            }

            guard examGeneration == examHistoryGeneration else { return }
            do {
                if examHistoryOwner != syncingAccount {
                    exams = []
                    examHistoryOwner = syncingAccount
                    examHistoryComplete = false
                }
                let fetched = try await AcademicParsers.fetchCompleteExamHistory { page in
                    guard self.examHistoryGeneration == examGeneration else { throw CancellationError() }
                    return try await self.http.get(
                        "manager/examstu/studentQueryAllExam.do?pagingNumberPerVLID=100&pagingPageVLID=\(page)",
                        preferred: .utf8
                    )
                }
                guard requestEpoch == timetableEpoch, isLoggedIn, examGeneration == examHistoryGeneration else { return }
                exams = fetched
                examHistoryComplete = true
                CacheStore.save(ExamHistoryCache(owner: syncingAccount, records: exams, complete: true), name: academicPrefix + "exam-history.json")
                if !studentId.isEmpty {
                    examScheduleOwner = studentId
                    examScheduleCheckedAt = Date()
                }
            } catch is CancellationError {
                return
            } catch let e as AcademicError {
                guard examGeneration == examHistoryGeneration else { return }
                examHistoryComplete = false
                if case .sessionExpired = e { throw e }
                if case .vpnExpired = e { throw e }
                warnings.append(L10n.t("考试", "Exams"))
            } catch {
                guard examGeneration == examHistoryGeneration else { return }
                examHistoryComplete = false
                warnings.append(L10n.t("考试", "Exams"))
            }

            do {
                let noticeHtml = try await http.get("calendarinfo/viewCalendarInfo.do", preferred: .utf8)
                guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                let calendar = AcademicParsers.parseCalendarInfo(noticeHtml)
                if !calendar.notices.isEmpty { notices = calendar.notices }
                if let week = calendar.currentWeek, (1...semesterTotalWeeks).contains(week), teachingCalendar.allowsReference {
                    referenceWeek = week
                    referenceDate = Date()
                }
                refreshWeek()
                persistTerm()
                CacheStore.save(notices, name: academicPrefix + "notices.json")
            } catch let e as AcademicError {
                if case .sessionExpired = e { throw e }
                if case .vpnExpired = e { throw e }
                warnings.append(L10n.t("公告", "Notices"))
            } catch {
                warnings.append(L10n.t("公告", "Notices"))
            }

            if let jump = try? await http.get("manager/studyschedule/studentSelfSchedule.jsdo", preferred: CharsetDecoder.gbk, sessionSensitive: false),
               !AcademicParsers.isLoginPage(jump) {
                guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                var planPath = "manager/studyschedule/studentScheduleShowByTerm.do?z=z"
                if let rawEncId = jump.firstMatch(#"studentId=([^&"'<>]+)"#) {
                    let encodedId = rawEncId
                        .replacingOccurrences(of: "%2B", with: "+")
                        .addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"))
                        ?? rawEncId
                    planPath += "&studentId=\(encodedId)"
                }
                if let planHtml = try? await http.get(planPath, preferred: CharsetDecoder.gbk, sessionSensitive: false),
                   !AcademicParsers.isLoginPage(planHtml) {
                    guard requestEpoch == timetableEpoch, isLoggedIn else { return }
                    let parsedPlan = AcademicParsers.parseCurriculumPlan(planHtml)
                    if !parsedPlan.groups.isEmpty { curriculum = parsedPlan }
                }
            }

            guard requestEpoch == timetableEpoch, isLoggedIn, examGeneration == examHistoryGeneration else { return }
            resetSessionPromptState()
            lastSyncAt = Date()
            lastError = ""
            if !warnings.isEmpty {
                showSyncBanner(L10n.isEnglish ? "Sync complete (not updated: \(warnings.joined(separator: ", ")))" : "同步完成（部分项未更新：\(warnings.joined(separator: "、"))）", isError: false)
            } else if manual {
                showSyncBanner(L10n.t("同步完成", "Sync Complete"), isError: false)
            }
            persistCache()
            persistPreferences()
        } catch {
            guard requestEpoch == timetableEpoch, isLoggedIn else { return }
            if case AcademicError.sessionExpired = error as? AcademicError ?? .message("") {
                let msg = (connectionMode == .atrust && atrust.status.connected)
                    ? L10n.t("aTrust 已连接，但教务登录已过期，请重新登录教务（输入验证码）", "aTrust is connected, but your Academic Portal session expired. Please sign in again.")
                    : L10n.t("教务会话已过期，请重新登录", "Academic Portal session expired. Please sign in again.")
                lastError = msg
                http.forgetSession()
                handleSessionExpired(manual: manual)
                if manual { showSyncBanner(msg, isError: true) }
            } else {
                pendingManualSessionPrompt = false
                let msg = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
                lastError = msg
                if manual { showSyncBanner(L10n.isEnglish ? "Sync failed: \(msg)" : "同步失败：\(msg)", isError: true) }
            }
        }
    }

    /// 冷启动离线检查：不发起任何网络请求，距上次登录 / 上次提示满 7 天时弹出一次提示横幅。
    func checkWeeklyReLoginPrompt() {
        guard isLoggedIn, !isDemoMode, !username.isEmpty, !studentId.isEmpty else { return }
        let now = Date().timeIntervalSince1970
        let base = max(lastLoginAt, lastPromptAt)
        if base <= 0 || (now - base) >= Self.sessionPromptInterval {
            lastPromptAt = now
            withAnimation(.easeInOut(duration: 0.25)) {
                showSessionBanner = true
            }
        }
    }

    /// 会话失效提示判定（对齐 Android 一周节流逻辑）。
    /// - 手动刷新失败时无条件提示；
    /// - 非手动刷新时，距上次登录 / 上次提示满 7 天才提示，且同一进程内本轮失效只判定一次。
    func handleSessionExpired(manual: Bool? = nil) {
        guard isLoggedIn, !isDemoMode else { return }
        let isManual: Bool
        if let manual {
            pendingManualSessionPrompt = false
            isManual = manual
        } else {
            isManual = pendingManualSessionPrompt
            pendingManualSessionPrompt = false
        }
        sessionExpired = true
        if sessionPromptDecided && !isManual { return }
        sessionPromptDecided = true
        let now = Date().timeIntervalSince1970
        let base = max(lastLoginAt, lastPromptAt)
        if isManual || base <= 0 || (now - base) >= Self.sessionPromptInterval {
            lastPromptAt = now
            withAnimation(.easeInOut(duration: 0.25)) {
                showSessionBanner = true
            }
        }
    }

    func dismissSessionBanner() {
        withAnimation(.easeInOut(duration: 0.25)) {
            showSessionBanner = false
        }
    }

    private func resetSessionPromptState() {
        sessionExpired = false
        sessionPromptDecided = false
        pendingManualSessionPrompt = false
        showSessionBanner = false
    }

    private func scheduleSessionBannerAutoDismiss() {
        sessionBannerDismissTask?.cancel()
        sessionBannerDismissTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(Self.sessionBannerAutoDismissSeconds * 1_000_000_000))
            guard !Task.isCancelled, let self, self.showSessionBanner else { return }
            withAnimation(.easeInOut(duration: 0.25)) {
                self.showSessionBanner = false
            }
        }
    }

    private func cancelSessionBannerAutoDismiss() {
        sessionBannerDismissTask?.cancel()
        sessionBannerDismissTask = nil
    }

    private func showSyncBanner(_ text: String, isError: Bool) {
        syncBannerText = text
        syncBannerIsError = isError
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            if self.syncBannerText == text {
                self.syncBannerText = ""
            }
        }
    }

    private var portalPrefix: String { CacheStore.accountPrefix(realm: timetableRealm, account: "public-portal") }

    private func restorePortal() {
        let prefix = portalPrefix
        portalNotices = CacheStore.load([PortalListItem].self, name: prefix + "notices") ?? []
        portalNews = CacheStore.load([PortalListItem].self, name: prefix + "news") ?? []
        portalAchievements = CacheStore.load([PortalListItem].self, name: prefix + "achievements") ?? []
        portalInnovation = CacheStore.load([PortalListItem].self, name: prefix + "innovation") ?? []
        portalHot = CacheStore.load([PortalListItem].self, name: prefix + "hot") ?? []
        portalFiles = CacheStore.load([PortalListItem].self, name: prefix + "files") ?? []
        portalDownloadGroups = CacheStore.load([String: [PortalListItem]].self, name: prefix + "groups") ?? [:]
        portalUpdatedAt = CacheStore.load(Date.self, name: prefix + "date")
    }

    private let pageParser = PageParser()
    private var courseRequest = 0
    private var roomRequest = 0
    private var evaluationRequest = 0

    func loadPortal() async {
        let prefix = portalPrefix
        portalLoading = true
        portalError = ""
        defer { portalLoading = false }
        #if DEBUG
        if isDemoMode {
            portalNotices = MockData.portalNotices
            portalNews = MockData.portalNews
            portalAchievements = MockData.portalAchievements
            portalInnovation = MockData.portalInnovation
            portalHot = MockData.portalHot
            portalFiles = MockData.portalFiles
            portalDownloadGroups = [
                "教学大纲模板": MockData.portalFiles.filter { $0.column == "教学大纲模板" },
                "学生证与缓考": MockData.portalFiles.filter { $0.column == "学生证与缓考" }
            ]
            portalUpdatedAt = Date()
            return
        }
        #endif
        do {
            async let noticesReq = http.get("/homepage/infoArticleList.do?columnId=\(PortalCatalog.notices.id)&pagingNumberPer=\(PortalCatalog.notices.per)", preferred: .utf8, sessionSensitive: false)
            async let newsReq = http.get("/homepage/infoArticleList.do?columnId=\(PortalCatalog.news.id)&pagingNumberPer=\(PortalCatalog.news.per)", preferred: .utf8, sessionSensitive: false)
            async let achReq = http.get("/homepage/infoArticleList.do?columnId=\(PortalCatalog.achievements.id)&pagingNumberPer=\(PortalCatalog.achievements.per)", preferred: .utf8, sessionSensitive: false)
            async let innReq = http.get("/homepage/infoArticleList.do?columnId=\(PortalCatalog.innovation.id)&pagingNumberPer=\(PortalCatalog.innovation.per)", preferred: .utf8, sessionSensitive: false)
            async let hotReq = http.get("/homepage/infoArticleList.do?columnId=\(PortalCatalog.hot.id)&pagingNumberPer=\(PortalCatalog.hot.per)", preferred: .utf8, sessionSensitive: false)
            async let filesReq = http.get("/homepage/info.do?columnId=\(PortalCatalog.downloadsColumnId)", preferred: .utf8, sessionSensitive: false)

            let required = try await (noticesReq, newsReq)
            let achievements = try? await achReq
            let innovation = try? await innReq
            let hot = try? await hotReq
            let files = try? await filesReq
            guard prefix == portalPrefix else { return }
            let columns: [(String?, String, String)] = [
                (required.0, PortalCatalog.notices.name, "notices"),
                (required.1, PortalCatalog.news.name, "news"),
                (achievements, PortalCatalog.achievements.name, "achievements"),
                (innovation, PortalCatalog.innovation.name, "innovation"),
                (hot, PortalCatalog.hot.name, "hot"),
                (files, "资料下载", "files")
            ]
            let parsed = await pageParser.parse {
                var lists: [String: [PortalListItem]] = [:]
                for (html, column, key) in columns {
                    guard let html else { continue }
                    let items = PortalParsers.parseList(html, column: column)
                    if !items.isEmpty { lists[key] = items }
                }
                return lists
            }
            guard prefix == portalPrefix else { return }
            func update(_ key: String, _ target: ReferenceWritableKeyPath<AppState, [PortalListItem]>) {
                guard let items = parsed[key] else { return }
                if self[keyPath: target] != items { self[keyPath: target] = items }
                CacheStore.save(items, name: prefix + key)
            }
            update("notices", \.portalNotices)
            update("news", \.portalNews)
            update("achievements", \.portalAchievements)
            update("innovation", \.portalInnovation)
            update("hot", \.portalHot)
            update("files", \.portalFiles)
            portalUpdatedAt = Date()
            CacheStore.save(portalUpdatedAt, name: prefix + "date")
        } catch {
            portalError = error.localizedDescription
            lastError = error.localizedDescription
        }
    }

    func loadPortalDownloads() async {
        #if DEBUG
        if isDemoMode {
            portalDownloadGroups = [
                "教学大纲模板": MockData.portalFiles.filter { $0.column == "教学大纲模板" },
                "学生证与缓考": MockData.portalFiles.filter { $0.column == "学生证与缓考" }
            ]
            return
        }
        #endif
        let prefix = portalPrefix
        var grouped = portalDownloadGroups
        for group in PortalCatalog.downloadGroups.prefix(6) {
            if let html = try? await http.get("/homepage/infoArticleList.do?columnId=\(group.id)&pagingNumberPer=8", preferred: .utf8, sessionSensitive: false) {
                let items = await pageParser.parse { PortalParsers.parseList(html, column: group.name) }
                if !items.isEmpty { grouped[group.name] = items }
            }
        }
        guard prefix == portalPrefix else { return }
        portalDownloadGroups = grouped
        CacheStore.save(grouped, name: prefix + "groups")
    }

    func loadPortalArticle(for item: PortalListItem) async -> Result<PortalArticle, Error> {
        #if DEBUG
        if isDemoMode {
            return .success(MockData.article(for: item))
        }
        #endif
        let path: String
        if item.href.hasPrefix("http://") || item.href.hasPrefix("https://") {
            path = item.href
        } else if item.href.hasPrefix("/") {
            path = item.href
        } else if !item.articleId.isEmpty {
            path = "/homepage/infoSingleArticle.do?articleId=\(item.articleId)"
        } else {
            path = "/homepage/\(item.href)"
        }
        let file = portalPrefix + CacheStore.accountPrefix(realm: "article", account: path)
        do {
            let html = try await http.get(path, preferred: .utf8, sessionSensitive: false)
            let resolved = http.resolve(path)?.absoluteString ?? path
            var parsed = await pageParser.parse { PortalParsers.parseArticle(html, sourceUrl: resolved) }
            if parsed.title.isEmpty { parsed.title = item.title }
            if parsed.date.isEmpty { parsed.date = item.date }
            CacheStore.save(parsed, name: file)
            return .success(parsed)
        } catch {
            if let cached = CacheStore.load(PortalArticle.self, name: file) { return .success(cached) }
            return .failure(error)
        }
    }

    func searchCourses(keyword: String, byCourseCode: Bool = false) async {
        #if DEBUG
        if isDemoMode {
            courseLibrary = MockData.courseLibrary.filter {
                if keyword.isEmpty { return true }
                return byCourseCode
                    ? $0.courseId.localizedCaseInsensitiveContains(keyword)
                    : ($0.courseName.localizedCaseInsensitiveContains(keyword) || $0.courseId.localizedCaseInsensitiveContains(keyword))
            }
            return
        }
        #endif
        courseRequest += 1
        let request = courseRequest
        let epoch = timetableEpoch
        let file = academicPrefix + CacheStore.accountPrefix(realm: byCourseCode ? "code" : "name", account: keyword)
        courseLibrary = CacheStore.load([CourseSearchItem].self, name: file) ?? []
        do {
            let fieldKey = byCourseCode ? "kch" : "kcmc"
            let html = try await http.post("manager/querycourse/course_list.jsdo", fields: [fieldKey: keyword, "pageNo": "1"], preferred: CharsetDecoder.gbk, gbk: true)
            guard epoch == timetableEpoch, isLoggedIn, request == courseRequest else { return }
            let parsed = await pageParser.parse { AcademicParsers.parseCourseList(html) }
            guard epoch == timetableEpoch, isLoggedIn, request == courseRequest else { return }
            courseLibrary = parsed
            CacheStore.save(courseLibrary, name: file)
        } catch {
            guard epoch == timetableEpoch, isLoggedIn, request == courseRequest else { return }
            lastError = error.localizedDescription
        }
    }

    func queryClassrooms(area: String, building: String, week: String, day: String) async {
        #if DEBUG
        if isDemoMode {
            classroomRooms = MockData.classrooms
            classroomOptions = MockData.classroomOptions
            return
        }
        #endif
        roomRequest += 1
        let request = roomRequest
        let epoch = timetableEpoch
        let file = academicPrefix + CacheStore.accountPrefix(realm: "rooms", account: TimetableAcademicScope.key([year, term, area, building, week, day]))
        let options = academicPrefix + "classrooms.json"
        classroomRooms = CacheStore.load([ClassroomRoom].self, name: file) ?? []
        if classroomOptions.areas.isEmpty {
            classroomOptions = CacheStore.load(ClassroomQueryOptions.self, name: options) ?? classroomOptions
        }
        do {
            if classroomOptions.areas.isEmpty {
                let html = try await http.get("teacher/teachresource/roomschedulequery.jsdo", preferred: CharsetDecoder.gbk)
                guard epoch == timetableEpoch, isLoggedIn, request == roomRequest else { return }
                let parsed = await pageParser.parse { AcademicParsers.parseClassroomOptions(html) }
                guard epoch == timetableEpoch, isLoggedIn, request == roomRequest else { return }
                classroomOptions = parsed
                CacheStore.save(classroomOptions, name: options)
            }
            let html = try await http.post("teacher/teachresource/roomschedule_week.jsdo", fields: [
                "aid": area, "buildingid": building, "whichweek": week, "week": day
            ], preferred: CharsetDecoder.gbk, gbk: true)
            guard epoch == timetableEpoch, isLoggedIn, request == roomRequest else { return }
            let parsed = await pageParser.parse { AcademicParsers.parseClassroomDay(html, day: Int(day) ?? 1) }
            guard epoch == timetableEpoch, isLoggedIn, request == roomRequest else { return }
            classroomRooms = parsed
            CacheStore.save(classroomRooms, name: file)
        } catch {
            guard epoch == timetableEpoch, isLoggedIn, request == roomRequest else { return }
            lastError = error.localizedDescription
        }
    }

    func loadEvaluations() async {
        evaluationRequest += 1
        let request = evaluationRequest
        let epoch = timetableEpoch
        #if DEBUG
        if isDemoMode {
            evaluations = MockData.evaluations
            return
        }
        #endif
        do {
            let html = try await http.get("eva/index/resultlist.jsdo?_t=\(Int(Date().timeIntervalSince1970 * 1000))", preferred: CharsetDecoder.gbk)
            guard epoch == timetableEpoch, isLoggedIn, request == evaluationRequest else { return }
            let parsed = await pageParser.parse { AcademicParsers.parseEvaluationTasks(html) }
            guard epoch == timetableEpoch, isLoggedIn, request == evaluationRequest else { return }
            evaluations = parsed
            persistTerm()
        } catch {
            guard epoch == timetableEpoch, isLoggedIn, request == evaluationRequest else { return }
            lastError = error.localizedDescription
        }
    }

    #if DEBUG
    func submitDemoEvaluations(ids: Set<String>) {
        evaluations = evaluations.map { task in
            guard ids.isEmpty || ids.contains(task.id) else { return task }
            var copy = task
            copy.completed = true
            copy.status = "已评估"
            return copy
        }
    }
    #endif

    func checkUpdate() async {
        updateInfo = nil
        do {
            let (data, _) = try await URLSession.shared.data(from: URL(string: "https://bthadmin.vodyanitsa.top/api/release/latest")!)
            if let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] {
                let payload = (json["data"] as? [String: Any]) ?? json
                let version = (payload["version"] as? String) ?? (payload["tag_name"] as? String) ?? ""
                let notes = (payload["notes"] as? String) ?? (payload["body"] as? String) ?? ""
                let url = (payload["html_url"] as? String) ?? "https://github.com/Glassous/BetterHRBUST/releases"
                if !version.isEmpty {
                    updateInfo = ReleaseInfo(version: version, notes: notes, htmlUrl: url)
                    return
                }
            }
        } catch {}
        do {
            let (data, _) = try await URLSession.shared.data(from: URL(string: "https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest")!)
            if let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] {
                updateInfo = ReleaseInfo(
                    version: (json["tag_name"] as? String) ?? "",
                    notes: (json["body"] as? String) ?? "",
                    htmlUrl: (json["html_url"] as? String) ?? "https://github.com/Glassous/BetterHRBUST/releases"
                )
            }
        } catch {
            lastError = L10n.t("检查更新失败", "Failed to check for updates")
        }
    }

    var activeSidebarSecondaryPage: SecondaryPage? {
        navigation.tabPaths[navigation.selectedTab]?.last
    }

    func selectTab(_ tab: AppTab) {
        guard isLoggedIn else { return }
        if tab == .ai {
            requestAIAssistant()
            return
        }
        navigation.selectedTab = tab
        navigation.lastNonAITab = tab
        navigation.tabPaths[tab] = []
        navigation.showAIAssistant = false
    }

    func requestAIAssistant() {
        guard isLoggedIn else { return }
        pendingOpenAI = true
    }

    func openTimetable(week: Int? = nil, day: Int? = nil, message: String = "") {
        if let week { selectedWeek = week }
        if let day { selectedDay = day }
        if !message.isEmpty {
            pendingTimetableJump = TimetableJumpTarget(week: selectedWeek, day: selectedDay, message: message)
        }
        navigation.selectedTab = .timetable
        navigation.lastNonAITab = .timetable
        navigation.tabPaths[.timetable] = []
        navigation.showAIAssistant = false
    }

    func tabPathBinding(for tab: AppTab) -> Binding<[SecondaryPage]> {
        Binding(
            get: { self.navigation.tabPaths[tab] ?? [] },
            set: { path in
                guard (self.navigation.tabPaths[tab] ?? []) != path else { return }
                self.navigation.tabPaths[tab] = path
            }
        )
    }

    func openSidebarSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        let target: AppTab = navigation.selectedTab == .ai
            ? (navigation.lastNonAITab == .ai ? .dashboard : navigation.lastNonAITab)
            : navigation.selectedTab
        navigation.secondaryStack.removeAll()
        navigation.selectedTab = target
        navigation.lastNonAITab = target
        navigation.tabPaths[target] = [page]
    }

    func openSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        if isRegularWidth {
            navigation.secondaryStack.removeAll()
            let target: AppTab = navigation.selectedTab == .ai
                ? (navigation.lastNonAITab == .ai ? .dashboard : navigation.lastNonAITab)
                : navigation.selectedTab
            navigation.selectedTab = target
            navigation.lastNonAITab = target
            if page.isSidebarPage {
                navigation.tabPaths[target] = [page]
            } else {
                var path = navigation.tabPaths[target] ?? []
                if path.last != page {
                    path.append(page)
                    navigation.tabPaths[target] = path
                }
            }
            return
        }
        navigation.secondaryStack = [page]
    }

    func pushSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        if isRegularWidth && navigation.secondaryStack.isEmpty {
            var path = navigation.tabPaths[navigation.selectedTab] ?? []
            path.append(page)
            navigation.tabPaths[navigation.selectedTab] = path
            return
        }
        navigation.secondaryStack.append(page)
    }

    func closeSecondary() {
        if !navigation.secondaryStack.isEmpty { navigation.secondaryStack.removeLast() }
    }

    private var timetableRealm: String {
        if isDemoMode { return "demo" }
        return connectionMode == .custom ? "custom:" + resolvedBaseUrl() : "official"
    }

    private func verifiedTimetableScope() -> TimetableAcademicScope? {
        guard isLoggedIn else { return nil }
        return TimetableAcademicScope.activeScope(combine: timetable, base: baseTimetable,
            realm: timetableRealm, account: username, studentId: studentId,
            profileAccount: profile.studentNumber, now: Date())
    }

    /// UI captures this scope when an editor opens. It is checked again at the moment of persistence.
    var timetableEditingScope: TimetableAcademicScope? {
        guard !isSyncing, timetableArchive != nil else { return nil }
        return verifiedTimetableScope()
    }

    private func reloadScopedOverrides() {
        activeTermScope = verifiedTimetableScope()
    }

    /// Drops the cached timetable only when the portal reports a different student or term.
    private func observeTimetableTerm(_ observed: TimetableAcademicScope?, context: StudentContext?) {
        guard let previous = timetable.verifiedScope else { return reloadScopedOverrides() }
        func differs(_ new: String, _ old: String) -> Bool { !new.isEmpty && new != old }
        let changed: Bool
        if let observed {
            changed = previous.archiveKey != observed.archiveKey
        } else if let context, context.verifiedTerm == true, !context.studentId.isEmpty {
            changed = differs(context.studentId, previous.studentId) || differs(context.year, previous.year)
                || differs(context.term, previous.term)
        } else {
            changed = false
        }
        if changed {
            timetable = TimetableResult()
            baseTimetable = TimetableResult()
        }
        reloadScopedOverrides()
    }

    var pendingLegacyTimetableItems: [TimetableLegacyItem] {
        timetableArchive?.pending(verifiedTimetableScope()) ?? []
    }

    private func persistTimetableArchive(_ next: TimetableOverrideArchive) -> Bool {
        do {
            try CacheStore.saveTimetableArchive(next)
            timetableArchive = next
            reloadScopedOverrides()
            return true
        } catch {
            lastError = L10n.t("本地课表无法保存，请检查设备存储空间后重试", "Unable to save local schedule. Check device storage and try again.")
            return false
        }
    }

    @discardableResult
    func updateTimetableOverrides(expected: TimetableAcademicScope?,
                                  _ mutate: (inout TimetableOverridesPayload) -> Void) -> Bool {
        guard var next = timetableArchive, next.update(expected: expected, active: timetableEditingScope, mutate) else {
            lastError = L10n.t("请同步当前账号与学期课表后重新打开编辑窗口", "Sync this account and term schedule, then reopen the editor.")
            return false
        }
        return persistTimetableArchive(next)
    }

    @discardableResult
    func restoreLegacyTimetableItem(_ item: TimetableLegacyItem, expected: TimetableAcademicScope?) -> Bool {
        guard var next = timetableArchive,
              next.adopt(item, expected: expected, active: timetableEditingScope) else {
            lastError = L10n.t("当前学期未确认，或该记录已恢复", "Current term is unconfirmed, or this record was already restored.")
            return false
        }
        return persistTimetableArchive(next)
    }

    private struct WeekCacheEntry {
        let week: Int
        let scope: TimetableAcademicScope?
        let english: Bool
        let calendar: Calendar
        let cells: [TimetableCell]
    }
    private var weekCache: [WeekCacheEntry] = []

    func effectiveCells(week: Int) -> [TimetableCell] {
        // Re-check account and term validity even on a hit (including midnight).
        let scope = verifiedTimetableScope()
        let english = L10n.isEnglish
        let calendar = Calendar.current
        if let hit = weekCache.first(where: {
            $0.week == week && $0.scope == scope && $0.english == english && $0.calendar == calendar
        }) { return hit.cells }
        let overrides = timetableArchive?.current(scope) ?? TimetableOverridesPayload()
        let courseCells = TimetableLogic.applyOverrides(cells: timetable.cells, overrides: overrides, week: week)
            .filter { cell in
                if cell.isCustomCourse || cell.isRescheduled { return true }
                if onlyThisWeek {
                    return TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week) || cell.isCancelled || cell.isMovedOut
                }
                return true
            }
        let examCells = TimetableLogic.buildExamCells(exams: exams, week: week, calendar: teachingCalendar)
        let cells = courseCells + examCells
        // Keep only a small pager window, independent of semester length.
        if weekCache.count >= 3 { weekCache.removeFirst() }
        weekCache.append(WeekCacheEntry(week: week, scope: scope, english: english, calendar: calendar, cells: cells))
        return cells
    }

    func lessonTimeline(now: Date = Date()) -> [LessonTimelineEntry] {
        LessonTimelineBuilder.build(
            rawCells: timetable.cells,
            overrides: overrides,
            exams: exams,
            calendar: teachingCalendar,
            now: now
        )
    }

    func allCellsForWeek(week: Int) -> [TimetableCell] {
        TimetableLogic.applyOverrides(cells: timetable.cells, overrides: overrides, week: week) +
            TimetableLogic.buildExamCells(exams: exams, week: week, calendar: teachingCalendar)
    }

    var savedPassword: String { KeychainStore.get("saved_password") ?? "" }
}
