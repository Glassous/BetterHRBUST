// Foundation-only host: actual AppState login/sync/cache methods and actual CacheStore
// are inserted by extract-grade-forecast-identity.py. Network responses are synthetic.
import Foundation

enum CharsetDecoder { static let gbk = String.Encoding.utf8 }
enum AcademicHttpClient {
    static func normalizeBaseUrlOrNull(_ value: String) -> String? { value.hasPrefix("https://") ? value : nil }
    static func isOfficialBase(_ value: String) -> Bool { value == "https://official.invalid" }
    static func isATrustBase(_ value: String) -> Bool { value == "https://atrust.invalid" }
}
enum KeychainStore { static func set(_ value:String, account:String) {} ; static func delete(_ account:String) {} }
enum PreferenceStore { static func bool(_ key:String)->Bool{false};static func set(_ value:Bool,key:String){} }

// __CACHE__

@MainActor final class ForecastFixtureHTTP {
    var account="sample-a", sid="101", score="91"
    var failScores=false, holdNextScores=false
    var waitingScore:CheckedContinuation<Void,Never>?
    func setBaseUrl(_ value:String){}
    func login(username:String,password:String,captcha:String) async throws -> String { account=username;return "<html>ok</html>" }
    func forgetSession(clearCookies: Bool = true) {}
    func persistSession(owner: String) {}
    func logout() async {}
    func releaseScores(){waitingScore?.resume();waitingScore=nil}
    func get(_ path:String,preferred:String.Encoding,sessionSensitive:Bool=true) async throws -> String {
        if path=="showPersonalInfo.do"{
            return "<table class='form'><tr><th>用户名</th><td>\(account)</td><th>真实姓名</th><td>合成测试</td></tr></table>"
        }
        if path.contains("currcourse"){
            return "<eduaffair:CTRT studentid='\(sid)' year='46'><select name='term'><option value='2' selected>学期</option></select><table class='infolist_tab'><tr class='infolist_common'><td>Q</td><td>01</td><td>course-\(sid)</td><td>甲</td><td>2</td><td>必修</td><td>平时20%+期末80%</td><td>考试</td><td></td><td>A310</td></tr></table>"
        }
        if path.contains("studentOwnScore.do") {
            if failScores { throw AcademicError.message("fixture grade request failed") }
            let current=score,currentID=sid
            if holdNextScores { holdNextScores=false;await withCheckedContinuation{waitingScore=$0} }
            return "<table class='datalist'><tr><th>学年</th><th>学期</th><th>课程号</th><th>课程名</th><th>总评</th><th>学分</th><th>选课属性</th></tr><tr><td>2026</td><td>2</td><td>B</td><td>grade-\(currentID)</td><td>\(current)</td><td>3</td><td>必修</td></tr></table>"
        }
        return "<html></html>"
    }
}
struct ForecastFixtureGateway { struct Status {var connected=false};var status=Status();func hasWebProxyToken()->Bool{true} }

