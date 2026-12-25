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
    #if DEBUG
    @Published var demoCaptchaCode = MockData.captcha
    #endif
    @Published var profile = PersonalInfo()
    @Published var courses: [CurrentCourseItem] = []
    @Published var timetable = TimetableResult()
    @Published var scores: [ScoreItem] = []
    @Published var exams: [ExamItem] = []
    @Published var curriculum = CurriculumPlanResult()
    @Published var notices: [NoticeItem] = []
    @Published var overrides = TimetableOverridesPayload()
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
    @Published var selectedProcessClass = "软件24（1-8）"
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

    var stats: ScoreStats { GpaCalculator.buildStats(scores) }
    var credits: CreditsProgress {
        GpaCalculator.computeCreditsProgress(scores: scores, groups: curriculum.groups, planTotalCredits: curriculum.totalRequiredCredits)
    }
    var upcomingExams: [ExamItem] { exams.filter { !$0.isFinished } }
    var finishedExams: [ExamItem] { exams.filter(\.isFinished) }
    var semesterTotalWeeks: Int {
        SchoolCalendar.currentSemester()?.teachingWeeks ?? 19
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
                self?.lastError = "校外 aTrust 会话已过期，请重新连接"
            }
        }
        http.atrustCookies = atrust.cookies
        http.setBaseUrl(resolvedBaseUrl())
    }

    /// 冷启动核验：若处于 aTrust 模式但缺少有效 sdp_user_token 或在线检查失败，
    /// 自动清理残留网关 Cookie 并切回校园网直连，避免误显“已连接”。
    func verifyATrustOnStartup() async {
        #if DEBUG
        if isDemoMode { return }
        #endif
        guard connectionMode == .atrust else { return }
        if !atrust.hasWebProxyToken() {
            atrust.markDisconnected("上次 aTrust 连接未完成，已自动切回校园网直连")
            applyConnectionMode(.direct)
            return
        }
        let online = await atrust.checkOnline()
        if !online {
            atrust.markDisconnected("校外 aTrust 会话已过期，已自动切回校园网直连")
            applyConnectionMode(.direct)
        }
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
        selectedProcessClass = PreferenceStore.string("teaching_process_class").ifEmpty("软件24（1-8）")
        currentWeek = max(1, PreferenceStore.int("current_week", default: SchoolCalendar.weekOn() ?? 17))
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
        PreferenceStore.set(selectedProcessClass, key: "teaching_process_class")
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
        connectionMode = mode
        http.setBaseUrl(resolvedBaseUrl())
        persistPreferences()
    }

    func applyCustomBaseUrl() -> String? {
        guard let normalized = AcademicHttpClient.normalizeBaseUrlOrNull(customBaseUrl) else {
            return "请输入合法的 http(s) 教务地址"
        }
        customBaseUrl = normalized
        if AcademicHttpClient.isOfficialBase(normalized) { connectionMode = .direct }
        else if AcademicHttpClient.isATrustBase(normalized) { connectionMode = .atrust }
        else { connectionMode = .custom }
        http.setBaseUrl(normalized)
        persistPreferences()
        return nil
    }

    func restoreCache() {
        timetable = CacheStore.load(TimetableResult.self, name: "timetable.json") ?? timetable
        scores = CacheStore.load([ScoreItem].self, name: "scores.json") ?? scores
        exams = CacheStore.load([ExamItem].self, name: "exams.json") ?? exams
        profile = CacheStore.load(PersonalInfo.self, name: "profile.json") ?? profile
        courses = CacheStore.load([CurrentCourseItem].self, name: "courses.json") ?? courses
        curriculum = CacheStore.load(CurriculumPlanResult.self, name: "curriculum.json") ?? curriculum
        notices = CacheStore.load([NoticeItem].self, name: "notices.json") ?? notices
        overrides = CacheStore.load(TimetableOverridesPayload.self, name: "overrides.json") ?? overrides
    }

    func persistCache() {
        CacheStore.save(timetable, name: "timetable.json")
        CacheStore.save(scores, name: "scores.json")
        CacheStore.save(exams, name: "exams.json")
        CacheStore.save(profile, name: "profile.json")
        CacheStore.save(courses, name: "courses.json")
        CacheStore.save(curriculum, name: "curriculum.json")
        CacheStore.save(notices, name: "notices.json")
        CacheStore.save(overrides, name: "overrides.json")
    }

    #if DEBUG
    func enterDemo(skipGuide: Bool) {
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
        scores = MockData.scores
        exams = MockData.exams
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
        currentWeek = SchoolCalendar.weekOn() ?? 17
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
        #if DEBUG
        if isDemoMode || ProcessInfo.processInfo.arguments.contains("-login") {
            demoCaptchaCode = MockData.captcha
            captchaImage = UIImage(data: DemoCaptcha.image(code: demoCaptchaCode))
            return
        }
        #endif
        if connectionMode == .atrust && !atrust.status.connected {
            lastError = "请先连接校外 aTrust，再获取教务验证码。"
            captchaImage = nil
            return
        }
        do {
            let data = try await http.downloadCaptcha()
            captchaImage = UIImage(data: data)
        } catch {
            lastError = (error as? AcademicError)?.errorDescription ?? "暂时无法取得教务验证码，请稍后重试。"
        }
    }

    func login(username: String, password: String, captcha: String) async -> String? {
        if username.isEmpty || password.isEmpty { return "请输入学号和密码" }
        if captcha.count != 4 { return "请输入 4 位验证码" }
        if captchaImage == nil { return "请先获取验证码" }
        #if DEBUG
        if isDemoMode || (captcha == MockData.captcha && password == MockData.password) {
            enterDemo(skipGuide: false)
            if rememberPassword { KeychainStore.set(password, account: "saved_password") }
            return nil
        }
        #endif
        do {
            let html = try await http.login(username: username, password: password, captcha: captcha)
            if AcademicParsers.isLoginPage(html) {
                return AcademicParsers.parseLoginFailureReason(html)
            }
            let infoHtml = try await http.get("showPersonalInfo.do", preferred: .utf8)
            let info = AcademicParsers.parsePersonalInfo(infoHtml)
            if !info.studentNumber.isEmpty && info.studentNumber != username {
                await http.logout()
                return "登录账号与学籍信息不一致"
            }
            let contextHtml = try await http.get("student/currcourse/currcourse.jsdo", preferred: CharsetDecoder.gbk)
            let context = AcademicParsers.parseStudentContext(contextHtml)
            self.username = username
            self.studentId = context.studentId.isEmpty ? username : context.studentId
            self.year = context.year
            self.term = context.term
            self.profile = info
            self.realName = info.realName
            self.courses = context.courses
            self.isLoggedIn = true
            #if DEBUG
            self.isDemoMode = false
            #endif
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
            await syncAll(manual: false)
            showGuide = !PreferenceStore.bool("guide_done")
            return nil
        } catch {
            return (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    func logout() async {
        if !isDemoMode { await http.logout() }
        isLoggedIn = false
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
        PreferenceStore.set(false, key: "logged_in")
        #if DEBUG
        PreferenceStore.set(false, key: "demo_mode")
        #endif
        persistPreferences()
    }

    func syncAll(manual: Bool) async {
        isSyncing = true
        syncMessage = "正在同步教务数据"
        defer {
            isSyncing = false
            syncMessage = ""
        }
        #if DEBUG
        if isDemoMode {
            exams = MockData.exams
            lastSyncAt = Date()
            if manual { showSyncBanner("同步完成（演示数据）", isError: false) }
            persistCache()
            return
        }
        #endif
        do {
            async let scoresHtml = http.post("manager/score/studentOwnScore.do", fields: ["para": "0"], preferred: .utf8)
            async let examHtml = http.get("manager/examstu/studentQueryAllExam.do?pagingNumberPerVLID=100", preferred: .utf8)
            async let courseHtml = http.get("student/currcourse/currcourse.jsdo", preferred: CharsetDecoder.gbk)
            async let profileHtml = http.get("showPersonalInfo.do", preferred: .utf8)
            async let noticeHtml = http.get("calendarinfo/viewCalendarInfo.do", preferred: .utf8)
            let context = AcademicParsers.parseStudentContext(try await courseHtml)
            if !context.studentId.isEmpty { studentId = context.studentId }
            if !context.year.isEmpty { year = context.year }
            if !context.term.isEmpty { term = context.term }
            courses = context.courses
            let timetableHtml = try await http.get("manager/coursearrange/showTimetable.do?id=\(studentId)&yearid=\(year)&termid=\(term)&timetableType=STUDENT&sectionType=COMBINE", preferred: CharsetDecoder.gbk)
            timetable = AcademicParsers.parseTimetable(timetableHtml)
            scores = AcademicParsers.parseScores(try await scoresHtml).scores
            exams = AcademicParsers.parseExams(try await examHtml)
            profile = AcademicParsers.parsePersonalInfo(try await profileHtml)
            realName = profile.realName
            let calendar = AcademicParsers.parseCalendarInfo(try await noticeHtml)
            notices = calendar.notices
            if let week = calendar.currentWeek, week > 0 { currentWeek = week }
            if let jump = try? await http.get("manager/studyschedule/studentSelfSchedule.jsdo", preferred: CharsetDecoder.gbk) {
                let planHtml = (try? await http.get("manager/studyschedule/studentScheduleShowByTerm.do?z=z", preferred: CharsetDecoder.gbk)) ?? jump
                curriculum = AcademicParsers.parseCurriculumPlan(planHtml)
            }
            lastSyncAt = Date()
            lastError = ""
            if manual { showSyncBanner("同步完成", isError: false) }
            persistCache()
            persistPreferences()
        } catch {
            let msg = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
            lastError = msg
            if manual { showSyncBanner("同步失败：\(msg)", isError: true) }
            if case AcademicError.sessionExpired = error as? AcademicError ?? .message("") {
                sessionExpired = true
                showSessionBanner = manual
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
            lastError = "检查更新失败"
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

    func saveOverrides() {
        CacheStore.save(overrides, name: "overrides.json")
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
