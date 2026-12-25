import Combine
import Foundation
import SwiftUI
import UIKit

@MainActor
final class AppState: ObservableObject {
    @Published var isLoggedIn = false
    @Published var isDemoMode = false
    @Published var sessionExpired = false
    @Published var showSessionBanner = false
    @Published var showGuide = false
    @Published var guideStep = 0
    @Published var selectedTab: AppTab = .dashboard
    @Published var academicSegment = 0
    @Published var secondaryStack: [SecondaryPage] = []
    @Published var webTarget: WebContainerTarget?
    @Published var connectionMode: ConnectionMode = .direct
    @Published var customBaseUrl = ""
    @Published var appearance: AppearanceMode = .system
    @Published var powerSaving = false
    @Published var monetEnabled = true
    @Published var coverImage: UIImage?
    @Published var coverSeed: Color = Color(red: 0.39, green: 0.40, blue: 0.95)
    @Published var rememberPassword = false
    @Published var username = ""
    @Published var realName = ""
    @Published var studentId = ""
    @Published var year = "46"
    @Published var term = "2"
    @Published var currentWeek = 17
    @Published var selectedWeek = 17
    @Published var isSyncing = false
    @Published var syncMessage = ""
    @Published var captchaImage: UIImage?
    @Published var demoCaptchaCode = MockData.captcha
    @Published var atrustCaptchaImage: UIImage?
    @Published var profile = PersonalInfo()
    @Published var courses: [CurrentCourseItem] = []
    @Published var timetable = TimetableResult()
    @Published var scores: [ScoreItem] = []
    @Published var exams: [ExamItem] = []
    @Published var curriculum = CurriculumPlanResult()
    @Published var notices: [NoticeItem] = []
    @Published var overrides = TimetableOverridesPayload()
    @Published var dashboardOrder: [String] = DashboardCardID.defaultOrder
    @Published var hiddenCards: Set<String> = []
    @Published var classroomRooms: [ClassroomRoom] = []
    @Published var classroomOptions = ClassroomQueryOptions()
    @Published var courseLibrary: [CourseSearchItem] = []
    @Published var evaluations: [EvaluationTask] = []
    @Published var portalNews: [PortalListItem] = []
    @Published var portalFiles: [PortalListItem] = []
    @Published var resources: ResourceCatalog?
    @Published var teachingProcess: TeachingProcessFile?
    @Published var selectedProcessClass = "软件24（1-8）"
    @Published var updateInfo: ReleaseInfo?
    @Published var lastError = ""
    @Published var hideWeekend = true
    @Published var onlyThisWeek = true
    @Published var sectionMode: SectionMode = .combine
    @Published var rescheduleMode = false
    @Published var aiApiKey = ""
    @Published var aiMessages: [AIMessage] = []

    let http = AcademicHttpClient()
    let atrust = ATrustClient()

    var stats: ScoreStats { GpaCalculator.buildStats(scores) }
    var credits: CreditsProgress { GpaCalculator.computeCreditsProgress(scores: scores, groups: curriculum.groups, planTotalCredits: curriculum.totalRequiredCredits) }
    var upcomingExams: [ExamItem] { exams.filter { !$0.isFinished } }
    var finishedExams: [ExamItem] { exams.filter(\.isFinished) }

    init() {
        loadPreferences()
        restoreCache()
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
    }

