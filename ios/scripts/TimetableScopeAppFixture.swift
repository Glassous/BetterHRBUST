import Foundation

// No real network, keychain, user defaults, SwiftUI, or user data are accessed.
enum CharsetDecoder { static let gbk = String.Encoding.utf8 }
enum KeychainStore {
    static func set(_ value: String, account: String) {}
    static func delete(_ account: String) {}
}
enum PreferenceStore {
    static func bool(_ key: String) -> Bool { false }
    static func set(_ value: Bool, key: String) {}
}

// __CACHE__

@MainActor final class FixtureHTTP {
    var account = "sample-a"
    var sid: String { account == "sample-a" ? "101" : "102" }
    var year = "46"
    var term = "2"
    var baseRows = 12
    var holdNextBase = false
    var contextDown = false, combineBroken = false, expired = false
    var waiting: CheckedContinuation<Void, Never>?
    var calls: [String] = []
    func login(username: String, password: String, captcha: String) async throws -> String {
        account = username
        return "<html>ok</html>"
    }
    func forgetSession(clearCookies: Bool = true) {}
    func persistSession(owner: String) {}
    func logout() async {}
    func get(_ path: String, preferred: String.Encoding, sessionSensitive: Bool = true) async throws -> String {
        calls.append(path)
        if expired { throw AcademicError.sessionExpired }
        if path == "showPersonalInfo.do" {
            return "<table class='form'><tr><th>用户名</th><td>\(account)</td><th>真实姓名</th><td>合成测试</td></tr></table>"
        }
        if path.contains("currcourse") {
            if contextDown { return "<html>busy</html>" }
            return "<eduaffair:CTRT studentid='\(sid)' year='\(year)'><select name='year'><option value='\(year)' selected>年</option></select><select name='term'><option value='\(term)' selected>学期</option></select>"
        }
        if path.contains("showTimetable.do") {
            let base = path.hasSuffix("BASE")
            if !base && combineBroken { return "<html>500 Internal Server Error</html>" }
            let rows = base ? baseRows : 6
            var result = "<table id='timetable'>"
            for row in 1...rows {
                result += "<tr class='infolist_hr_common'><th>节次</th>"
                for day in 1...7 {
                    result += "<td id='\(day)-\(row)'>&nbsp;</td>"
                }
                result += "</tr>"
            }
            if base && holdNextBase {
                holdNextBase = false
                await withCheckedContinuation { waiting = $0 }
            }
            return result + "</table>"
        }
        return "<html></html>"
    }
    func releaseBase() { waiting?.resume(); waiting = nil }
}

struct FixtureGateway {
    struct Status { var connected = false }
    var status = Status()
    func hasWebProxyToken() -> Bool { true }
}

@MainActor final class FixtureAppState {
    let http = FixtureHTTP()
    let atrust = FixtureGateway()
    let isDemoMode = false
    var fixtureNow: Date
    let fixtureCalendar: SchoolCalendarFile
    init(now: Date, calendar: SchoolCalendarFile) { fixtureNow = now; fixtureCalendar = calendar }

    var username = "sample-a", studentId = "101", year = "46", term = "2", realName = ""
    var profile = PersonalInfo(), baseTimetable = TimetableResult()
    var timetable = TimetableResult() { didSet { weekCache.removeAll() } }
    var onlyThisWeek = true { didSet { weekCache.removeAll() } }
    var activeTermScope: TimetableAcademicScope?
    var timetableArchive: TimetableOverrideArchive? { didSet { weekCache.removeAll() } }
    var timetableEpoch = 0
    var timetableSyncEpoch: Int?
    var overrides: TimetableOverridesPayload { timetableArchive?.current(verifiedTimetableScope()) ?? TimetableOverridesPayload() }
    var notices:[NoticeItem] = [], courses:[CurrentCourseItem] = [], scores:[ScoreItem] = []
    var exams: [ExamItem] = [] { didSet { weekCache.removeAll(); cachedUpcoming = nil } }
    var evaluations:[EvaluationTask] = [], classroomRooms:[ClassroomRoom] = []
    var examHistoryOwner = "", examHistoryComplete = false, examHistoryGeneration = 0
    var examScheduleOwner = "", examScheduleCheckedAt: Date?
    var gradeForecastGeneration = 0
    var gradeForecastRealm: String { connectionMode == .custom ? "custom:" + resolvedBaseUrl() : "official" }
    func invalidateGradeForecastIdentity() {}
    func loadGradeForecastSource(owner: String) {}
    func confirmGradeForecastIdentity(owner: String, realm: String, studentID: String, generation: Int) -> GradeForecastIdentity? { nil }
    func updateGradeForecastSource(identity: GradeForecastIdentity, generation: Int, courses: [CurrentCourseItem]? = nil, year: String = "", term: String = "", scores: [ScoreItem]? = nil) {}
    var curriculum = CurriculumPlanResult()
    var isLoggedIn = true, isSyncing = false, sessionExpired = false, showSessionBanner = false, showGuide = false
    var rememberPassword = false, pendingOpenAI = false
    var captchaImage: Int? = 1
    var currentWeek = 1
    static let sessionPromptInterval: TimeInterval = 7 * 24 * 60 * 60
    static let sessionBannerAutoDismissSeconds: TimeInterval = 6
    private var lastLoginAt: TimeInterval = 0, lastPromptAt: TimeInterval = 0
    private var sessionPromptDecided = false, pendingManualSessionPrompt = false
    private var sessionBannerDismissTask: Task<Void, Never>?
    struct Navigation {
        var selectedTab: AppTab = .dashboard, lastNonAITab: AppTab = .dashboard
        var secondaryStack: [SecondaryPage] = [], tabPaths: [AppTab: [SecondaryPage]] = [:]
        var showAIAssistant = false
    }
    var navigation = Navigation()
    var academicInitializedForStudent = "", lastError = "", syncMessage = ""
    var lastSyncAt:Date?
    var connectionMode: ConnectionMode = .direct
    var customBaseUrl = "https://fixture.invalid"
    func resolvedBaseUrl() -> String { customBaseUrl }
    func loadAISessions() {}
    func persistPreferences() {}
    func showSyncBanner(_ text:String,isError:Bool) {}
    struct Conversation { var messages = [AIMessage]() }
    var conversation = Conversation()
    var aiSessions = [String]()
    var webTarget: WebContainerTarget?
    var classroomOptions = ClassroomQueryOptions()
    var courseLibrary = [CourseSearchItem]()
    var selectedWeek = 1, selectedDay = 1
    // __METHODS__
}

