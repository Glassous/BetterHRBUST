import Combine
import Foundation
import SwiftUI
import UIKit

@MainActor
final class AppState: ObservableObject {
    @Published var isLoggedIn = false
    #if DEBUG
    @Published var isDemoMode = false
    /// Capture-only flag from `-screenshot`. Demo data stays on, the marketing banner stays off.
    @Published var screenshotMode = false
    #else
    let isDemoMode = false
    #endif
    @Published var sessionExpired = false
    @Published var showSessionBanner = false
    @Published var showGuide = false
    @Published var guideStep = 0
    @Published var selectedTab: AppTab = .dashboard
    @Published var lastNonAITab: AppTab = .dashboard
    @Published var showAIAssistant = false
    @Published var pendingOpenAI = false
    @Published var tabBarPlacement: TabBarPlacement? = nil
    @Published var isRegularWidth = false
    @Published var tabPaths: [AppTab: [SecondaryPage]] = [:]
    @Published var academicSegment = 0
    @Published var academicInitializedForStudent = ""
    @Published var secondaryStack: [SecondaryPage] = []
    @Published var webTarget: WebContainerTarget?
    @Published var pendingTimetableJump: TimetableJumpTarget?
    @Published var connectionMode: ConnectionMode = .direct
    @Published var customBaseUrl = ""
    @Published var appearance: AppearanceMode = .system
    @Published var languagePreference: AppLanguage = .system
    @Published var powerSaving = false
    @Published var monetEnabled = true
    @Published var coverImage: UIImage?
    @Published var coverSeed: Color = AppTheme.brand
    @Published var rememberPassword = false
    @Published var username = ""
    @Published var realName = ""
    @Published var studentId = ""
    @Published var year = "46"
    @Published var term = "2"
    @Published var currentWeek = 17
    @Published var selectedWeek = 17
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
    @Published var profile = PersonalInfo()
    @Published var courses: [CurrentCourseItem] = []
    @Published var timetable = TimetableResult()
    @Published private(set) var baseTimetable = TimetableResult()
    @Published private(set) var activeTermScope: TimetableAcademicScope?
    @Published private var timetableArchive: TimetableOverrideArchive?
    private var timetableEpoch = 0
    private var timetableSyncEpoch: Int?
    @Published var scores: [ScoreItem] = []
    @Published private(set) var gradeForecastSource: GradeForecastSource?
    @Published private(set) var gradeForecastIdentity: GradeForecastIdentity?
    private var gradeForecastGeneration = 0
    @Published var exams: [ExamItem] = []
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
    @Published var curriculum = CurriculumPlanResult()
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
    @Published var onlyThisWeek = true
    @Published var sectionMode: SectionMode = .combine
    @Published var timetableViewMode: TimetableViewMode = .week
    @Published var rescheduleMode = false
    @Published var aiApiKey = ""
    @Published var aiSettings = AISettings()
    @Published var aiMessages: [AIMessage] = []
    @Published var aiSessions: [AIChatSession] = []
    @Published var activeAISessionId: String?

    let http = AcademicHttpClient()
    let atrust = ATrustClient()