    func applyLaunchArguments() {
        let args = ProcessInfo.processInfo.arguments
        if args.contains("-demo") || args.contains("-uiTesting") {
            enterDemo(skipGuide: args.contains("-skipGuide") || args.contains("-demo"))
        }
        if let idx = args.firstIndex(of: "-tab"), args.indices.contains(idx + 1), let tab = Int(args[idx + 1]), let value = AppTab(rawValue: tab) {
            selectedTab = value
        }
        if let idx = args.firstIndex(of: "-page"), args.indices.contains(idx + 1), let page = SecondaryPage(rawValue: args[idx + 1]) {
            openSecondary(page)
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
        dashboardOrder = DashboardCardID.parse(PreferenceStore.string("dashboard_order"))
        hiddenCards = Set(PreferenceStore.string("dashboard_hidden").split(separator: ",").map(String.init).filter { !$0.isEmpty })
        currentWeek = max(1, PreferenceStore.int("current_week", default: SchoolCalendar.weekOn() ?? 17))
        selectedWeek = currentWeek
        aiApiKey = KeychainStore.get("ai_api_key") ?? ""
        if rememberPassword, let saved = KeychainStore.get("saved_password") {
            _ = saved
        }
        isLoggedIn = !username.isEmpty && !studentId.isEmpty && PreferenceStore.bool("logged_in")
        isDemoMode = PreferenceStore.bool("demo_mode")
        showGuide = isLoggedIn && !PreferenceStore.bool("guide_done")
        http.setBaseUrl(resolvedBaseUrl())
        atrust.demoMode = isDemoMode
    }

    func persistPreferences() {
        PreferenceStore.set(username, key: "username")
        PreferenceStore.set(realName, key: "real_name")
        PreferenceStore.set(studentId, key: "student_id")
        PreferenceStore.set(appearance.rawValue, key: "appearance")
        PreferenceStore.set(powerSaving, key: "power_saving")
        PreferenceStore.set(monetEnabled, key: "monet")
        PreferenceStore.set(rememberPassword, key: "remember_password")
        PreferenceStore.set(dashboardOrder.joined(separator: ","), key: "dashboard_order")
        PreferenceStore.set(hiddenCards.sorted().joined(separator: ","), key: "dashboard_hidden")
        PreferenceStore.set(currentWeek, key: "current_week")
        PreferenceStore.set(isLoggedIn, key: "logged_in")
        PreferenceStore.set(isDemoMode, key: "demo_mode")
        PreferenceStore.set(resolvedBaseUrl(), key: "academic_base_url")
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

    func enterDemo(skipGuide: Bool) {
        isDemoMode = true
        atrust.demoMode = true
        isLoggedIn = true
        sessionExpired = false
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
        portalNews = MockData.portalNews
        portalFiles = MockData.portalFiles
        currentWeek = SchoolCalendar.weekOn() ?? 17
        selectedWeek = currentWeek
        if skipGuide { PreferenceStore.set(true, key: "guide_done") }
        showGuide = !skipGuide && !PreferenceStore.bool("guide_done")
        persistPreferences()
        persistCache()
    }

    func refreshCaptcha() async {
        lastError = ""
        if isDemoMode || ProcessInfo.processInfo.arguments.contains("-login") {
            demoCaptchaCode = MockData.captcha
            captchaImage = UIImage(data: DemoCaptcha.image(code: demoCaptchaCode))
            return
        }
        if connectionMode == .atrust && !atrust.status.connected {
            lastError = "请先连接校外 aTrust，再获取教务验证码。"
            captchaImage = nil
            return
        }
        do {
            if isDemoMode {
                captchaImage = UIImage(data: DemoCaptcha.image(code: MockData.captcha))
                return
            }
            let data = try await http.downloadCaptcha()
            captchaImage = UIImage(data: data)
        } catch {
            if ProcessInfo.processInfo.arguments.contains("-demo") || isDemoMode {
                captchaImage = UIImage(data: DemoCaptcha.image(code: MockData.captcha))
            } else {
                lastError = (error as? AcademicError)?.errorDescription ?? "暂时无法取得教务验证码，请稍后重试。"
            }
        }
    }

    func login(username: String, password: String, captcha: String) async -> String? {
        if username.isEmpty || password.isEmpty { return "请输入学号和密码" }
        if captcha.count != 4 { return "请输入 4 位验证码" }
        if captchaImage == nil { return "请先获取验证码" }
        if isDemoMode || captcha == MockData.captcha && password == MockData.password {
            enterDemo(skipGuide: false)
            if rememberPassword { KeychainStore.set(password, account: "saved_password") }
            return nil
        }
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
            self.isDemoMode = false
            self.sessionExpired = false
            if rememberPassword {
                KeychainStore.set(password, account: "saved_password")
            } else {
                KeychainStore.delete("saved_password")
            }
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
        isDemoMode = false
        PreferenceStore.set(false, key: "logged_in")
        PreferenceStore.set(false, key: "demo_mode")
        persistPreferences()
    }

    func syncAll(manual: Bool) async {
        isSyncing = true
        syncMessage = "正在同步教务数据"
        defer {
            isSyncing = false
            syncMessage = ""
        }
        if isDemoMode {
            exams = MockData.exams
            persistCache()
            return
        }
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
            persistCache()
            persistPreferences()
        } catch {
            lastError = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
            if case AcademicError.sessionExpired = error as? AcademicError ?? .message("") {
                sessionExpired = true
                showSessionBanner = manual
            }
        }
    }

    func loadPortal() async {
        if isDemoMode {
            portalNews = MockData.portalNews
            portalFiles = MockData.portalFiles
            return
        }
        do {
            let newsHtml = try await http.get("/homepage/infoArticleList.do?columnId=2", preferred: .utf8, sessionSensitive: false)
            let fileHtml = try await http.get("/homepage/info.do?columnId=344", preferred: .utf8, sessionSensitive: false)
            portalNews = PortalParsers.parseList(newsHtml, column: "教学新闻")
            portalFiles = PortalParsers.parseList(fileHtml, column: "资料下载")
        } catch {
            lastError = error.localizedDescription
        }
    }

    func searchCourses(keyword: String) async {
        if isDemoMode {
            courseLibrary = MockData.courseLibrary.filter { keyword.isEmpty || $0.courseName.contains(keyword) || $0.courseId.contains(keyword) }
            return
        }
        do {
            let html = try await http.post("manager/querycourse/course_list.jsdo", fields: ["kcmc": keyword, "pageNo": "1"], preferred: CharsetDecoder.gbk, gbk: true)
            courseLibrary = AcademicParsers.parseCourseList(html)
        } catch {
            lastError = error.localizedDescription
        }
    }

    func queryClassrooms(area: String, building: String, week: String, day: String) async {
        if isDemoMode {
            classroomRooms = MockData.classrooms
            classroomOptions = MockData.classroomOptions
            return
        }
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
        if isDemoMode {
            evaluations = MockData.evaluations
            return
        }
        do {
            let html = try await http.get("eva/index/resultlist.jsdo?_t=\(Int(Date().timeIntervalSince1970 * 1000))", preferred: CharsetDecoder.gbk)
            evaluations = AcademicParsers.parseEvaluationTasks(html)
        } catch {
            lastError = error.localizedDescription
        }
    }

    func submitDemoEvaluations() {
        evaluations = evaluations.map { task in
            var copy = task
            copy.completed = true
            copy.status = "已评估"
            return copy
        }
    }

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

    func openSecondary(_ page: SecondaryPage) {
        secondaryStack = [page]
    }

    func pushSecondary(_ page: SecondaryPage) {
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
                if cell.isCustomCourse { return true }
                if onlyThisWeek { return TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week) || cell.isCancelled || cell.isRescheduled }
                return true
            }
    }

    var savedPassword: String { KeychainStore.get("saved_password") ?? "" }
}