@MainActor final class ForecastFixtureApp {
    let http=ForecastFixtureHTTP()
    let atrust=ForecastFixtureGateway()
    let isDemoMode=false
    var username="sample-a",studentId="101",year="46",term="2",realName=""
    var profile=PersonalInfo(),timetable=TimetableResult(),overrides=TimetableOverridesPayload()
    var scores:[ScoreItem]=[],courses:[CurrentCourseItem]=[],notices:[NoticeItem]=[]
    var exams: [ExamItem] = [] { didSet { cachedUpcoming = nil } }
    var curriculum=CurriculumPlanResult()
    var gradeForecastSource:GradeForecastSource?
    #if !LEGACY_FORECAST
    var gradeForecastIdentity:GradeForecastIdentity?
    #endif
    var gradeForecastGeneration=0
    var isLoggedIn=true,isSyncing=false,sessionExpired=false,showSessionBanner=false,showGuide=false
    var rememberPassword=false,pendingOpenAI=false
    var captchaImage:Int?=1,currentWeek=1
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
    var academicInitializedForStudent="",lastError="",syncMessage=""
    var lastSyncAt:Date?
    var connectionMode:ConnectionMode = .direct,customBaseUrl="https://fixture.invalid"
    func resolvedBaseUrl()->String {
        switch connectionMode {
        case .direct:return "https://official.invalid"
        case .atrust:return "https://atrust.invalid"
        case .custom:return customBaseUrl
        }
    }
    func restorePortal() {}
    func loadAISessions(){}
    func persistPreferences(){}
    func showSyncBanner(_ text:String,isError:Bool){}
    struct Conversation { var messages = [AIMessage]() }
    var conversation = Conversation()
    var aiSessions = [String]()
    var webTarget: WebContainerTarget?
    var classroomOptions = ClassroomQueryOptions()
    var courseLibrary = [CourseSearchItem]()
    var selectedWeek = 1, selectedDay = 1
    var baseTimetable = TimetableResult()
    var activeTermScope: TimetableAcademicScope?
    var timetableArchive: TimetableOverrideArchive?
    var timetableEpoch = 0, timetableSyncEpoch: Int?
    var examHistoryOwner = "", examHistoryComplete = false, examHistoryGeneration = 0
    var examScheduleOwner = "", examScheduleCheckedAt: Date?
    var evaluations:[EvaluationTask] = [], classroomRooms:[ClassroomRoom] = []
    // __METHODS__
}