@main struct TimetableScopeAppParity {
    @MainActor static func main() async throws {
        let root = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
        CacheStore.folder = root
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories:true)
        let calendar = try JSONDecoder().decode(SchoolCalendarFile.self,
            from:Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[2])))
        let formatter = ISO8601DateFormatter()
        func date(_ d:String)->Date { formatter.date(from:d+"T04:00:00Z")! }
        let app = FixtureAppState(now:date("2026-12-30"), calendar:calendar)
        let legacy = CustomCourseEntry(id:"old",courseName:"旧实验",location:"实验楼",teacher:"",day:2,
            sectionIndex:1,weeks:"第3周",category:"lab",note:"",startTime:"",endTime:"")
        CacheStore.save(PersonalInfo(studentNumber:"sample-a"),name:"profile.json")
        CacheStore.save(TimetableOverridesPayload(customCourses:[legacy]),name:"overrides.json")
        var assertions = 0
        func check(_ condition:Bool,_ message:String) {
            assertions += 1
            if !condition {print("failure: \(message)");exit(1)}
        }
        app.restoreCache()
        check(app.overrides.customCourses.isEmpty && app.pendingLegacyTimetableItems.isEmpty,"legacy not applied before verification")
        let loginA = await app.login(username:"sample-a",password:"fixture",captcha:"1234")
        check(loginA == nil && app.timetableEditingScope != nil,"real login and both parsed timetables")
        let a = app.timetableEditingScope!
        check(app.pendingLegacyTimetableItems.count == 1,"known legacy owner after verification")
        let beforeRestore = app.effectiveCells(week: 3)
        check(!beforeRestore.contains { $0.isCustomCourse }, "no legacy cell before restore")
        let legacyItem = app.pendingLegacyTimetableItems[0]
        check(app.restoreLegacyTimetableItem(legacyItem,expected:a),"actual archive persistence")
        check(app.overrides.customCourses == [legacy],"restored projection")
        let restored = app.effectiveCells(week: 3)
        check(restored.contains { $0.isCustomCourse }, "restore invalidates week cache")
        check(app.effectiveCells(week: 3) == restored, "repeat projection preserves order and identity")
        app.username = "different-account"
        check(!app.effectiveCells(week: 3).contains { $0.isCustomCourse }, "cached overrides stay account scoped")
        app.username = "sample-a"
        for week in 4...9 { _ = app.effectiveCells(week: week) }
        check(app.effectiveCells(week: 3) == restored, "projection survives eviction")
        check(CacheStore.load(TimetableOverridesPayload.self,name:"overrides.json")?.customCourses == [legacy],"old file retained")
        // Cold startup must reload both pair markers and the scoped archive.
        let reopened = FixtureAppState(now:app.fixtureNow,calendar:calendar)
        reopened.restoreCache()
        check(reopened.timetableEditingScope == a && reopened.overrides.customCourses == [legacy],"cold startup")
        let pairA = app.timetable.syncPairID
        reopened.http.expired = true
        await reopened.syncAll(manual:true)
        check(reopened.sessionExpired && reopened.isLoggedIn, "expired session keeps offline access")
        check(reopened.timetable.syncPairID == pairA, "expired session keeps timetable")
        let cold = FixtureAppState(now:app.fixtureNow,calendar:calendar)
        cold.restoreCache()
        check(cold.timetable.syncPairID == pairA && cold.overrides.customCourses == [legacy], "offline restart after expiry")
        cold.activeWeek = nil
        cold.exams = [ExamItem(courseId:"end", courseName:"期末考试", time:"2027-01-12 09:00-11:00", location:"101", property:"")]
        let morning = SchoolCalendar.parseDate("2027-01-12")!.addingTimeInterval(9 * 3600)
        cold.refreshExamTimes(now:morning)
        check(cold.nextAgenda(now:morning)?.entries.first?.isExam == true, "post-teaching exam visible")
        cold.refreshExamTimes(now:morning.addingTimeInterval(7200))
        check(cold.nextAgenda(now:morning.addingTimeInterval(7200)) == nil, "finished exam excluded")
        app.http.baseRows = 11
        await app.syncAll(manual:true)
        check(app.timetable.syncPairID == pairA && app.timetableEditingScope == a,"failed BASE keeps verified pair")
        app.http.baseRows = 12; app.http.combineBroken = true
        await app.syncAll(manual:true)
        check(app.timetable.syncPairID == pairA && app.overrides.customCourses == [legacy],"error page keeps verified pair")
        app.http.combineBroken = false; app.http.contextDown = true
        await app.syncAll(manual:true)
        check(app.timetable.syncPairID != pairA && app.timetableEditingScope == a,"missing context keeps verified term")
        let relogin = await app.login(username:"sample-a",password:"fixture",captcha:"1234")
        check(relogin == nil && app.timetableEditingScope == a && app.studentId == "101","same account relogin keeps cache")
        app.http.contextDown = false
        app.http.baseRows = 11
        let loginB = await app.login(username:"sample-b",password:"fixture",captcha:"1234")
        check(loginB == nil && app.timetableEditingScope == nil,"new account partial base grid")
        check(app.overrides.customCourses.isEmpty && app.pendingLegacyTimetableItems.isEmpty,"B cannot see A data")
        check(!app.updateTimetableOverrides(expected:a){$0.customCourses.removeAll()},"old editor rejected")
        check(app.timetable.completeGrid == true,"complete COMBINE shown without BASE")
        app.http.combineBroken = true
        await app.syncAll(manual:true)
        check(app.timetable.completeGrid == true,"error page keeps unverified cache")
        app.http.combineBroken = false
        app.http.baseRows = 12
        let again = await app.login(username:"sample-a",password:"fixture",captcha:"1234")
        check(again == nil && app.overrides.customCourses == [legacy],"same account returns to prior archive")
        app.fixtureNow = date("2027-03-01")
        app.http.year = "47"; app.http.term = "1"; app.http.baseRows = 11
        await app.syncAll(manual:true)
        check(app.timetableEditingScope == nil && app.overrides.customCourses.isEmpty,"next term incomplete sync")
        app.http.baseRows = 12
        await app.syncAll(manual:true)
        let spring = app.timetableEditingScope!
        check(spring != a && app.overrides.customCourses.isEmpty,"new verified term")
        check(app.updateTimetableOverrides(expected:spring){$0.customCourses.append(legacy)},"new term same ID")
        check(!app.updateTimetableOverrides(expected:a){$0.customCourses.removeAll()},"stale delete cannot affect new term")
        app.http.holdNextBase = true
        let older = Task { @MainActor in await app.syncAll(manual:true) }
        while app.http.waiting == nil { await Task.yield() }
        await app.logout()
        check(app.timetable.cells.isEmpty && app.timetable.syncPairID == nil,"logout hides timetable")
        let offline = FixtureAppState(now:app.fixtureNow,calendar:calendar)
        offline.restoreCache()
        check(offline.timetableEditingScope == spring, "sign out retains the scoped timetable")
        check(CacheStore.load(TimetableOverridesPayload.self,name:"overrides.json")?.customCourses == [legacy],"logout keeps legacy file")
        let newer = await app.login(username:"sample-b",password:"fixture",captcha:"1234")
        check(newer == nil && app.timetableEditingScope?.account == "sample-b","new login can sync while old request suspended")
        app.http.releaseBase()
        await older.value
        check(app.timetableEditingScope?.account == "sample-b" && app.overrides.customCourses.isEmpty,"old async result ignored")
        let corrupt = root.appendingPathComponent("timetable-overrides-v1.json")
        try Data("invalid JSON".utf8).write(to:corrupt)
        let failed = FixtureAppState(now:app.fixtureNow,calendar:calendar)
        failed.username = "sample-b"; failed.studentId = "102"
        failed.restoreCache()
        check(failed.timetableEditingScope == nil,"corrupt archive disables mutation")
        check(!failed.updateTimetableOverrides(expected:nil){$0.customCourses.removeAll()},"corrupt archive rejected")
        check(try String(contentsOf:corrupt,encoding:.utf8) == "invalid JSON","corrupt archive preserved")
        print("actual AppState+CacheStore sync checks=\(assertions) failures=0")
    }
}