enum DashboardCardID {
    static let defaultOrder = ["gpa_bento", "week_bento", "exam_bento", "portal_bento", "classroom_bento", "credits_bento", "teaching_process_bento", "more_tools_bento", "scores_bento", "nekohub_bento", "notice_bento", "campus_services_bento"]

    static func parse(_ raw: String) -> [String] {
        if raw.isEmpty { return defaultOrder }
        var result: [String] = []
        for token in raw.split(separator: ",").map(String.init) where defaultOrder.contains(token) && !result.contains(token) {
            result.append(token)
        }
        for id in defaultOrder where !result.contains(id) { result.append(id) }
        return result
    }

    static func title(_ id: String) -> String {
        switch id {
        case "gpa_bento": return "GPA"
        case "week_bento": return "教学周"
        case "exam_bento": return "近期考试"
        case "portal_bento": return "教务动态"
        case "classroom_bento": return "空教室"
        case "credits_bento": return "培养方案学分"
        case "teaching_process_bento": return "教学进程"
        case "more_tools_bento": return "课程名录 / 教学评价 / 资料查找 / 课程库"
        case "scores_bento": return "成绩单"
        case "nekohub_bento": return "NekoHub"
        case "notice_bento": return "最新教务公告"
        case "campus_services_bento": return "校园服务"
        default: return id
        }
    }
}

struct AIMessage: Identifiable, Equatable {
    var id = UUID()
    var role: String
    var text: String
}