@main struct GradeForecastIdentityAppChecks {
    @MainActor static func main()async throws {
        CacheStore.folder=URL(fileURLWithPath:CommandLine.arguments[1],isDirectory:true)
        try FileManager.default.createDirectory(at:CacheStore.folder,withIntermediateDirectories:true)
        var count=0
        func check(_ condition:Bool,_ message:String){
            if !condition{fatalError(message)}
            count+=1
        }
        let me="sample-a"
        let profile=PersonalInfo(studentNumber:me,realName:"合成测试")
        #if LEGACY_FORECAST
        // The old implementation used account+realm alone. Real restoreCache reproduces reuse.
        let old=GradeForecastSource(owner:me,realm:"official")
        CacheStore.save(old,name:GradeForecastSource.fileName(me,realm:"official")!)
        CacheStore.save(profile,name:"profile.json")
        let app=ForecastFixtureApp();app.username=me;app.studentId="202";app.restoreCache()
        check(app.gradeForecastSource != nil,"expected baseline cross-internal-ID source reuse")
        print("BASELINE REPRODUCED: same account 101→202 restores old account-only source")
        #else
        let a=ForecastFixtureApp()
        a.http.sid="101";a.http.score="91"
        let loginA=await a.login(username:me,password:"fixture",captcha:"1234")
        check(loginA==nil,"fixture login A failed")
        check(a.gradeForecastIdentity?.studentID=="101","first authenticated source ID")
        check(a.gradeForecastSource?.scores?.first?.score=="91","first authenticated score")
        check(a.gradeForecastSource?.courses?.first?.courseName=="course-101","first verified course")
        let oldIdentity=a.gradeForecastIdentity!

        let changed=ForecastFixtureApp();changed.username=me;changed.studentId="202";changed.restoreCache()
        check(changed.gradeForecastSource==nil&&changed.gradeForecastIdentity==nil,"restore reused ID101 under ID202")

        // A successful login proves the new internal identity even when the grades request fails.
        changed.http.sid="202";changed.http.failScores=true
        let loginB=await changed.login(username:me,password:"fixture",captcha:"1234")
        check(loginB==nil,"fixture login for rotated ID failed")
        check(changed.gradeForecastIdentity?.studentID=="202","ID202 not established")
        check(changed.gradeForecastSource?.courses?.first?.courseName=="course-202","new ID course unavailable")
        check(changed.gradeForecastSource?.scores==nil,"old ID scores crossed into new course")
        check(CacheStore.load(GradeForecastSource.self,name:oldIdentity.fileName)?.scores?.first?.score=="91","old verified ID file mutated")
        changed.http.failScores=false;changed.http.score="72"
        await changed.syncAll(manual:false)
        check(changed.gradeForecastSource?.scores?.first?.score=="72","fresh ID202 grade not saved")

        // Same account and realm, but a later request establishes ID303 while an old score response waits.
        changed.http.score="99";changed.http.holdNextScores=true
        let late=Task { await changed.syncAll(manual:false) }
        while changed.http.waitingScore==nil { await Task.yield() }
        changed.http.sid="303";changed.http.score="83"
        changed.timetableEpoch += 1 // simulate a new authentication generation
        await changed.syncAll(manual:false)
        check(changed.gradeForecastIdentity?.studentID=="303","new sync ID not established")
        check(changed.gradeForecastSource?.scores?.first?.score=="83","new sync grade unavailable")
        changed.http.releaseScores();await late.value
        check(changed.gradeForecastSource?.scores?.first?.score=="83","late ID202 grade overwrote ID303")
        check(changed.gradeForecastSource?.studentID=="303","late sync changed proof")

        // A verified offline restoration is allowed for exactly the same identity.
        let restored=ForecastFixtureApp();restored.username=me;restored.studentId="303";restored.restoreCache()
        check(restored.gradeForecastSource?.scores?.first?.score=="83","verified offline identity not restored")
        check(restored.gradeForecastSource?.currentCourses(year:"46",term:"1")==nil,"different course term reused")
        restored.applyConnectionMode(.atrust)
        check(restored.gradeForecastSource?.studentID=="303","official/aTrust incorrectly split")
        restored.customBaseUrl="https://custom.invalid"
        _=restored.applyCustomBaseUrl()
        check(restored.gradeForecastSource==nil&&restored.gradeForecastIdentity==nil,"custom realm reused official source")
        // The URL setting is edited before applyCustomBaseUrl, so the persisted proof must
        // still distinguish two custom realms even when both use the same login name.
        restored.http.sid="303";restored.http.score="61"
        await restored.syncAll(manual:false)
        check(restored.gradeForecastIdentity?.realm=="custom:https://custom.invalid","custom realm proof not established")
        restored.customBaseUrl="https://second.invalid"
        _=restored.applyCustomBaseUrl()
        check(restored.gradeForecastIdentity==nil&&restored.gradeForecastSource==nil,"custom-to-custom switch reused identity")
        check(CacheStore.load(GradeForecastIdentity.self,name:GradeForecastIdentity.activeFile)==nil,"old custom proof remained active")

        // A successful account login without a real internal student ID must invalidate any old proof.
        changed.http.sid="";changed.http.score="100"
        let unknownLogin=await changed.login(username:me,password:"fixture",captcha:"1234")
        check(unknownLogin==nil,"unknown-ID fixture login failed")
        check(changed.gradeForecastIdentity==nil&&changed.gradeForecastSource==nil,"missing ID reused older proof")
        let noProof=ForecastFixtureApp();noProof.username=me;noProof.studentId="303";noProof.restoreCache()
        check(noProof.gradeForecastSource==nil,"active identity persisted after unverified login")

        // Legacy owner/realm-only files cannot satisfy the new source contract.
        let legacyName="grade-forecast-source-"+Data("[\"sample-a\",\"official\"]".utf8).base64EncodedString()+".json"
        try Data("{\"owner\":\"sample-a\",\"realm\":\"official\"}".utf8).write(to:CacheStore.folder.appendingPathComponent(legacyName))
        check(CacheStore.load(GradeForecastSource.self,name:legacyName)==nil,"legacy source incorrectly decoded as verified")
        changed.clearGradeForecastSource()
        let remaining=try FileManager.default.contentsOfDirectory(atPath:CacheStore.folder.path).filter{$0.hasPrefix("grade-forecast-source-")}
        check(remaining.isEmpty,"cache clear left forecast identity files")
        print("PASS \(count) actual AppState/CacheStore identity lifecycle assertions")
        #endif
    }
}