    var stats: ScoreStats {
        let account = username.trimmingCharacters(in: .whitespacesAndNewlines)
        let verified = isLoggedIn && !account.isEmpty && profile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines) == account
        return GpaCalculator.buildStats(scores, profile: verified ? profile : nil)
    }
    var credits: CreditsProgress {
        GpaCalculator.computeCreditsProgress(scores: scores, groups: curriculum.groups, planTotalCredits: curriculum.totalRequiredCredits)
    }
    var upcomingExams: [ExamItem] { exams.filter { !$0.isFinished } }
    var finishedExams: [ExamItem] { exams.filter(\.isFinished) }
    var semesterTotalWeeks: Int {
        SchoolCalendar.currentSemester()?.teachingWeeks ?? 20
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
        restoreCache()
        loadAISessions()
        resources = BundleJSON.load("resources")
        teachingProcess = BundleJSON.load("teaching-process")
        applyLaunchArguments()
        http.onSessionExpired = { [weak self] in
            Task { @MainActor in
                self?.sessionExpired = true
                self?.showSessionBanner = true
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
                showAIAssistant = true
                selectedTab = .dashboard
            } else {
                selectedTab = value
                lastNonAITab = value
            }
        }
        if let idx = args.firstIndex(of: "-page"), args.indices.contains(idx + 1), let page = SecondaryPage(rawValue: args[idx + 1]) {
            if page == .aiAssistant {
                showAIAssistant = true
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
        powerSaving = PreferenceStore.bool("power_saving")
        monetEnabled = PreferenceStore.bool("monet", default: true)
        rememberPassword = PreferenceStore.bool("remember_password")
        hideWeekend = PreferenceStore.bool("hide_weekend", default: true)
        onlyThisWeek = PreferenceStore.bool("only_this_week", default: true)
        sectionMode = SectionMode(rawValue: PreferenceStore.string("section_mode")) ?? .combine
        timetableViewMode = TimetableViewMode(rawValue: PreferenceStore.string("timetable_view_mode")) ?? .week
        defaultAreaId = PreferenceStore.string("classroom_default_area")
        defaultBuildingId = PreferenceStore.string("classroom_default_building")
        defaultBuildingName = PreferenceStore.string("classroom_default_building_name")
        currentWeek = SchoolCalendar.resolvedCurrentWeek(cached: PreferenceStore.int("current_week", default: 1))
        selectedWeek = currentWeek
        aiApiKey = KeychainStore.get("ai_api_key") ?? ""
        if let savedSettings = CacheStore.load(AISettings.self, name: "ai_settings.json") {
            aiSettings = savedSettings
        }
        if let data = PreferenceStore.defaults.data(forKey: "cover_image_data"), let img = UIImage(data: data) {
            coverImage = img
        }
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
        PreferenceStore.set(powerSaving, key: "power_saving")
        PreferenceStore.set(monetEnabled, key: "monet")
        PreferenceStore.set(rememberPassword, key: "remember_password")
        PreferenceStore.set(hideWeekend, key: "hide_weekend")
        PreferenceStore.set(onlyThisWeek, key: "only_this_week")
        PreferenceStore.set(sectionMode.rawValue, key: "section_mode")
        PreferenceStore.set(timetableViewMode.rawValue, key: "timetable_view_mode")
        PreferenceStore.set(defaultAreaId, key: "classroom_default_area")
        PreferenceStore.set(defaultBuildingId, key: "classroom_default_building")
        PreferenceStore.set(defaultBuildingName, key: "classroom_default_building_name")
        PreferenceStore.set(currentWeek, key: "current_week")
        PreferenceStore.set(isLoggedIn, key: "logged_in")
        #if DEBUG
        PreferenceStore.set(isDemoMode, key: "demo_mode")
        #endif
        PreferenceStore.set(resolvedBaseUrl(), key: "academic_base_url")
    }

    func setCoverImage(_ image: UIImage?, seed: Color? = nil) {
        coverImage = image
        if let seed { coverSeed = seed }
        if let image, let jpeg = image.jpegData(compressionQuality: 0.78) {
            PreferenceStore.defaults.set(jpeg, forKey: "cover_image_data")
        } else {
            PreferenceStore.defaults.removeObject(forKey: "cover_image_data")
            coverSeed = AppTheme.brand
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
        let scope = studentId.isEmpty ? "guest" : studentId
        return "ai_sessions_\(scope).json"
    }

    func loadAISessions() {
        aiSessions = CacheStore.load([AIChatSession].self, name: aiSessionCacheName) ?? []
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

    func restoreCache() {
        timetable = CacheStore.load(TimetableResult.self, name: "timetable.json") ?? timetable
        scores = CacheStore.load([ScoreItem].self, name: "scores.json") ?? scores
        profile = CacheStore.load(PersonalInfo.self, name: "profile.json") ?? profile
        let account = username.trimmingCharacters(in: .whitespacesAndNewlines)
        examScheduleCheckedAt = nil
        examScheduleOwner = ""
        exams = []
        examHistoryOwner = ""
        examHistoryComplete = false
        if let history = CacheStore.load(ExamHistoryCache.self, name: "exam-history.json") {
            if history.belongs(to: account) {
                exams = history.records
                examHistoryComplete = history.complete
                examHistoryOwner = account
            }
        } else if !account.isEmpty && profile.studentNumber == account,
                  let legacy = CacheStore.load([ExamItem].self, name: "exams.json") {
            // The older format cannot establish that every page was fetched.
            exams = legacy
            examHistoryComplete = false
            examHistoryOwner = account
        }
        courses = CacheStore.load([CurrentCourseItem].self, name: "courses.json") ?? courses
        curriculum = CacheStore.load(CurriculumPlanResult.self, name: "curriculum.json") ?? curriculum
        notices = CacheStore.load([NoticeItem].self, name: "notices.json") ?? notices
        baseTimetable = CacheStore.load(TimetableResult.self, name: "timetable-base-v1.json") ?? TimetableResult()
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
        if let scope = activeTermScope {
            year = scope.year
            term = scope.term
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

    func persistCache() {
        CacheStore.save(timetable, name: "timetable.json")
        CacheStore.save(scores, name: "scores.json")
        if !examHistoryOwner.isEmpty && examHistoryOwner == username.trimmingCharacters(in: .whitespacesAndNewlines) {
            CacheStore.save(ExamHistoryCache(owner: examHistoryOwner, records: exams, complete: examHistoryComplete), name: "exam-history.json")
        }
        CacheStore.save(profile, name: "profile.json")
        CacheStore.save(courses, name: "courses.json")
        CacheStore.save(curriculum, name: "curriculum.json")
        CacheStore.save(notices, name: "notices.json")
        CacheStore.save(baseTimetable, name: "timetable-base-v1.json")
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
        currentWeek = SchoolCalendar.resolvedCurrentWeek(cached: 17)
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
            let switchedAccount = self.username.trimmingCharacters(in: .whitespacesAndNewlines) != trimmedNumber
            if switchedAccount {
                timetable = TimetableResult()
                baseTimetable = TimetableResult()
                scores = []
                curriculum = CurriculumPlanResult()
                notices = []
                evaluations = []
                classroomRooms = []
                examScheduleCheckedAt = nil
                examScheduleOwner = ""
            }
            examHistoryGeneration += 1
            if examHistoryOwner != trimmedNumber {
                exams = []
                examHistoryOwner = trimmedNumber
                examHistoryComplete = false
            }
            self.username = trimmedNumber
            self.studentId = context.studentId.isEmpty ? trimmedNumber : context.studentId
            self.year = context.year
            self.term = context.term
            self.profile = info
            self.realName = info.realName
            self.courses = context.courses
            self.isLoggedIn = true
            #if DEBUG
            self.isDemoMode = false
            #endif
            let observed = TimetableAcademicScope.verify(realm: timetableRealm, account: self.username,
                profileAccount: info.studentNumber, context: context, calendar: SchoolCalendar.load(), now: Date())
            observeTimetableTerm(observed, context: context)
            // Same account signing in again: keep the cached term when the context page is temporarily unusable.
            if observed == nil, context.studentId.isEmpty, let kept = timetable.verifiedScope {
                self.studentId = kept.studentId
                self.year = kept.year
                self.term = kept.term
            }
            self.sessionExpired = false
            self.showSessionBanner = false
            self.academicInitializedForStudent = ""
            if rememberPassword {
                KeychainStore.set(password, account: "saved_password")
            } else {
                KeychainStore.delete("saved_password")
            }
            loadAISessions()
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
        // Legacy local classes are user data and may not have been migrated, so signing out keeps them.
        CacheStore.clearAcademic(keepLegacyOverrides: true)
        #if DEBUG
        isDemoMode = false
        #endif
        showSessionBanner = false
        selectedTab = .dashboard
        lastNonAITab = .dashboard
        showAIAssistant = false
        pendingOpenAI = false
        secondaryStack.removeAll()
        tabPaths.removeAll()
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
            guard !syncingAccount.isEmpty && parsedProfile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines) == syncingAccount else {
                throw AcademicError.sessionExpired
            }
            profile = parsedProfile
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
                if !context.studentId.isEmpty { studentId = context.studentId }
                if !context.year.isEmpty { year = context.year }
                if !context.term.isEmpty { term = context.term }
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
                    let keptScope = verifiedTimetableScope().flatMap { $0.year == year && $0.term == term ? $0 : nil }
                    if var base = baseResult, TimetableAcademicScope.verifyTables(combine: combine, base: base) {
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
                notices = calendar.notices
                currentWeek = SchoolCalendar.resolvedCurrentWeek(cached: calendar.currentWeek ?? currentWeek)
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
            sessionExpired = false
            showSessionBanner = false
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
                sessionExpired = true
                showSessionBanner = true
                if manual { showSyncBanner(msg, isError: true) }
            } else {
                let msg = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
                lastError = msg
                if manual { showSyncBanner(L10n.isEnglish ? "Sync failed: \(msg)" : "同步失败：\(msg)", isError: true) }
            }
        }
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

    func loadPortal() async {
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

            portalNotices = PortalParsers.parseList(try await noticesReq, column: PortalCatalog.notices.name)
            portalNews = PortalParsers.parseList(try await newsReq, column: PortalCatalog.news.name)
            portalAchievements = (try? PortalParsers.parseList(await achReq, column: PortalCatalog.achievements.name)) ?? []
            portalInnovation = (try? PortalParsers.parseList(await innReq, column: PortalCatalog.innovation.name)) ?? []
            portalHot = (try? PortalParsers.parseList(await hotReq, column: PortalCatalog.hot.name)) ?? []
            portalFiles = (try? PortalParsers.parseList(await filesReq, column: "资料下载")) ?? []
            portalUpdatedAt = Date()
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
        var grouped: [String: [PortalListItem]] = [:]
        for group in PortalCatalog.downloadGroups.prefix(6) {
            if let html = try? await http.get("/homepage/infoArticleList.do?columnId=\(group.id)&pagingNumberPer=8", preferred: .utf8, sessionSensitive: false) {
                let items = PortalParsers.parseList(html, column: group.name)
                if !items.isEmpty { grouped[group.name] = items }
            }
        }
        portalDownloadGroups = grouped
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
        do {
            let html = try await http.get(path, preferred: .utf8, sessionSensitive: false)
            let resolved = http.resolve(path)?.absoluteString ?? path
            var parsed = PortalParsers.parseArticle(html, sourceUrl: resolved)
            if parsed.title.isEmpty { parsed.title = item.title }
            if parsed.date.isEmpty { parsed.date = item.date }
            return .success(parsed)
        } catch {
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
        do {
            let fieldKey = byCourseCode ? "kch" : "kcmc"
            let html = try await http.post("manager/querycourse/course_list.jsdo", fields: [fieldKey: keyword, "pageNo": "1"], preferred: CharsetDecoder.gbk, gbk: true)
            courseLibrary = AcademicParsers.parseCourseList(html)
        } catch {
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
        do {
            if classroomOptions.areas.isEmpty {
                let html = try await http.get("teacher/teachresource/roomschedulequery.jsdo", preferred: CharsetDecoder.gbk)
                classroomOptions = AcademicParsers.parseClassroomOptions(html)
            }
            let html = try await http.post("teacher/teachresource/roomschedule_week.jsdo", fields: [
                "aid": area, "buildingid": building, "whichweek": week, "week": day
            ], preferred: CharsetDecoder.gbk, gbk: true)
            classroomRooms = AcademicParsers.parseClassroomDay(html, day: Int(day) ?? 1)
        } catch {
            lastError = error.localizedDescription
        }
    }

    func loadEvaluations() async {
        #if DEBUG
        if isDemoMode {
            evaluations = MockData.evaluations
            return
        }
        #endif
        do {
            let html = try await http.get("eva/index/resultlist.jsdo?_t=\(Int(Date().timeIntervalSince1970 * 1000))", preferred: CharsetDecoder.gbk)
            evaluations = AcademicParsers.parseEvaluationTasks(html)
        } catch {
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
        tabPaths[selectedTab]?.last
    }

    func selectTab(_ tab: AppTab) {
        guard isLoggedIn else { return }
        if tab == .ai {
            requestAIAssistant()
            return
        }
        selectedTab = tab
        lastNonAITab = tab
        tabPaths[tab] = []
        showAIAssistant = false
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
        selectedTab = .timetable
        lastNonAITab = .timetable
        tabPaths[.timetable] = []
        showAIAssistant = false
    }

    func tabPathBinding(for tab: AppTab) -> Binding<[SecondaryPage]> {
        Binding(
            get: { self.tabPaths[tab] ?? [] },
            set: { self.tabPaths[tab] = $0 }
        )
    }

    func openSidebarSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        let target: AppTab = selectedTab == .ai
            ? (lastNonAITab == .ai ? .dashboard : lastNonAITab)
            : selectedTab
        secondaryStack.removeAll()
        selectedTab = target
        lastNonAITab = target
        tabPaths[target] = [page]
    }

    func openSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        if isRegularWidth {
            secondaryStack.removeAll()
            let target: AppTab = selectedTab == .ai
                ? (lastNonAITab == .ai ? .dashboard : lastNonAITab)
                : selectedTab
            selectedTab = target
            lastNonAITab = target
            if page.isSidebarPage {
                tabPaths[target] = [page]
            } else {
                var path = tabPaths[target] ?? []
                if path.last != page {
                    path.append(page)
                    tabPaths[target] = path
                }
            }
            return
        }
        secondaryStack = [page]
    }

    func pushSecondary(_ page: SecondaryPage) {
        if page == .aiAssistant {
            requestAIAssistant()
            return
        }
        if isRegularWidth && secondaryStack.isEmpty {
            var path = tabPaths[selectedTab] ?? []
            path.append(page)
            tabPaths[selectedTab] = path
            return
        }
        secondaryStack.append(page)
    }

    func closeSecondary() {
        if !secondaryStack.isEmpty { secondaryStack.removeLast() }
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
        } else if let context, !context.studentId.isEmpty {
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

    func effectiveCells(week: Int) -> [TimetableCell] {
        TimetableLogic.applyOverrides(cells: timetable.cells, overrides: overrides, week: week)
            .filter { cell in
                if cell.isCustomCourse || cell.isRescheduled { return true }
                if onlyThisWeek {
                    return TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week) || cell.isCancelled || cell.isMovedOut
                }
                return true
            }
    }

    func allCellsForWeek(week: Int) -> [TimetableCell] {
        TimetableLogic.applyOverrides(cells: timetable.cells, overrides: overrides, week: week)
    }

    var savedPassword: String { KeychainStore.get("saved_password") ?? "" }
}
